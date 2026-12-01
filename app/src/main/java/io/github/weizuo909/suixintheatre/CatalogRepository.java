package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;

import android.content.Context;
import android.os.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

final class CatalogRepository {
  interface Callback<T> {
    void result(T value);

    void error(String message);
  }

  interface ProgressCallback<T> extends Callback<T> {
    void progress(T value);
  }

  interface Job<T> {
    T run() throws Exception;
  }

  final Context context;
  final WebCatalog web;
  final SourceCatalog sources;
  final NewsCatalog news = new NewsCatalog();
  final DemoCatalog demo;
  final LocalStore store;
  final ExecutorService workers = Executors.newFixedThreadPool(3),
      sourceWorkers = Executors.newFixedThreadPool(6),
      interactiveWorkers = Executors.newFixedThreadPool(2),
      storage = Executors.newSingleThreadExecutor();
  final Handler main = new Handler(Looper.getMainLooper());
  volatile String migrationError = "";
  volatile boolean closed;
  final Set<RequestScope> active = java.util.concurrent.ConcurrentHashMap.newKeySet();

  CatalogRepository(Context context) {
    this(context, null);
  }

  CatalogRepository(Context context, SourceCatalog adapters) {
    this.context = context.getApplicationContext();
    web = new WebCatalog();
    web.initialize(context);
    demo = new DemoCatalog(this.context);
    sources = adapters == null ? new SourceCatalog(web) : adapters;
    sources.initialize(context);
    store = new LocalStore(context);
    storage.execute(
        () -> {
          try {
            store.migrate();
          } catch (Exception e) {
            migrationError = "旧资料迁移未完成，已保留原资料：" + e.getMessage();
          }
        });
  }

  <T> RequestScope submit(ExecutorService executor, Job<T> job, Callback<T> callback) {
    RequestScope scope = new RequestScope();
    if (closed) {
      scope.cancel();
      return scope;
    }
    active.add(scope);
    scope.attach(
        executor.submit(
            () -> {
              RequestScope.CURRENT.set(scope);
              try {
                T value = job.run();
                scope.check();
                main.post(
                    () -> {
                      if (!closed && !scope.cancelled()) callback.result(value);
                    });
              } catch (Exception e) {
                if (!scope.cancelled())
                  main.post(
                      () -> {
                        if (!closed && !scope.cancelled()) callback.error(message(e));
                      });
              } finally {
                RequestScope.CURRENT.remove();
                active.remove(scope);
              }
            }));
    return scope;
  }

  static String message(Exception e) {
    Throwable t = e instanceof ExecutionException && e.getCause() != null ? e.getCause() : e;
    if (t instanceof java.net.SocketTimeoutException
        || t instanceof TimeoutException
        || t instanceof InterruptedIOException
            && String.valueOf(t.getMessage()).contains("timeout")) return "来源请求超时，请重试";
    if (t instanceof java.net.UnknownHostException) return "无法解析来源地址，请检查网络";
    if (t instanceof javax.net.ssl.SSLException) return "来源安全连接失败：" + t.getMessage();
    return t.getMessage() == null ? "暂时无法取得内容，请重试" : t.getMessage();
  }

  static final class Lane {
    final SourceCatalog.Source source;
    final int category;
    final String key;

    Lane(SourceCatalog.Source s, int category) {
      source = s;
      this.category = category;
      key = s.id() + ":" + category;
    }
  }

  List<Lane> lanes(Filter f) {
    List<Lane> result = new ArrayList<>();
    for (SourceCatalog.Source source : sources.sources) {
      if (f.kind == Kind.SHORT && (source.id().equals("hongguo") || source.id().equals("hema")))
        result.add(new Lane(source, 0));
      else if (f.kind == Kind.SERIES && source.id().equals("liangzi")) {
        if (!f.query.isEmpty()) result.add(new Lane(source, -1));
        else
          for (int type : new int[] {13, 14, 15, 16, 21, 22, 23, 24})
            if (!f.area.equals("中国大陆") || type == 13) result.add(new Lane(source, type));
      } else if (f.kind == Kind.MOVIE && source instanceof SourceCatalog.MovieCms) {
        SourceCatalog.MovieCms s = (SourceCatalog.MovieCms) source;
        if (!f.query.isEmpty()) result.add(new Lane(s, -1));
        else if (s.genres.containsKey(f.genre)) result.add(new Lane(s, s.genres.get(f.genre)));
        else for (int type : s.genres.values()) result.add(new Lane(s, type));
      }
    }
    // Rotate providers within each category before moving on to the next category.
    result.sort(
        Comparator.comparingInt(
                (Lane l) ->
                    new ArrayList<>(
                            ((l.source instanceof SourceCatalog.Cms)
                                ? ((SourceCatalog.Cms) l.source).allowed
                                : Collections.singleton(0)))
                        .indexOf(l.category))
            .thenComparing(l -> l.source.id()));
    return result;
  }

