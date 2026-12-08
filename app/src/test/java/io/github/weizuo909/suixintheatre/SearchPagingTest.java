package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;
import static org.junit.Assert.*;

import android.app.Application;
import android.os.Looper;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class SearchPagingTest {
  CatalogRepository repository;
  TheatreModel model;

  void setup(SourceCatalog.Source source) throws Exception {
    Application app = RuntimeEnvironment.getApplication();
    app.deleteDatabase("theatre.db");
    app.getSharedPreferences("library", 0).edit().clear().commit();
    repository = new CatalogRepository(app, new SourceCatalog(Collections.singletonList(source)));
    repository.storage.submit(() -> {}).get();
  }

  JSONObject item(String id, String name, String provider) throws Exception {
    return new JSONObject()
        .put("series_id", provider + ":" + id)
        .put("source_id", provider)
        .put("source_item_id", id)
        .put("series_name", name);
  }

  @After
  public void close() throws Exception {
    if (model != null) model.onCleared();
    else if (repository != null) repository.close();
    if (repository != null) repository.storage.awaitTermination(5, TimeUnit.SECONDS);
  }

  @Test
  public void onlyExactTitlesAndAliasesSurviveOnlineAndCachedSearch() throws Exception {
    Filter search = new Filter(Kind.SHORT, "", "", "", "《爱 情》");
    List<Content> items = new ArrayList<>();
    JSONObject oldHit = item("1", "迟到四十年的婚礼", "hema").put("catalog_search_query", "爱情");
    CatalogRepository.append(Arrays.asList(oldHit, item("2", "错位爱情", "hema"),
        item("3", "爱情", "hema"), item("4", "爱情", "movie_liangzi").put("is_movie", true)),
        search, new Cursor(), items);
    assertEquals(1, items.size());
    assertEquals("3", items.get(0).key.id);
    assertFalse(search.accepts(new Content(oldHit)));
    assertFalse(new Filter(Kind.SHORT, "", "", "", "！").accepts(items.get(0)));
    Content film = new Content(item("5", "雪山", "movie_baofeng").put("is_movie", true)
        .put("movie_aliases", new JSONArray().put("Snow Peak / Winter Sky")));
    assertTrue(new Filter(Kind.MOVIE, "", "", "", "ＳＮＯＷ PEAK").accepts(film));
    assertFalse(new Filter(Kind.MOVIE, "", "", "", "Snow").accepts(film));
    assertFalse(new Filter(Kind.SHORT, "", "", "", "长相思").accepts(
        new Content(item("6", "长相思 第二季", "hema"))));
  }

  @Test
  public void emptyFilteredPageKeepsIndependentCursorAndNextPageFindsRealMatch() throws Exception {
    List<Integer> pages = Collections.synchronizedList(new ArrayList<>());
    setup(
        new SourceCatalog.Cms(
            "liangzi",
            "量子",
            "https://example.test",
            13,
            new int[] {13, 14, 15, 16, 21, 22, 23, 24}) {
          @Override
          SourceCatalog.Page fetchFiltered(int category, Filter filter, int page) throws Exception {
            assertEquals(13, category);
            pages.add(page);
            JSONObject row =
                item(Integer.toString(page), page == 1 ? "家庭故事" : "真实犯罪故事", "liangzi")
                    .put("series_area", "大陆")
                    .put("series_year", "2025")
                    .put("series_genres", new JSONArray().put(page == 1 ? "家庭" : "悬疑/犯罪"));
            return new SourceCatalog.Page(Collections.singletonList(row), page < 2, 0);
          }
        });
    Filter filter = new Filter(Kind.SERIES, "犯罪", "中国大陆", "2025", "");
    Page first = repository.load(filter, null);
    assertTrue(first.items.isEmpty());
    assertTrue(first.more);
    assertEquals(Integer.valueOf(2), first.cursor.pages.get("liangzi:13"));
    Page second = repository.load(filter, first.cursor);
    assertEquals(1, second.items.size());
    assertFalse(second.more);
    assertEquals("真实犯罪故事", second.items.get(0).title);
    assertEquals(Arrays.asList(1, 2), pages);
    assertTrue(TheatreModel.cursorAdvanced(first.cursor, second.cursor));
    Cursor onlyRotation = first.cursor.copy();
    onlyRotation.pages.put("@lane", 100);
    assertFalse(TheatreModel.cursorAdvanced(first.cursor, onlyRotation));
  }

  @Test
  public void accumulatedSearchPagesAppendUniqueTitlesAndExhaustionStopsNewRequests()
      throws Exception {
    AtomicInteger calls = new AtomicInteger();
    setup(
        new SourceCatalog.Source() {
          public String id() {
            return "hema";
          }

          public String name() {
            return "星河";
          }

          public JSONObject detail(String id) {
            return new JSONObject();
          }

          public SourceCatalog.Page fetch(String query, int page) throws Exception {
            calls.incrementAndGet();
            assertEquals("爱情", query);
            return new SourceCatalog.Page(
                page == 1
                    ? Collections.singletonList(item("1", "爱情", "hema"))
                    : Arrays.asList(item("1", "爱情", "hema"), item("2", "爱情", "hema")),
                page < 2,
                0);
          }
        });
    model = new TheatreModel(RuntimeEnvironment.getApplication(), repository);
    TheatreModel.Listing listing = model.listing(new Filter(Kind.SHORT, "", "", "", "爱情"));
    await(listing);
    assertEquals(1, listing.items.size());
    model.load(listing, false);
    model.load(listing, false);
    await(listing);
    assertEquals(2, listing.items.size());
    assertEquals(2, calls.get());
    assertFalse(listing.more);
    model.load(listing, false);
    assertEquals(2, calls.get());
  }

  void await(TheatreModel.Listing listing) throws Exception {
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    while (listing.loading && System.nanoTime() < end) {
      Shadows.shadowOf(Looper.getMainLooper()).idle();
      Thread.sleep(10);
    }
    assertFalse(listing.loading);
    assertTrue(listing.errors.toString(), listing.errors.isEmpty());
  }

  @Test
  public void countryAliasesAndRealGenreFieldsDoNotMergeDifferentCountriesOrGenres()
      throws Exception {
    assertTrue(regionMatches("中国香港", "香港"));
    assertTrue(regionMatches("中国台湾", "台灣"));
    assertTrue(regionMatches("美国", "USA / 英国"));
    assertTrue(regionMatches("英国", "United Kingdom"));
    assertFalse(regionMatches("美国", "英国"));
    assertFalse(regionMatches("英国", "美国"));
    Content c =
        new Content(
            item("1", "真实剧集", "liangzi")
                .put("series_area", "英国")
                .put("series_genres", new JSONArray().put("悬疑/惊悚、犯罪")));
    assertTrue(new Filter(Kind.SERIES, "犯罪", "英国", "", "").accepts(c));
    assertTrue(new Filter(Kind.SERIES, "惊悚", "英国", "", "").accepts(c));
    assertFalse(new Filter(Kind.SERIES, "恐怖", "英国", "", "").accepts(c));
    assertFalse(new Filter(Kind.SERIES, "犯罪", "美国", "", "").accepts(c));
  }
}
