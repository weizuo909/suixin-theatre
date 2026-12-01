package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;
import static org.junit.Assert.*;

import android.app.Application;
import android.os.Looper;
import androidx.lifecycle.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class ListingLifecycleTest {
  CatalogRepository repository;
  TheatreModel model;
  final List<CountDownLatch> releases = new ArrayList<>();

  static final class Owner implements LifecycleOwner {
    final LifecycleRegistry lifecycle = new LifecycleRegistry(this);

    Owner() {
      lifecycle.setCurrentState(Lifecycle.State.STARTED);
    }

    public Lifecycle getLifecycle() {
      return lifecycle;
    }
  }

  interface Fetch {
    SourceCatalog.Page fetch(String query, int page) throws Exception;
  }

  SourceCatalog.Source source(Fetch fetch) {
    return new SourceCatalog.Source() {
      public String id() {
        return "hema";
      }

      public String name() {
        return "星河";
      }

      public SourceCatalog.Page fetch(String query, int page) throws Exception {
        return fetch.fetch(query, page);
      }

      public JSONObject detail(String id) {
        return new JSONObject();
      }
    };
  }

  JSONObject item(String provider, String id) throws Exception {
    return new JSONObject()
        .put("source_id", provider)
        .put("source_item_id", id)
        .put("series_id", provider + ":" + id)
        .put("series_name", id);
  }

  void setup(SourceCatalog.Source source, boolean withModel) throws Exception {
    Application app = RuntimeEnvironment.getApplication();
    app.deleteDatabase("theatre.db");
    app.getSharedPreferences("library", 0).edit().clear().commit();
    repository = new CatalogRepository(app, new SourceCatalog(Collections.singletonList(source)));
    repository.storage.submit(() -> {}).get();
    if (withModel) model = new TheatreModel(app, repository);
  }

  CountDownLatch gate() {
    CountDownLatch gate = new CountDownLatch(1);
    releases.add(gate);
    return gate;
  }

  void await(BooleanSupplier condition) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idle();
      Thread.sleep(10);
    }
    assertTrue("Expected asynchronous state was not delivered", condition.getAsBoolean());
  }

  @After
  public void close() throws Exception {
    for (CountDownLatch gate : releases) gate.countDown();
    if (model != null) model.onCleared();
    else if (repository != null) repository.close();
    if (repository != null) repository.storage.awaitTermination(5, TimeUnit.SECONDS);
  }

  @Test
  public void firstSuccessfulCategoryIsDeliveredWhileFiveOthersAreStillBlocked() throws Exception {
    CountDownLatch slow = gate();
    setup(
        new SourceCatalog.Cms(
            "liangzi",
            "量子",
            "https://example.test",
            13,
            new int[] {13, 14, 15, 16, 21, 22, 23, 24}) {
          @Override
          SourceCatalog.Page fetchFiltered(int type, Filter filter, int page) throws Exception {
            if (type != 14) slow.await();
            return new SourceCatalog.Page(
                Collections.singletonList(item("liangzi", "series-" + type)), false, 0);
          }
        },
        false);
    AtomicReference<Page> first = new AtomicReference<>();
    CountDownLatch arrived = new CountDownLatch(1);
    Future<Page> finalResult =
        repository.workers.submit(
            () ->
                repository.load(
                    new Filter(Kind.SERIES, "", "", "", ""),
                    null,
                    TimeUnit.SECONDS.toNanos(10),
                    page -> {
                      if (!page.items.isEmpty() && first.compareAndSet(null, page))
                        arrived.countDown();
                    }));
    assertTrue(arrived.await(2, TimeUnit.SECONDS));
    assertEquals("series-14", first.get().items.get(0).key.id);
    assertFalse(finalResult.isDone());
    slow.countDown();
    assertEquals(6, finalResult.get(3, TimeUnit.SECONDS).items.size());
    assertEquals(1, first.get().items.size());
  }

  @Test
  public void oldHomeOwnerCannotCancelNewBrowseOwnerOfSameListing() throws Exception {
    CountDownLatch response = gate();
    setup(
        source(
            (q, p) -> {
              response.await();
              return new SourceCatalog.Page(
                  Collections.singletonList(item("hema", "shared")), false, 0);
            }),
        true);
    Filter filter = new Filter(Kind.SHORT, "", "", "", "");
    TheatreModel.Listing listing = model.listing(filter);
    Owner home = new Owner(), browse = new Owner();
    listing.state.observe(home, value -> {});
    listing.state.observe(browse, value -> {});
    RequestScope request = listing.request;
    model.release(listing, home);
    assertFalse(request.cancelled());
    assertTrue(listing.loading);
    response.countDown();
    await(() -> !listing.loading && listing.items.size() == 1);
    assertEquals("shared", listing.items.get(0).key.id);
    model.release(listing, browse);
    assertFalse(listing.loading);
    assertFalse(listing.state.hasObservers());
  }

  @Test
  public void movieListingShowsOneCardAndRetainsBothVersions() throws Exception {
    setup(
        new SourceCatalog.MovieCms(
            "movie_feifan", "电影 · 非凡", "https://example.test",
            new int[] {6, 7, 8, 9, 10, 11, 12, 20, 49}) {
          @Override
          SourceCatalog.Page fetchFiltered(int type, Filter filter, int page) throws Exception {
            List<JSONObject> records = new ArrayList<>();
            for (String id : new String[] {"1", "2"})
              records.add(item("movie_feifan", id)
                  .put("series_name", id.equals("1") ? "夺命狂花2026" : "夺命狂花")
                  .put("series_year", "2026").put("is_movie", true)
                  .put("movie_genre", "动作")
                  .put("vid_list", new JSONArray().put("https://video.test/" + id + ".m3u8")));
            return new SourceCatalog.Page(records, false, 0);
          }
        },
        true);
    TheatreModel.Listing listing = model.listing(new Filter(Kind.MOVIE, "动作", "", "", ""));
    await(() -> !listing.loading && !listing.items.isEmpty());
    assertEquals(1, listing.items.size());
    assertEquals(2, ContentDeduplication.options(listing.items.get(0)).size());
  }

  @Test
  public void seriesListingShowsOneCardAndRetainsBothLanguageVersions() throws Exception {
    setup(
        new SourceCatalog.Cms("liangzi", "长剧 · 量子", "https://example.test", 13,
            new int[] {13, 14, 15, 16, 21, 22, 23, 24}) {
          @Override
          SourceCatalog.Page fetchFiltered(int type, Filter filter, int page) throws Exception {
            if (type != 14) return new SourceCatalog.Page(Collections.emptyList(), false, 0);
            List<JSONObject> records = new ArrayList<>();
            for (String id : new String[] {"151253", "151252"})
              records.add(item("liangzi", id)
                  .put("series_name", id.equals("151253")
                      ? "爱·回家之三代同糖粤语" : "爱·回家之三代同糖国语")
                  .put("series_year", "2026")
                  .put("series_douban_id", "38517173")
                  .put("vid_list", new JSONArray().put("https://video.test/" + id + ".m3u8")));
            return new SourceCatalog.Page(records, false, 0);
          }
        },
        true);
    TheatreModel.Listing listing = model.listing(new Filter(Kind.SERIES, "", "", "", ""));
    await(() -> !listing.loading && !listing.items.isEmpty());
    assertEquals(1, listing.items.size());
    assertEquals(2, ContentDeduplication.options(listing.items.get(0)).size());
  }

  @Test
  public void queuedOldProgressCannotPolluteRefreshedGeneration() throws Exception {
    CountDownLatch oldSlow = gate();
    AtomicInteger category14Calls = new AtomicInteger();
    AtomicInteger category13Calls = new AtomicInteger();
    setup(
        new SourceCatalog.Cms(
            "liangzi",
            "量子",
            "https://example.test",
            13,
            new int[] {13, 14, 15, 16, 21, 22, 23, 24}) {
          @Override
          SourceCatalog.Page fetchFiltered(int type, Filter filter, int page) throws Exception {
            if (type != 14 && category13Calls.incrementAndGet() <= 5) oldSlow.await();
            int request = type == 14 ? category14Calls.incrementAndGet() : 2;
            return new SourceCatalog.Page(
                Collections.singletonList(item("liangzi", request == 1 ? "old" : "new")), false, 0);
          }
        },
        true);
    // Finish constructor work before checking the paused queue, so the pending callback below
    // must belong to this old catalogue generation rather than library or channel initialization.
    await(() -> repository.active.isEmpty());
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    TheatreModel.Listing listing = model.listing(new Filter(Kind.SERIES, "", "", "", ""));
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    while ((category14Calls.get() == 0 || Shadows.shadowOf(Looper.getMainLooper()).isIdle())
        && System.nanoTime() < deadline) Thread.sleep(10);
    assertTrue("The old successful category must finish", category14Calls.get() > 0);
    assertFalse(
        "Its incremental callback must already be queued before refresh",
        Shadows.shadowOf(Looper.getMainLooper()).isIdle());
    assertTrue("The queued callback has not yet modified the listing", listing.items.isEmpty());
    model.load(listing, true);
    oldSlow.countDown();
    await(() -> !listing.loading && !listing.items.isEmpty());
    assertTrue(listing.items.stream().noneMatch(c -> c.key.id.equals("old")));
    assertEquals("new", listing.items.get(0).key.id);
  }

  @Test
  public void emptyFailedListingRetriesOnReentryOnlyOnce() throws Exception {
    AtomicInteger calls = new AtomicInteger();
    setup(
        source(
            (q, p) -> {
              calls.incrementAndGet();
              throw new java.io.IOException("request timed out");
            }),
        true);
    Filter filter = new Filter(Kind.SHORT, "", "", "", "");
    TheatreModel.Listing listing = model.listing(filter);
    await(() -> !listing.loading && !listing.errors.isEmpty());
    assertEquals(1, calls.get());
    assertSame(listing, model.listing(filter));
    await(() -> !listing.loading && calls.get() == 2);
    for (int i = 0; i < 10; i++) model.listing(filter);
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    assertEquals(2, calls.get());
    assertTrue(listing.errors.get("星河").contains("timed out"));
  }
}
