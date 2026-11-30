package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;

import java.util.*;

/** Filter choices, not a claim that all source categories or catalogue records were downloaded. */
final class CatalogFacets {
  private CatalogFacets() {}

  static String[] genres(Kind kind, Collection<Content> available, String selected) {
    LinkedHashSet<String> values = new LinkedHashSet<>();
    values.add("全部");
    Collections.addAll(
        values,
        kind == Kind.SHORT
            ? new String[] {"都市", "甜宠", "爱情", "悬疑", "家庭", "古装"}
            : kind == Kind.MOVIE
                ? new String[] {
                  "动作", "喜剧", "爱情", "科幻", "悬疑", "惊悚", "犯罪", "剧情", "纪录", "动画", "恐怖", "战争"
                }
                : new String[] {"古装", "爱情", "悬疑", "动作", "惊悚", "犯罪", "都市", "家庭", "历史"});
    for (Content content : safe(available)) {
      if (content.key.kind != kind) continue;
      for (String genre : content.genres) add(values, genre);
      if (kind == Kind.MOVIE) {
        String genre = content.raw.optString("movie_genre").trim();
        if (genre.endsWith("片") && genre.length() > 1)
          genre = genre.substring(0, genre.length() - 1);
        add(values, genre);
      }
    }
    add(values, selected);
    return values.toArray(new String[0]);
  }

  static String[] areas(Kind kind, Collection<Content> available, String selected) {
    LinkedHashSet<String> values = new LinkedHashSet<>();
    Collections.addAll(
        values, "全部", "中国大陆", "中国香港", "中国台湾", "美国", "英国", "韩国", "日本", "法国", "德国", "泰国", "印度");
    for (Content content : safe(available)) {
      if (content.key.kind != kind) continue;
      for (String region : normalizeRegion(content.area).split(" / ")) add(values, region);
    }
    add(values, selected);
    values.remove("其他地区");
    values.add("其他地区");
    return values.toArray(new String[0]);
  }

  static String[] years(Kind kind, Collection<Content> available, String selected) {
    Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
    SortedSet<String> years = new TreeSet<>(Comparator.reverseOrder());
    int current = calendar.get(Calendar.YEAR);
    years.add(Integer.toString(current));
    years.add(Integer.toString(current - 1));
    for (Content content : safe(available))
      if (content.key.kind == kind && content.year.matches("[12][0-9]{3}")) years.add(content.year);
    if (selected != null && selected.matches("[12][0-9]{3}")) years.add(selected);
    List<String> values = new ArrayList<>();
    values.add("全部");
    values.addAll(years);
    values.add("更早");
    return values.toArray(new String[0]);
  }

  private static Collection<Content> safe(Collection<Content> content) {
    return content == null ? Collections.emptyList() : content;
  }

  private static void add(Set<String> values, String value) {
    if (value == null) return;
    String clean = value.trim();
    if (!clean.isEmpty() && !clean.equals("未知") && !clean.equals("暂无") && !clean.equals("null"))
      values.add(clean);
  }
}
