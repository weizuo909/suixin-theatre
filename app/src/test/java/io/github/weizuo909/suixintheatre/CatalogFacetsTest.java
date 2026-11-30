package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;
import static org.junit.Assert.*;

import java.util.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class CatalogFacetsTest {
  Content content(Kind kind, String region, String year, String genres) throws Exception {
    String source = "demo";
    return new Content(
        new JSONObject()
            .put("source_id", source)
            .put("content_kind", kind.name())
            .put("source_item_id", UUID.randomUUID().toString())
            .put("is_movie", kind == Kind.MOVIE)
            .put("series_name", "真实字段样本")
            .put("series_area", region)
            .put("series_year", year)
            .put("series_genres", new JSONArray().put(genres)));
  }

  @Test
  public void actualFacetsSupplementCommonChoicesWithoutMixingContentTypes() throws Exception {
    List<Content> records =
        Arrays.asList(
            content(Kind.SERIES, "挪威 / 英国", "1998", "传记/犯罪"),
            content(Kind.MOVIE, "芬兰", "1982", "纪录/冒险"));
    List<String> genres = Arrays.asList(CatalogFacets.genres(Kind.SERIES, records, ""));
    assertTrue(genres.contains("传记"));
    assertTrue(genres.contains("犯罪"));
    assertFalse(genres.contains("冒险"));
    List<String> areas = Arrays.asList(CatalogFacets.areas(Kind.SERIES, records, ""));
    assertTrue(areas.contains("挪威"));
    assertFalse(areas.contains("芬兰"));
    List<String> years = Arrays.asList(CatalogFacets.years(Kind.SERIES, records, ""));
    assertTrue(years.contains("1998"));
    assertFalse(years.contains("1982"));
  }

  @Test
  public void regionAliasesDeduplicateWhileUnitedStatesAndUnitedKingdomStaySeparate()
      throws Exception {
    List<Content> records =
        Arrays.asList(content(Kind.SERIES, "香港 / 中国香港 / 台湾 / 美国 / UK", "2024", "犯罪"));
    List<String> areas = Arrays.asList(CatalogFacets.areas(Kind.SERIES, records, ""));
    assertEquals(1, Collections.frequency(areas, "中国香港"));
    assertEquals(1, Collections.frequency(areas, "中国台湾"));
    assertTrue(areas.contains("美国"));
    assertTrue(areas.contains("英国"));
    assertFalse(areas.contains("欧美"));
    assertEquals("其他地区", areas.get(areas.size() - 1));
  }

  @Test
  public void currentChoiceSurvivesEmptyResultsAndNoUnknownMetadataIsInvented() {
    assertTrue(
        Arrays.asList(CatalogFacets.genres(Kind.SHORT, Collections.emptyList(), "年代"))
            .contains("年代"));
    assertTrue(
        Arrays.asList(CatalogFacets.areas(Kind.SERIES, Collections.emptyList(), "墨西哥"))
            .contains("墨西哥"));
    assertTrue(
        Arrays.asList(CatalogFacets.years(Kind.MOVIE, Collections.emptyList(), "1977"))
            .contains("1977"));
    assertFalse(Arrays.asList(CatalogFacets.areas(Kind.SERIES, null, "")).contains("挪威"));
  }

  @Test
  public void newlyObservedLabelsAppearOnNextReadAndBlankValuesDoNotBecomeOptions()
      throws Exception {
    List<Content> records = new ArrayList<>();
    assertFalse(Arrays.asList(CatalogFacets.genres(Kind.SHORT, records, "")).contains("非遗"));
    records.add(content(Kind.SHORT, "未知", "待定", "非遗/励志"));
    assertTrue(Arrays.asList(CatalogFacets.genres(Kind.SHORT, records, "")).contains("非遗"));
    assertFalse(Arrays.asList(CatalogFacets.areas(Kind.SHORT, records, "")).contains("未知"));
    assertFalse(Arrays.asList(CatalogFacets.years(Kind.SHORT, records, "")).contains("待定"));
  }
}