  RequestScope discover(Filter f, Cursor previous, Callback<Page> callback) {
    return submit(
        workers,
        () -> {
          RequestScope request = RequestScope.CURRENT.get();
          return load(
              f,
              previous,
              TimeUnit.SECONDS.toNanos(28),
              page -> {
                if (callback instanceof ProgressCallback<?>) {
                  main.post(
                      () -> {
                        if (!closed && !request.cancelled())
                          ((ProgressCallback<Page>) callback).progress(page);
                      });
                }
              });
        },
        callback);
  }

  Page load(Filter f, Cursor previous) throws Exception {
    return load(f, previous, TimeUnit.SECONDS.toNanos(28));
  }

  Page load(Filter f, Cursor previous, long batchTimeoutNanos) throws Exception {
    return load(f, previous, batchTimeoutNanos, page -> {});
  }

  Page load(
      Filter f, Cursor previous, long batchTimeoutNanos, java.util.function.Consumer<Page> progress)
      throws Exception {
    RequestScope scope = RequestScope.CURRENT.get();
    Cursor cursor = previous == null ? new Cursor() : previous.copy();
    List<Content> items = new ArrayList<>();
    Map<String, String> errors = new LinkedHashMap<>();
    if (f.kind == Kind.NEWS) {
      for (int i = 0; i < NewsCatalog.COLUMNS.length; i++) {
        if (!f.genre.isEmpty() && !NewsCatalog.COLUMNS[i][0].equals(f.genre)) continue;
        String key = "news:" + i;
        if (cursor.exhausted.contains(key)) continue;
        int page = cursor.pages.getOrDefault(key, 1);
        try {
          SourceCatalog.Page batch = news.fetch(i, page, f.date);
          append(batch.items, f, cursor, items);
          cursor.pages.put(key, page + 1);
          if (!batch.more) cursor.exhausted.add(key);
          publishProgress(items, errors, cursor, progress);
        } catch (Exception e) {
          errors.put(NewsCatalog.COLUMNS[i][1], message(e));
        }
      }
    } else {
      List<Lane> all = lanes(f);
      int start = cursor.pages.getOrDefault("@lane", 0);
      List<Lane> selected = new ArrayList<>();
      for (int k = 0; k < all.size() && selected.size() < 6; k++) {
        Lane lane = all.get((start + k) % all.size());
        if (!cursor.exhausted.contains(lane.key)) selected.add(lane);
      }
      cursor.pages.put(
          "@lane", all.isEmpty() ? 0 : (start + Math.max(1, selected.size())) % all.size());
      List<Future<SourceCatalog.Page>> futures = new ArrayList<>();
      CompletionService<SourceCatalog.Page> completed =
          new ExecutorCompletionService<>(sourceWorkers);
      Map<Future<SourceCatalog.Page>, Lane> owners = new IdentityHashMap<>();
      Set<Future<SourceCatalog.Page>> consumed = Collections.newSetFromMap(new IdentityHashMap<>());
      List<RequestScope> laneScopes = new ArrayList<>();
      long deadline = System.nanoTime() + Math.max(0, batchTimeoutNanos);
      for (Lane lane : selected) {
        RequestScope laneScope = new RequestScope();
        laneScopes.add(laneScope);
        int page = cursor.pages.getOrDefault(lane.key, 1);
        futures.add(
            completed.submit(
                () -> {
                  RequestScope.CURRENT.set(laneScope);
                  try {
                    laneScope.check();
                    if (scope != null) scope.check();
                    return lane.source instanceof SourceCatalog.Cms
                        ? ((SourceCatalog.Cms) lane.source).fetchFiltered(lane.category, f, page)
                        : lane.source.fetch(f.query, page);
                  } finally {
                    RequestScope.CURRENT.remove();
                  }
                }));
        laneScope.attach(futures.get(futures.size() - 1));
        owners.put(futures.get(futures.size() - 1), lane);
      }
      try {
        while (consumed.size() < futures.size()) {
          if (scope != null) scope.check();
          long remaining = deadline - System.nanoTime();
          Future<SourceCatalog.Page> ready = completed.poll();
          if (ready == null && remaining > 0)
            ready = completed.poll(remaining, TimeUnit.NANOSECONDS);
          if (ready == null) break;
          consumed.add(ready);
          mergeLane(owners.get(ready), ready, f, cursor, items, errors, progress);
        }
        for (Future<SourceCatalog.Page> future : futures) {
          if (consumed.contains(future)) continue;
          Lane lane = owners.get(future);
          if (future.isDone()) mergeLane(lane, future, f, cursor, items, errors, progress);
          else errors.put(lane.source.name(), "目录请求超时，请重试");
        }
      } finally {
        for (int i = 0; i < futures.size(); i++) {
          if (!futures.get(i).isDone()) laneScopes.get(i).cancel();
        }
      }
    }
    if (scope != null) scope.check();
    items.sort(Comparator.comparingLong((Content c) -> c.updated).reversed());
    boolean more;
    if (f.kind == Kind.NEWS) {
      more = false;
      for (int i = 0; i < NewsCatalog.COLUMNS.length; i++)
        if ((f.genre.isEmpty() || f.genre.equals(NewsCatalog.COLUMNS[i][0]))
            && !cursor.exhausted.contains("news:" + i)) more = true;
    } else {
      more = lanes(f).stream().anyMatch(l -> !cursor.exhausted.contains(l.key));
    }
    boolean offline = false;
    long at = System.currentTimeMillis();
    if (previous == null && items.isEmpty() && !errors.isEmpty()) {
      try {
        AppDatabase.CachedPage saved = store.db.data().cache(f.cacheKey());
        if (saved != null) {
          items.addAll(cachedContents(saved, f));
          if (!items.isEmpty()) at = saved.updated;
        }
      } catch (Exception failure) {
        errors.put("本机目录缓存", "缓存读取失败：" + message(failure));
      }
      if (!f.query.isEmpty() && items.isEmpty()) {
        try {
          Set<String> seen = new HashSet<>();
          for (AppDatabase.CachedPage cached : store.db.data().cached()) {
            try {
              for (Content c : cachedContents(cached, f)) {
                if (seen.add(c.key.stable())) {
                  items.add(c);
                  at = Math.min(at, cached.updated);
                }
              }
            } catch (Exception failure) {
              errors.put("本机目录缓存", "部分缓存无法读取：" + message(failure));
            }
          }
        } catch (Exception failure) {
          errors.put("本机目录缓存", "缓存读取失败：" + message(failure));
        }
      }
      offline = !items.isEmpty();
      for (Content c : items) cursor.seen.add(c.key.stable());
    }
    if (previous == null && !items.isEmpty() && !offline) {
      JSONArray j = new JSONArray();
      for (Content c : items) j.put(c.raw);
      try {
        store.cache(f.cacheKey(), j);
      } catch (Exception failure) {
        errors.put("本机目录缓存", "在线目录已取得，缓存写入失败：" + message(failure));
      }
    }
    cursor.started = true;
    return new Page(items, errors, cursor, more, offline, at);
  }

