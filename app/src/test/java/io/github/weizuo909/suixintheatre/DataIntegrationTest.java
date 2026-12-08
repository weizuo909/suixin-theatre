package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;
import static org.junit.Assert.*;

import android.content.Context;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class DataIntegrationTest {
  CatalogRepository repo;
  SourceCatalog.Cms cms =
      new SourceCatalog.Cms("liangzi", "量子", "https://example.test/api", 13, new int[] {13});

  JSONObject source(String names, String urls) throws Exception {
    return new JSONObject()
        .put("vod_id", 8)
        .put("vod_name", "真实节目")
        .put("type_id", 13)
        .put("vod_play_from", names)
        .put("vod_play_url", urls);
  }

  void repository(SourceCatalog.Source... adapters) throws Exception {
    Context context = RuntimeEnvironment.getApplication();
    context.deleteDatabase("theatre.db");
    context.getSharedPreferences("library", 0).edit().clear().commit();
    repo = new CatalogRepository(context, new SourceCatalog(Arrays.asList(adapters)));
    repo.storage.submit(() -> {}).get(5, TimeUnit.SECONDS);
  }

  @After
  public void finish() throws Exception {
    if (repo != null) {
      repo.close();
      repo.storage.awaitTermination(5, TimeUnit.SECONDS);
    }
  }

  @Test
  public void refreshFollowsOriginalEpisodeAndRouteAfterReordering() throws Exception {
    Content old =
        new Content(
            cms.normalize(
                source("A$$$B", "2$https://a.test/two.mp4?old$$$2$https://b.test/two.mp4?old")));
    JSONObject latest =
        cms.normalize(
            source(
                "B$$$A",
                "1$https://b.test/one.mp4#2$https://b.test/two.mp4?new$$$1$https://a.test/one.mp4#2$https://a.test/two.mp4?new"));
    repository(
        new SourceCatalog.Cms("liangzi", "量子", "https://example.test/api", 13, new int[] {13}) {
          @Override
          public JSONObject detail(String id) throws Exception {
            return new JSONObject().put("seriesDetail", latest);
          }
        });
    CatalogRepository.Resolved resolved =
        repo.workers.submit(() -> repo.resolveMedia(old, 0, 0, true)).get();
    assertEquals("https://a.test/two.mp4?new", resolved.url);
    assertEquals(old.episodes.get(0).id, resolved.episode.id);
    assertEquals(1, resolved.episode.index);
    assertEquals("provider:A", resolved.route.id);
  }

  @Test
  public void ambiguousDuplicateRoutesAreNotSilentlySwitched() throws Exception {
    JSONObject normalized =
        cms.normalize(source("A$$$A", "1$https://a.test/1.mp4$$$1$https://b.test/1.mp4"));
    Content old = new Content(normalized);
    repository(
        new SourceCatalog.Cms("liangzi", "量子", "https://example.test/api", 13, new int[] {13}) {
          @Override
          public JSONObject detail(String id) throws Exception {
            return new JSONObject().put("seriesDetail", normalized);
          }
        });
    try {
      repo.workers.submit(() -> repo.resolveMedia(old, 0, 0, true)).get();
      fail("ambiguous route must require selection");
    } catch (ExecutionException expected) {
      assertTrue(expected.getCause().getMessage().contains("线路已变更"));
    }
    assertFalse(
        old.episodes.get(0).routes.get(0).compatibleWith(old.episodes.get(0).routes.get(1)));
  }

  @Test
  public void sourceCapabilitiesDoNotClaimBaofengAreaFiltering() {
    assertFalse(
        new SourceCatalog.Cms("movie_baofeng", "", "https://example.test", 21, new int[] {21})
            .supportsRemoteArea());
    assertTrue(cms.supportsRemoteArea());
    assertTrue(cms.supportsRemoteYear());
  }

  @Test
  public void movieDetailReloadRetainsOtherSourceChoices() throws Exception {
    JSONObject first = new JSONObject()
        .put("source_id", "movie_feifan").put("source_item_id", "101")
        .put("series_id", "movie_feifan:101").put("series_name", "黄金时段2026")
        .put("series_year", "2026").put("is_movie", true);
    JSONObject second = new JSONObject()
        .put("source_id", "movie_baofeng").put("source_item_id", "202")
        .put("series_id", "movie_baofeng:202").put("series_name", "黄金时段2026")
        .put("series_year", "2026").put("is_movie", true);
    Content grouped = ContentDeduplication.group(Arrays.asList(new Content(first), new Content(second))).get(0);
    repository(new SourceCatalog.MovieCms("movie_feifan", "电影 · 非凡",
        "https://example.test/api", new int[] {6, 7, 8, 9, 10, 11, 12, 20, 49}) {
      @Override public JSONObject detail(String id) throws Exception {
        return new JSONObject().put("seriesDetail", new JSONObject(first.toString())
            .put("vid_list", new JSONArray().put("https://video.test/full.m3u8"))
            .put("episode_names", new JSONArray().put("TC中字")));
      }
    });
    Content loaded = repo.loadDetail(grouped);
    assertEquals(2, ContentDeduplication.options(loaded).size());
    assertEquals("TC中字", loaded.episodes.get(0).name);
  }

  JSONObject newsRow(long time, int index) throws Exception {
    return new JSONObject()
        .put("guid", String.format(Locale.ROOT, "%032d", index))
        .put("time", time / 1000)
        .put("title", "真实新闻期次 " + index)
        .put("image", "https://example.test/" + index + ".jpg");
  }

  @Test
  public void newsUsesShanghaiCalendarDatesAndKeepsPagingPastEmptyFilter() throws Exception {
    long now = SourceCatalog.Cms.timestamp("2026-09-24 01:00:00");
    JSONArray rows = new JSONArray();
    for (int i = 0; i < 20; i++) rows.put(newsRow(now - i * 1000, i));
    NewsCatalog news = new NewsCatalog();
    SourceCatalog.Page empty = news.parse(0, new JSONObject().put("list", rows), now, "2026-09-23");
    assertTrue(empty.items.isEmpty());
    assertTrue(empty.more);
    JSONArray next =
        new JSONArray().put(newsRow(SourceCatalog.Cms.timestamp("2026-09-23 23:59:00"), 30));
    SourceCatalog.Page match = news.parse(0, new JSONObject().put("list", next), now, "2026-09-23");
    Content c = new Content(match.items.get(0));
    assertEquals("2026-09-23", c.date);
    assertFalse(match.more);
    assertTrue(new Filter(Kind.NEWS, "今日要闻", "", "", "", "2026-09-23").accepts(c));
    assertFalse(new Filter(Kind.NEWS, "今日要闻", "", "", "", "2026-09-24").accepts(c));
    assertFalse(NewsCatalog.validDate("2026-02-30"));
  }

  @Test
  public void newsRejectsUnknownDatesAndExcludesOutsideSevenCalendarDays() throws Exception {
    long now = SourceCatalog.Cms.timestamp("2026-09-24 01:00:00");
    JSONArray rows =
        new JSONArray()
            .put(newsRow(SourceCatalog.Cms.timestamp("2026-09-18 00:00:00"), 1))
            .put(newsRow(SourceCatalog.Cms.timestamp("2026-09-17 23:59:59"), 2))
            .put(newsRow(0, 3));
    SourceCatalog.Page page =
        new NewsCatalog().parse(0, new JSONObject().put("list", rows), now, "");
    assertEquals(1, page.items.size());
    assertEquals("2026-09-18", page.items.get(0).getString("program_date"));
    assertEquals(0, page.total);
  }

  @Test
  public void legacyFallbackKeepsStablePositionAndReconcilesWithoutDeletingOtherRecords()
      throws Exception {
    repository();
    Content first = new Content(cms.normalize(source("A", "1$https://a.test/1.mp4")));
    Content second =
        new Content(cms.normalize(source("A", "1$https://a.test/other.mp4").put("vod_id", 9)));
    repo.storage
        .submit(
            () -> {
              repo.store.put("history", second, 0, second.episodes.get(0).id, 111);
              return null;
            })
        .get();
    repo.migrationError = "simulated migration failure";
    repo.save(first, 0, 654321, 900000);
    AppDatabase.Record saved = repo.storage.submit(() -> repo.saved("history", first)).get();
    assertEquals(654321, saved.position);
    assertEquals(first.episodes.get(0).id, saved.episodeId);
    assertEquals(900000, new JSONObject(saved.json).getLong("duration_ms"));
    repo.storage
        .submit(
            () -> {
              repo.store.migrate();
              repo.store.migrate();
              return null;
            })
        .get();
    assertEquals(
        654321,
        repo.storage
            .submit(() -> repo.store.db.data().find("history", first.legacyId()).position)
            .get()
            .longValue());
    assertEquals(
        111,
        repo.storage
            .submit(() -> repo.store.db.data().find("history", second.legacyId()).position)
            .get()
            .longValue());
  }

  Content newsProgramme() throws Exception {
    long now = SourceCatalog.Cms.timestamp("2026-09-24 12:00:00");
    JSONObject raw =
        new NewsCatalog()
            .parse(0, new JSONObject().put("list", new JSONArray().put(newsRow(now, 42))), now, "")
            .items
            .get(0);
    return new Content(raw);
  }

  @Test
  public void compactNewsNavigationRestoresOneProgrammeWithoutResolvingMedia() throws Exception {
    repository();
    Content original = newsProgramme();
    Content card = new Content(Library.compact(original.raw));
    assertTrue(card.episodes.isEmpty());
    Content detail = repo.workers.submit(() -> repo.loadDetail(card)).get();
    assertEquals(1, detail.episodes.size());
    assertEquals(original.episodes.get(0).id, detail.episodes.get(0).id);
    assertEquals(original.key.id, detail.episodes.get(0).sourceId);
    assertEquals(original.title, detail.title);
    assertEquals(original.cover, detail.cover);
    assertEquals(original.key.id, detail.episodes.get(0).routes.get(0).url);
    assertFalse(SourceCatalog.media(detail.episodes.get(0).routes.get(0).url));
  }

  @Test
  public void newsLegacySnapshotRetainsDateAndStableResumeAcrossDetailRestore() throws Exception {
    repository();
    Content original = newsProgramme();
    repo.migrationError = "simulated migration failure";
    repo.save(original, 0, 120000, 1800000);
    AppDatabase.Record saved = repo.storage.submit(() -> repo.saved("history", original)).get();
    Content card = new Content(new JSONObject(saved.json));
    assertTrue(card.episodes.isEmpty());
    Content detail = repo.workers.submit(() -> repo.loadDetail(card)).get();
    assertEquals(original.key, detail.key);
    assertEquals(original.date, detail.date);
    assertEquals(original.updated, detail.updated);
    assertEquals(original.genres, detail.genres);
    assertEquals(saved.episodeId, detail.episodes.get(0).id);
    assertEquals(120000, saved.position);
    assertEquals(1800000, detail.raw.getLong("duration_ms"));
  }

  @Test
  public void invalidNewsIdentityCannotCreatePlayableQueueEntry() throws Exception {
    repository();
    JSONObject snapshot = Library.compact(newsProgramme().raw).put("source_item_id", "invalid");
    try {
      repo.workers.submit(() -> repo.loadDetail(new Content(snapshot))).get();
      fail("Invalid GUID must remain unplayable");
    } catch (ExecutionException expected) {
      assertEquals("无效节目身份", expected.getCause().getMessage());
    }
  }

  @Test
  public void browsingBacklogCannotBlockDetailOrCurrentMediaResolution() throws Exception {
    repository();
    CountDownLatch entered = new CountDownLatch(3);
    CountDownLatch release = new CountDownLatch(1);
    for (int i = 0; i < 3; i++) {
      repo.workers.submit(
          () -> {
            entered.countDown();
            release.await();
            return null;
          });
    }
    assertTrue(entered.await(2, TimeUnit.SECONDS));
    java.util.concurrent.atomic.AtomicInteger completed =
        new java.util.concurrent.atomic.AtomicInteger();
    java.util.concurrent.atomic.AtomicReference<String> error =
        new java.util.concurrent.atomic.AtomicReference<>();
    try {
      repo.detail(
          new Content(Library.compact(newsProgramme().raw)),
          new CatalogRepository.Callback<Content>() {
            public void result(Content value) {
              if (value.episodes.size() == 1) completed.incrementAndGet();
            }

            public void error(String message) {
              error.set(message);
            }
          });
      JSONObject raw =
          new JSONObject()
              .put("source_id", "liangzi")
              .put("source_item_id", "8")
              .put("series_id", "liangzi:8")
              .put("series_name", "真实节目")
              .put("vid_list", new JSONArray().put("https://example.test/one.mp4"))
              .put("episode_names", new JSONArray().put("第一集"));
      repo.resolve(
          new Content(raw),
          0,
          0,
          new CatalogRepository.Callback<CatalogRepository.Resolved>() {
            public void result(CatalogRepository.Resolved value) {
              completed.incrementAndGet();
            }

            public void error(String message) {
              error.set(message);
            }
          });
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
      while (completed.get() < 2 && error.get() == null && System.nanoTime() < deadline) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        Thread.sleep(10);
      }
      assertNull(error.get());
      assertEquals(2, completed.get());
    } finally {
      release.countDown();
    }
  }

  @Test
  public void sourceBatchHasOneDeadlineAndKeepsCompletedResults() throws Exception {
    CountDownLatch release = new CountDownLatch(1);
    CountDownLatch cancelled = new CountDownLatch(5);
    repository(
        new SourceCatalog.Cms(
            "liangzi",
            "量子",
            "https://example.test/api",
            13,
            new int[] {13, 14, 15, 16, 21, 22, 23, 24}) {
          @Override
          SourceCatalog.Page fetchFiltered(int type, Filter filter, int page) throws Exception {
            if (type != 14) {
              try {
                release.await();
              } catch (InterruptedException expected) {
                cancelled.countDown();
                throw expected;
              }
            }
            JSONObject raw =
                new JSONObject()
                    .put("source_id", "liangzi")
                    .put("source_item_id", "14")
                    .put("series_id", "liangzi:14")
                    .put("series_name", "已成功取得的节目");
            return new SourceCatalog.Page(Collections.singletonList(raw), false, 0);
          }
        });
    try {
      Page page =
          repo.workers
              .submit(
                  () ->
                      repo.load(
                          new Filter(Kind.SERIES, "", "", "", ""),
                          null,
                          TimeUnit.SECONDS.toNanos(1)))
              .get(2, TimeUnit.SECONDS);
      assertEquals(1, page.items.size());
      assertEquals("14", page.items.get(0).key.id);
      assertTrue(page.errors.containsKey("量子"));
      assertEquals(Integer.valueOf(2), page.cursor.pages.get("liangzi:14"));
      assertNull(page.cursor.pages.get("liangzi:13"));
      assertTrue(page.more);
      assertTrue(cancelled.await(2, TimeUnit.SECONDS));
    } finally {
      release.countDown();
    }
  }

  SourceCatalog.Source catalogueSource(boolean fail) {
    return new SourceCatalog.Source() {
      public String id() {
        return "hema";
      }

      public String name() {
        return "星河";
      }

      public SourceCatalog.Page fetch(String query, int page) throws Exception {
        if (fail) throw new java.io.IOException("来源网络不可用");
        JSONObject row =
            new JSONObject()
                .put("source_id", "hema")
                .put("source_item_id", "7")
                .put("series_id", "hema:7")
                .put("series_name", "真实短剧");
        return new SourceCatalog.Page(Collections.singletonList(row), false, 0);
      }

      public JSONObject detail(String id) {
        return new JSONObject();
      }
    };
  }

  @Test
  public void optionalCacheWriteFailureDoesNotDiscardOnlineContents() throws Exception {
    repository(catalogueSource(false));
    // Fault injection affects only this test's fresh database, never application user data.
    repo.storage
        .submit(
            () -> {
              repo.store
                  .db
                  .getOpenHelper()
                  .getWritableDatabase()
                  .execSQL(
                      "CREATE TRIGGER reject_catalog_write BEFORE INSERT ON catalog "
                          + "BEGIN SELECT RAISE(FAIL, 'injected full disk'); END");
              return null;
            })
        .get();
    Page page =
        repo.workers.submit(() -> repo.load(new Filter(Kind.SHORT, "", "", "", ""), null)).get();
    assertEquals(1, page.items.size());
    assertEquals("7", page.items.get(0).key.id);
    assertFalse(page.offline);
    assertFalse(page.more);
    assertTrue(page.errors.get("本机目录缓存").contains("缓存写入失败"));
    assertTrue(page.errors.get("本机目录缓存").contains("injected full disk"));
  }

  @Test
  public void failedCacheReadNeverClaimsOfflineContentsAreAvailable() throws Exception {
    repository(catalogueSource(true));
    repo.storage
        .submit(
            () -> {
              repo.store
                  .db
                  .getOpenHelper()
                  .getWritableDatabase()
                  .execSQL("ALTER TABLE catalog RENAME TO unavailable_catalog_for_test");
              return null;
            })
        .get();
    Page page =
        repo.workers.submit(() -> repo.load(new Filter(Kind.SHORT, "", "", "", ""), null)).get();
    assertTrue(page.items.isEmpty());
    assertFalse(page.offline);
    assertTrue(page.errors.containsKey("星河"));
    assertTrue(page.errors.get("本机目录缓存").contains("缓存读取失败"));
    assertTrue(page.more);
  }

  @Test
  public void offlineSearchSkipsCorruptCacheAndKeepsValidActualResults() throws Exception {
    repository(catalogueSource(true));
    Filter filter = new Filter(Kind.SHORT, "", "", "", "真实短剧");
    repo.storage
        .submit(
            () -> {
              AppDatabase.CachedPage broken = new AppDatabase.CachedPage();
              broken.identity = filter.cacheKey();
              broken.json = "invalid-json";
              broken.updated = 2000;
              repo.store.db.data().cache(broken);
              AppDatabase.CachedPage valid = new AppDatabase.CachedPage();
              valid.identity = "previous-browse";
              valid.json =
                  new JSONArray()
                      .put(
                          new JSONObject()
                              .put("source_id", "hema")
                              .put("source_item_id", "7")
                              .put("series_id", "hema:7")
                              .put("series_name", "真实短剧"))
                      .toString();
              valid.updated = 1000;
              repo.store.db.data().cache(valid);
              return null;
            })
        .get();
    Page page = repo.workers.submit(() -> repo.load(filter, null)).get();
    assertEquals(1, page.items.size());
    assertEquals("真实短剧", page.items.get(0).title);
    assertTrue(page.offline);
    assertEquals(1000, page.at);
    assertTrue(page.errors.containsKey("本机目录缓存"));
    assertTrue(page.cursor.seen.contains(page.items.get(0).key.stable()));
  }
}
