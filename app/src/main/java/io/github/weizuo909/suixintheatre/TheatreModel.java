package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;

import android.app.Application;
import android.os.Parcelable;
import androidx.lifecycle.*;
import java.util.*;

/** Retained state owns requests and the player; Android Views never own network work. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class TheatreModel extends AndroidViewModel {
  final CatalogRepository repo;
  final PlaybackController playback;
  final LinkedHashMap<String, Listing> listings = new LinkedHashMap<>();
  final Map<String, Parcelable> scroll = new HashMap<>();
  final Map<String, String> focus = new HashMap<>();
  final Map<String, String[]> filters = new HashMap<>();
  final MutableLiveData<List<Content>> history = new MutableLiveData<>(Collections.emptyList()),
      favorites = new MutableLiveData<>(Collections.emptyList());
  final MutableLiveData<String> libraryError = new MutableLiveData<>("");
  Content detail;
  String module = "首页", search = "", searchType = "全部";
  List<LiveCatalog.Channel> channels = Collections.emptyList();
  final MutableLiveData<List<LiveCatalog.Channel>> channelsState = new MutableLiveData<>();

  public TheatreModel(Application application) {
    this(application, new CatalogRepository(application));
  }

  TheatreModel(Application application, CatalogRepository repository) {
    super(application);
    repo = repository;
    playback = new PlaybackController(application, repo);
    refreshLibrary();
    repo.submit(
        repo.workers,
        () -> LiveCatalog.read(application.getAssets().open("live-channels.m3u")),
        new CatalogRepository.Callback<>() {
          public void result(List<LiveCatalog.Channel> c) {
            channels = c;
            channelsState.setValue(c);
          }

          public void error(String m) {
            libraryError.setValue(m);
          }
        });
  }

  static final class Listing {
    final Filter filter;
    final MutableLiveData<Listing> state = new MutableLiveData<>();
    final List<Content> items = new ArrayList<>();
    final List<Content> contentVersions = new ArrayList<>();
    final Map<String, String> errors = new LinkedHashMap<>();
    Cursor cursor;
    RequestScope request;
    boolean loading, more = true, offline, automaticRetryUsed, pageAdvanced;
    long at, generation;

    Listing(Filter f) {
      filter = f;
    }
  }

  Listing listing(Filter filter) {
    String key = filter.cacheKey();
    Listing l = listings.get(key);
    if (l == null) {
      l = new Listing(filter);
      listings.put(key, l);
      load(l, true);
    } else if (!l.loading && l.items.isEmpty()) {
      if (l.errors.isEmpty()) load(l, true);
      else if (!l.automaticRetryUsed) {
        l.automaticRetryUsed = true;
        load(l, true);
      }
    }
    if (listings.size() > 24) {
      Iterator<Map.Entry<String, Listing>> entries = listings.entrySet().iterator();
      while (entries.hasNext()) {
        Listing candidate = entries.next().getValue();
        if (candidate == l || candidate.state.hasObservers()) continue;
        entries.remove();
        cancel(candidate);
        break;
      }
    }
    return l;
  }

  void load(Listing l, boolean refresh) {
    if (!refresh && (l.loading || !l.more)) return;
    if (l.request != null) l.request.cancel();
    final long generation = ++l.generation;
    if (refresh) {
      l.cursor = null;
      l.items.clear();
      l.contentVersions.clear();
      l.errors.clear();
      l.more = true;
    }
    final Cursor startedAt = l.cursor == null ? new Cursor() : l.cursor.copy();
    l.pageAdvanced = false;
    l.loading = true;
    l.state.setValue(l);
    l.request =
        repo.discover(
            l.filter,
            l.cursor,
            new CatalogRepository.ProgressCallback<>() {
              public void progress(Page page) {
                apply(page, false);
              }

              public void result(Page page) {
                apply(page, true);
              }

              private void apply(Page page, boolean complete) {
                if (generation != l.generation) return;
                l.loading = !complete;
                boolean versioned = l.filter.kind == Kind.MOVIE || l.filter.kind == Kind.SERIES;
                List<Content> records = versioned ? l.contentVersions : l.items;
                Set<String> ids = new HashSet<>();
                for (Content c : records) ids.add(c.key.stable());
                for (Content c : page.items) if (ids.add(c.key.stable())) records.add(c);
                if (versioned) {
                  l.items.clear();
                  l.items.addAll(ContentDeduplication.group(l.contentVersions));
                }
                l.items.sort((a, b) -> Long.compare(b.updated, a.updated));
                l.pageAdvanced = cursorAdvanced(startedAt, page.cursor);
                l.cursor = page.cursor;
                l.errors.clear();
                l.errors.putAll(page.errors);
                l.more = page.more;
                l.offline = page.offline;
                l.at = page.at;
                l.state.setValue(l);
              }

              public void error(String m) {
                if (generation != l.generation) return;
                l.loading = false;
                l.errors.put("目录", m);
                l.state.setValue(l);
              }
            });
  }

  static boolean cursorAdvanced(Cursor before, Cursor after) {
    if (after == null) return false;
    for (Map.Entry<String, Integer> entry : after.pages.entrySet()) {
      if (!entry.getKey().equals("@lane")
          && entry.getValue() > before.pages.getOrDefault(entry.getKey(), 1)) return true;
    }
    return !before.exhausted.containsAll(after.exhausted);
  }

  void release(Listing l, LifecycleOwner owner) {
    if (l == null) return;
    l.state.removeObservers(owner);
    if (!l.state.hasObservers()) cancel(l);
  }

  void cancel(Listing l) {
    if (l != null) {
      l.generation++;
      if (l.request != null) l.request.cancel();
      l.request = null;
      l.loading = false;
      l.state.setValue(l);
    }
  }

  void refreshLibrary() {
    repo.library(
        "history",
        new CatalogRepository.Callback<>() {
          public void result(List<Content> c) {
            history.setValue(ContentDeduplication.group(c));
            libraryError.setValue(repo.migrationError);
          }

          public void error(String m) {
            libraryError.setValue(m);
          }
        });
    repo.library(
        "favorites",
        new CatalogRepository.Callback<>() {
          public void result(List<Content> c) {
            favorites.setValue(ContentDeduplication.group(c));
          }

          public void error(String m) {
            libraryError.setValue(m);
          }
        });
  }

  @Override
  protected void onCleared() {
    for (Listing l : listings.values()) cancel(l);
    playback.close();
    repo.close();
  }
}