  void mergeLane(
      Lane lane,
      Future<SourceCatalog.Page> future,
      Filter filter,
      Cursor cursor,
      List<Content> items,
      Map<String, String> errors,
      java.util.function.Consumer<Page> progress)
      throws Exception {
    try {
      SourceCatalog.Page batch = future.get();
      append(batch.items, filter, cursor, items);
      cursor.pages.put(lane.key, cursor.pages.getOrDefault(lane.key, 1) + 1);
      if (!batch.more) cursor.exhausted.add(lane.key);
    } catch (Exception failure) {
      RequestScope scope = RequestScope.CURRENT.get();
      if (scope != null) scope.check();
      errors.put(lane.source.name(), message(failure));
    }
    publishProgress(items, errors, cursor, progress);
  }

  static void publishProgress(
      List<Content> items,
      Map<String, String> errors,
      Cursor cursor,
      java.util.function.Consumer<Page> progress) {
    List<Content> snapshot = new ArrayList<>(items);
    snapshot.sort(Comparator.comparingLong((Content c) -> c.updated).reversed());
    progress.accept(
        new Page(
            snapshot,
            new LinkedHashMap<>(errors),
            cursor.copy(),
            true,
            false,
            System.currentTimeMillis()));
  }

  static List<Content> cachedContents(AppDatabase.CachedPage cached, Filter filter)
      throws Exception {
    List<Content> restored = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (JSONObject row : SourceCatalog.objects(new JSONArray(cached.json))) {
      Content content = new Content(row);
      if (filter.accepts(content) && seen.add(content.key.stable())) restored.add(content);
    }
    return restored;
  }

