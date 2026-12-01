package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;
import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class ContentDeduplicationTest {
  private Content series(String id, String name, String year, String alias,
      String douban, String language) throws Exception {
    return new Content(new JSONObject()
        .put("source_id", "liangzi")
        .put("source_item_id", id)
        .put("series_id", "liangzi:" + id)
        .put("series_name", name)
        .put("series_year", year)
        .put("series_aliases", new JSONArray().put(alias))
        .put("series_douban_id", douban)
        .put("series_language", language)
        .put("vid_list", new JSONArray().put("https://video.test/" + id + ".m3u8"))
        .put("episode_names", new JSONArray().put("第01集")));
  }

  private Content movie(String source, String id, String name, String year, String alias,
      String version) throws Exception {
    return new Content(new JSONObject()
        .put("source_id", source)
        .put("source_item_id", id)
        .put("series_id", source + ":" + id)
        .put("series_name", name)
        .put("series_year", year)
        .put("is_movie", true)
        .put("movie_aliases", new JSONArray().put(alias))
        .put("vid_list", new JSONArray().put("https://video.test/" + id + ".m3u8"))
        .put("episode_names", new JSONArray().put(version)));
  }

  @Test public void sameFilmFromTwoSourcesKeepsBothPlayableVersions() throws Exception {
    Content feifan = movie("movie_feifan", "99524", "黄金时段2026", "2026", "Prime Time", "TC中字");
    Content baofeng = movie("movie_baofeng", "163547", "黄金时段2026", "2026", "Prime Time", "TC");
    List<Content> grouped = ContentDeduplication.group(Arrays.asList(feifan, baofeng));
    assertEquals(1, grouped.size());
    assertEquals(feifan.key, grouped.get(0).key);
    List<Content> options = ContentDeduplication.options(grouped.get(0));
    assertEquals(2, options.size());
    assertEquals("TC中字", options.get(0).episodes.get(0).name);
    assertEquals("TC", options.get(1).episodes.get(0).name);
    assertEquals(baofeng.key, ContentDeduplication.select(grouped.get(0), options.get(1)).key);
    assertEquals(2, ContentDeduplication.options(ContentDeduplication.select(grouped.get(0), options.get(1))).size());
    JSONObject restored = new JSONObject(DetailFragment.create(grouped.get(0)).getArguments().getString("content"));
    assertEquals(2, restored.getJSONArray("movie_options").length());
  }

  @Test public void yearSuffixAndTranslatedTitleMergeButDifferentFilmYearStaysSeparate() throws Exception {
    Content named = movie("movie_feifan", "99510", "夺命狂花2026", "2026", "Desperate Blossom", "HD中字");
    Content bare = movie("movie_baofeng", "8473", "夺命狂花", "2026", "Desperate Blossom", "HD");
    Content sameSource = movie("movie_baofeng", "163527", "夺命狂花2026", "2026", "Desperate Blossom", "HD");
    Content english = movie("movie_liangzi", "999", "Desperate Blossom", "2026", "夺命狂花", "正片");
    Content older = movie("movie_liangzi", "53383", "夺命狂花", "2023", "Desperate Blossom", "HD");
    List<Content> grouped = ContentDeduplication.group(Arrays.asList(named, bare, sameSource, english, older));
    assertEquals(2, grouped.size());
    assertEquals(4, ContentDeduplication.options(grouped.get(0)).size());
    assertEquals(1, ContentDeduplication.options(grouped.get(1)).size());
    assertEquals("2023", grouped.get(1).year);
  }

  @Test public void duplicateRecordDoesNotCreateDuplicateOption() throws Exception {
    Content one = movie("movie_feifan", "99524", "黄金时段2026", "2026", "Prime Time", "TC中字");
    List<Content> grouped = ContentDeduplication.group(Arrays.asList(one, one));
    assertEquals(1, grouped.size());
    assertEquals(1, ContentDeduplication.options(grouped.get(0)).size());
  }

  @Test public void regroupingAndSavedDetailKeepOnlyOneCardWithAllVersions() throws Exception {
    Content first = movie("movie_feifan", "99524", "黄金时段2026", "2026", "Prime Time", "TC中字");
    Content second = movie("movie_baofeng", "163547", "黄金时段2026", "2026", "Prime Time", "TC");
    Content grouped = ContentDeduplication.group(Arrays.asList(first, second)).get(0);
    assertEquals(2, ContentDeduplication.options(ContentDeduplication.group(Arrays.asList(grouped)).get(0)).size());
    String card = DetailFragment.create(grouped).getArguments().getString("content");
    assertEquals(2, new JSONObject(card).getJSONArray("movie_options").length());
    SourceCatalog.Source source = new SourceCatalog.Source() {
      public String id() { return "movie_feifan"; }
      public String name() { return "电影 · 非凡"; }
      public SourceCatalog.Page fetch(String keyword, int page) { throw new UnsupportedOperationException(); }
      public JSONObject detail(String id) throws Exception { return new JSONObject().put("seriesDetail", first.raw); }
    };
    CatalogRepository repo = new CatalogRepository(RuntimeEnvironment.getApplication(),
        new SourceCatalog(Arrays.asList(source)));
    try {
      Content detail = repo.loadDetail(grouped);
      assertEquals(2, ContentDeduplication.options(detail).size());
      assertEquals(first.key, detail.key);
    } finally {
      repo.close();
    }
  }

  @Test public void sourceNormalizesAlternateNamesForTranslatedTitleMatching() throws Exception {
    SourceCatalog.MovieCms source = new SourceCatalog.MovieCms("movie_feifan", "电影 · 非凡",
        "https://example.test/api", new int[] {6, 7, 8, 9, 10, 11, 12, 20});
    JSONObject normalized = source.normalize(new JSONObject()
        .put("vod_id", "42")
        .put("vod_name", "夺命狂花2026")
        .put("vod_year", "2026")
        .put("vod_sub", "Desperate Blossom")
        .put("vod_en", "duomingkuanghua2026")
        .put("vod_douban_id", 38902902)
        .put("vod_play_url", "正片$https://example.test/42.m3u8"));
    assertEquals("Desperate Blossom", normalized.getJSONArray("movie_aliases").getString(0));
    assertEquals("duomingkuanghua2026", normalized.getJSONArray("movie_aliases").getString(1));
    assertEquals("38902902", normalized.getString("movie_douban_id"));
  }

  @Test public void sharedMovieIdLinksChineseAndEnglishTitlesWithoutSharedWords() throws Exception {
    Content chinese = new Content(new JSONObject(movie("movie_feifan", "1", "黄金时段", "2026", "", "TC中字").raw.toString())
        .put("movie_douban_id", "37087760"));
    Content english = new Content(new JSONObject(movie("movie_baofeng", "2", "Prime Time", "2026", "", "TC").raw.toString())
        .put("movie_douban_id", "37087760"));
    Content differentYear = new Content(new JSONObject(movie("movie_liangzi", "3", "Prime Time", "2021", "", "HD").raw.toString())
        .put("movie_douban_id", "37087760"));
    List<Content> grouped = ContentDeduplication.group(Arrays.asList(chinese, english, differentYear));
    assertEquals(2, grouped.size());
    assertEquals(2, ContentDeduplication.options(grouped.get(0)).size());
  }

  @Test public void genericEditionAliasCannotMergeUnrelatedFilms() throws Exception {
    Content first = movie("movie_feifan", "10", "星空来信", "2026", "完整版", "HD");
    Content second = movie("movie_baofeng", "11", "山海之间", "2026", "完整版", "HD");
    assertEquals(2, ContentDeduplication.group(Arrays.asList(first, second)).size());
  }

  @Test public void freshListingChoicesReplaceStaleRetainedDetailChoices() throws Exception {
    Content first = movie("movie_feifan", "1", "黄金时段2026", "2026", "Prime Time", "TC中字");
    Content second = movie("movie_baofeng", "2", "黄金时段2026", "2026", "Prime Time", "TC");
    Content oldDetail = ContentDeduplication.group(Arrays.asList(first)).get(0);
    Content freshCard = ContentDeduplication.group(Arrays.asList(first, second)).get(0);
    assertEquals(2, ContentDeduplication.options(ContentDeduplication.select(freshCard, oldDetail)).size());
  }

  @Test public void mandarinAndCantoneseSeriesShareOneCardWithBothPlayableRecords() throws Exception {
    Content cantonese = series("156281", "死有对证粤语", "2026", "", "36442664", "粤语");
    Content mandarin = series("156280", "死有对证国语", "2026", "", "36442664", "粤语");
    List<Content> grouped = ContentDeduplication.group(Arrays.asList(cantonese, mandarin));
    assertEquals(1, grouped.size());
    assertEquals(Kind.SERIES, grouped.get(0).key.kind);
    assertEquals(2, ContentDeduplication.options(grouped.get(0)).size());
    assertTrue(ContentDeduplication.label(ContentDeduplication.options(grouped.get(0)).get(0)).contains("粤语"));
    assertTrue(ContentDeduplication.label(ContentDeduplication.options(grouped.get(0)).get(1)).contains("国语"));
    assertEquals(mandarin.key, ContentDeduplication.select(grouped.get(0), mandarin).key);
    JSONObject card = new JSONObject(DetailFragment.create(grouped.get(0)).getArguments().getString("content"));
    assertEquals(2, card.getJSONArray("series_options").length());
    assertEquals(2, ContentDeduplication.options(ContentDeduplication.group(grouped).get(0)).size());
  }

  @Test public void languageSuffixGroupsSeriesWithoutDoubanButKeepsDifferentYearsApart() throws Exception {
    Content mandarin = series("1", "新闻女王2国语", "2025", "The Queen of News 2", "", "");
    Content cantonese = series("2", "新闻女王2粤语", "2025", "The Queen of News 2", "", "");
    Content oldSeason = series("3", "新闻女王2粤语", "2024", "The Queen of News 2", "", "");
    List<Content> grouped = ContentDeduplication.group(Arrays.asList(mandarin, cantonese, oldSeason));
    assertEquals(2, grouped.size());
    assertEquals(2, ContentDeduplication.options(grouped.get(0)).size());
    assertEquals("2024", grouped.get(1).year);
  }

  @Test public void reportedThreeGenerationsLanguageVersionsShareOneCard() throws Exception {
    Content cantonese = series("151253", "爱·回家之三代同糖粤语", "2026", "", "", "粤语");
    Content mandarin = series("151252", "爱·回家之三代同糖国语", "2026", "", "", "粤语");
    List<Content> grouped = ContentDeduplication.group(Arrays.asList(cantonese, mandarin));
    assertEquals(1, grouped.size());
    assertEquals("爱·回家之三代同糖", grouped.get(0).title);
    List<Content> choices = ContentDeduplication.options(grouped.get(0));
    assertEquals(2, choices.size());
    assertEquals(cantonese.key, choices.get(0).key);
    assertEquals(mandarin.key, choices.get(1).key);
    assertEquals(mandarin.key, ContentDeduplication.select(grouped.get(0), choices.get(1)).key);
    assertTrue(ContentDeduplication.label(choices.get(0)).contains("粤语"));
    assertTrue(ContentDeduplication.label(choices.get(1)).contains("国语"));
    assertFalse(ContentDeduplication.label(choices.get(1)).contains("国语 · 粤语"));
    List<Content> regrouped = ContentDeduplication.options(ContentDeduplication.group(grouped).get(0));
    assertEquals("爱·回家之三代同糖粤语", regrouped.get(0).title);
    assertEquals("爱·回家之三代同糖国语", regrouped.get(1).title);
  }

  @Test public void genericSeriesSubtitleCannotMergeUnrelatedShows() throws Exception {
    Content first = series("10", "海岸追踪国语", "2026", "The Series", "", "国语");
    Content second = series("11", "城中故事粤语", "2026", "The Series", "", "粤语");
    assertEquals(2, ContentDeduplication.group(Arrays.asList(first, second)).size());
  }

  @Test public void missingYearAndDifferentKindsNeverMergeWithSeries() throws Exception {
    Content one = series("10", "死有对证粤语", "2026", "", "36442664", "粤语");
    Content two = series("11", "死有对证国语", "", "", "36442664", "国语");
    Content film = movie("movie_feifan", "12", "死有对证", "2026", "", "正片");
    assertEquals(3, ContentDeduplication.group(Arrays.asList(one, two, film)).size());
  }

  @Test public void sourceNormalizesSeriesLanguageAliasesAndWorkId() throws Exception {
    SourceCatalog.Cms source = new SourceCatalog.Cms("liangzi", "长剧 · 量子",
        "https://example.test/api", 14, new int[] {13, 14});
    JSONObject normalized = source.normalize(new JSONObject()
        .put("vod_id", "156281")
        .put("vod_name", "死有对证粤语")
        .put("vod_year", "2026")
        .put("vod_lang", "粤语")
        .put("vod_sub", "Death Has Proof")
        .put("vod_en", "siyouduizhengyueyu")
        .put("vod_douban_id", 36442664)
        .put("vod_play_url", "第01集$https://example.test/156281.m3u8"));
    assertEquals("粤语", normalized.getString("series_language"));
    assertEquals("36442664", normalized.getString("series_douban_id"));
    assertEquals("Death Has Proof", normalized.getJSONArray("series_aliases").getString(0));
    assertEquals("siyouduizhengyueyu", normalized.getJSONArray("series_aliases").getString(1));
  }

  @Test public void seriesDetailRefreshRetainsAllLanguageChoices() throws Exception {
    Content first = series("156281", "死有对证粤语", "2026", "", "36442664", "粤语");
    Content second = series("156280", "死有对证国语", "2026", "", "36442664", "粤语");
    Content grouped = ContentDeduplication.group(Arrays.asList(first, second)).get(0);
    SourceCatalog.Source source = new SourceCatalog.Source() {
      public String id() { return "liangzi"; }
      public String name() { return "长剧 · 量子"; }
      public SourceCatalog.Page fetch(String keyword, int page) { throw new UnsupportedOperationException(); }
      public JSONObject detail(String id) throws Exception {
        return new JSONObject().put("seriesDetail", first.raw);
      }
    };
    CatalogRepository repo = new CatalogRepository(RuntimeEnvironment.getApplication(),
        new SourceCatalog(Arrays.asList(source)));
    try {
      Content detail = repo.loadDetail(grouped);
      assertEquals(first.key, detail.key);
      assertEquals(2, ContentDeduplication.options(detail).size());
    } finally {
      repo.close();
    }
  }
}