  static void append(List<JSONObject> source, Filter f, Cursor cursor, List<Content> into)
      throws Exception {
    for (JSONObject j : source) {
      JSONObject row = new JSONObject(j.toString());
      if (!f.query.isEmpty()) row.put("catalog_search_query", CatalogModels.normalize(f.query));
      Content c = new Content(row);
      if (f.accepts(c) && cursor.seen.add(c.key.stable())) into.add(c);
    }
  }

  RequestScope detail(Content card, Callback<Content> callback) {
    return submit(interactiveWorkers, () -> loadDetail(card), callback);
  }

  Content loadDetail(Content card) throws Exception {
    if ("demo".equals(card.key.source)) return new Content(demo.detail(card.key));
    if (card.key.kind == Kind.NEWS) {
      String guid = card.key.id;
      if (!guid.matches("[A-Za-z0-9]{16,64}")) throw new IOException("无效节目身份");
      // Navigation and legacy library snapshots omit episode arrays. A CCTV GUID identifies
      // one public programme; only its queue entry is restored here, never a stale media URL.
      JSONObject detail = new JSONObject(card.raw.toString());
      detail
          .put("vid_list", new JSONArray().put(guid))
          .put("episode_names", new JSONArray().put("完整节目"));
      detail.remove("play_routes");
      detail.remove("play_urls");
      return new Content(detail);
    }
    JSONObject detail = sources.detail(card.raw).getJSONObject("seriesDetail");
    detail
        .put("source_id", card.key.source)
        .put("source_item_id", card.key.id)
        .put("series_id", card.legacyId());
    ContentDeduplication.retainOptions(card, detail);
    return new Content(detail);
  }

  static final class Resolved {
    final Content content;
    final Episode episode;
    final Route route;
    final String url;
    final Map<String, String> headers;
    final boolean cached;

    Resolved(Content c, Episode e, Route r, String url, boolean cached) {
      content = c;
      episode = e;
      route = r;
      this.url = url;
      this.cached = cached;
      Map<String, String> h = new HashMap<>();
      h.put("User-Agent", WebCatalog.UA);
      if (!r.referer.isEmpty()) h.put("Referer", r.referer);
      headers = Collections.unmodifiableMap(h);
    }

    String identity() {
      return episode.id + "/" + route.id;
    }
  }

  RequestScope resolve(Content c, int index, int route, Callback<Resolved> callback) {
    return resolve(c, index, route, false, callback);
  }

  RequestScope resolve(
      Content c, int index, int route, boolean refresh, Callback<Resolved> callback) {
    return submit(
        interactiveWorkers,
        () -> resolveMedia(c, index, route, refresh),
        callback);
  }

  Resolved resolveMedia(Content c, int index, int route, boolean refresh) throws Exception {
    if (index < 0 || index >= c.episodes.size()) throw new IOException("没有可播放的下一集");
    Content selected = c;
    Episode episode = c.episodes.get(index);
    if (episode.routes.isEmpty()) throw new IOException("本集没有可用线路");
    Route r = episode.routes.get(Math.max(0, Math.min(route, episode.routes.size() - 1)));
    if (refresh
        && !c.key.source.equals("demo")
        && c.key.kind != Kind.NEWS
        && !c.key.source.equals("hongguo")
        && !c.key.source.equals("hema")) {
      JSONObject updated = sources.detail(c.raw).getJSONObject("seriesDetail");
      updated
          .put("source_id", c.key.source)
          .put("source_item_id", c.key.id)
          .put("series_id", c.legacyId());
      ContentDeduplication.retainOptions(c, updated);
      selected = new Content(updated);
      Episode found = null;
      Route refreshed = null;
      for (Episode candidate : selected.episodes)
        if (candidate.id.equals(episode.id)) {
          found = candidate;
          break;
        }
      int oldMatches = 0, newMatches = 0;
      for (Route candidate : episode.routes) if (candidate.id.equals(r.id)) oldMatches++;
      if (found != null)
        for (Route candidate : found.routes)
          if (candidate.id.equals(r.id)) {
            refreshed = candidate;
            newMatches++;
          }
      int oldEpisodeMatches = 0, newEpisodeMatches = 0;
      for (Episode candidate : c.episodes)
        if (candidate.name.equals(episode.name)) oldEpisodeMatches++;
      for (Episode candidate : selected.episodes)
        if (candidate.name.equals(episode.name)) newEpisodeMatches++;
      if (oldMatches != 1
          || newMatches != 1
          || oldEpisodeMatches != 1
          || newEpisodeMatches != 1
          || found == null
          || refreshed == null) throw new IOException("原集或线路已变更，请重新选择");
      episode = found;
      r = refreshed;
    }
    if (c.key.source.equals("demo")) {
      if (r.url.matches("asset:///demo/[a-z0-9-]+\\.(mp4|m3u8)"))
        return new Resolved(selected, episode, r, r.url, false);
      throw new IOException("演示媒体地址无效");
    }
    String url;
    if (c.key.kind == Kind.NEWS) url = news.resolve(c.key.id);
    else if (c.key.source.equals("hongguo") || c.key.source.equals("hema"))
      url = sources.playUrl(c.raw, index);
    else url = r.url;
    if (!url.startsWith("file:") && !SourceCatalog.media(url)) throw new IOException("播放地址无效");
    return new Resolved(selected, episode, r, url, false);
  }

  RequestScope library(String bucket, Callback<List<Content>> callback) {
    return submit(
        storage,
        () -> {
          if (!migrationError.isEmpty()) {
            List<Content> fallback = new ArrayList<>();
            for (JSONObject j : new Library(store.legacy).list(bucket))
              fallback.add(new Content(j));
            return fallback;
          }
          return store.list(bucket);
        },
        callback);
  }

  void save(Content c, int episode, long position, long duration) {
    if (closed || episode < 0 || episode >= c.episodes.size()) return;
    storage.execute(
        () -> {
          try {
            Content snapshot =
                new Content(new JSONObject(c.raw.toString()).put("duration_ms", duration));
            if (!migrationError.isEmpty())
              store.saveLegacy(snapshot, episode, c.episodes.get(episode).id, position);
            else
              try {
                store.put("history", snapshot, episode, c.episodes.get(episode).id, position);
              } catch (Exception failure) {
                store.saveLegacy(snapshot, episode, c.episodes.get(episode).id, position);
                migrationError = "数据库暂不可用，观看位置已保存到原资料";
              }
          } catch (Exception e) {
            migrationError = "观看记录暂未保存，旧资料仍保留";
          }
        });
  }

  RequestScope toggle(Content c, Callback<Boolean> callback) {
    return submit(
        storage,
        () -> {
          boolean had = saved("favorites", c) != null;
          if (had) store.remove("favorites", c.legacyId());
          else store.put("favorites", c, 0, "", 0);
          return !had;
        },
        callback);
  }

  AppDatabase.Record saved(String bucket, Content c) throws Exception {
    if (migrationError.isEmpty()) return store.db.data().find(bucket, c.legacyId());
    JSONObject item =
        new JSONObject(store.legacy.getString(bucket, "{}")).optJSONObject(c.legacyId());
    if (item == null) return null;
    AppDatabase.Record r = new AppDatabase.Record();
    r.bucket = bucket;
    r.identity = c.legacyId();
    r.json = item.toString();
    r.episode = item.optInt("episode");
    r.episodeId = item.optString("episode_id");
    r.position = item.optLong("position");
    r.updated = item.optLong("saved_at");
    return r;
  }

  RequestScope favorite(Content c, Callback<Boolean> callback) {
    return submit(storage, () -> saved("favorites", c) != null, callback);
  }

  RequestScope resume(Content c, Callback<AppDatabase.Record> callback) {
    return submit(storage, () -> saved("history", c), callback);
  }

  RequestScope remove(String bucket, Content c, Callback<Boolean> callback) {
    return submit(
        storage,
        () -> {
          store.remove(bucket, c.legacyId());
          return true;
        },
        callback);
  }

  RequestScope clear(String bucket, Callback<Boolean> callback) {
    return submit(
        storage,
        () -> {
          store.clear(bucket);
          return true;
        },
        callback);
  }

  void close() {
    closed = true;
    for (RequestScope scope : active) scope.cancel();
    active.clear();
    workers.shutdownNow();
    sourceWorkers.shutdownNow();
    interactiveWorkers.shutdownNow();
    storage.execute(store::close);
    storage.shutdown();
  }
}
