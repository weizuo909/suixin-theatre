package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;

import java.util.*;
import java.util.regex.Pattern;
import org.json.*;

/** Groups film and television cards while retaining each playable source record. */
final class ContentDeduplication {
  private static final String MOVIE_OPTIONS = "movie_options";
  private static final String SERIES_OPTIONS = "series_options";
  private static final Pattern LANGUAGE_SUFFIX = Pattern.compile(
      "(?i)(?:汉语普通话|普通话|国语|粤语|台语|英语|日语|韩语|泰语|德语|法语|西班牙语|葡萄牙语|俄语|国粤双语|中英双语|双语|原声|配音|国配|粤配|中配|mandarin|cantonese|guoyu|yueyu|putonghua)(?:版)?$");

  private static boolean versioned(Kind kind) {
    return kind == Kind.MOVIE || kind == Kind.SERIES;
  }

  private static String optionsKey(Kind kind) {
    return kind == Kind.SERIES ? SERIES_OPTIONS : MOVIE_OPTIONS;
  }

  private static final class Bucket {
    final List<Content> versions = new ArrayList<>();
    final Set<String> identities = new HashSet<>();
    final Set<String> aliases = new HashSet<>();
    boolean absorbed;

    void add(Content content, Set<String> names) {
      if (identities.add(content.key.stable())) versions.add(content);
      aliases.addAll(names);
    }

    void absorb(Bucket other) {
      for (Content version : other.versions)
        if (identities.add(version.key.stable())) versions.add(version);
      aliases.addAll(other.aliases);
      other.absorbed = true;
    }
  }

  static List<Content> group(List<Content> rows) {
    List<Bucket> order = new ArrayList<>();
    Map<String, Bucket> byAlias = new HashMap<>();
    for (Content row : rows) {
      for (Content version : flattened(row)) add(order, byAlias, version);
    }
    List<Content> result = new ArrayList<>();
    for (Bucket bucket : order) {
      if (bucket.absorbed || bucket.versions.isEmpty()) continue;
      Kind kind = bucket.versions.get(0).key.kind;
      if (!versioned(kind)) {
        result.add(bucket.versions.get(0));
        continue;
      }
      try {
        JSONObject card = new JSONObject(bucket.versions.get(0).raw.toString());
        JSONArray versions = new JSONArray();
        long newest = 0;
        for (Content version : bucket.versions) {
          JSONObject original = new JSONObject(version.raw.toString());
          original.remove(optionsKey(kind));
          versions.put(original);
          newest = Math.max(newest, version.updated);
        }
        card.put(optionsKey(kind), versions);
        if (kind == Kind.SERIES && bucket.versions.size() > 1) {
          String title = LANGUAGE_SUFFIX.matcher(bucket.versions.get(0).title).replaceFirst("")
              .replaceAll("[\\s·:：()（）\\[\\]【】_-]+$", "");
          if (title.length() >= 2) card.put("series_name", title);
        }
        card.put("updated_at", newest);
        result.add(new Content(card));
      } catch (JSONException e) {
        throw new IllegalStateException(e);
      }
    }
    return result;
  }

  private static List<Content> flattened(Content row) {
    if (!versioned(row.key.kind) || row.raw.optJSONArray(optionsKey(row.key.kind)) == null)
      return Collections.singletonList(row);
    List<Content> result = new ArrayList<>();
    Content selected = withoutOptions(row);
    for (Content option : options(row)) {
      if (option.key.equals(row.key)) {
        try {
          JSONObject current = new JSONObject(selected.raw.toString());
          current.put("series_name", option.title);
          result.add(new Content(current));
        } catch (JSONException e) {
          throw new IllegalStateException(e);
        }
      } else result.add(option);
    }
    return result;
  }

  private static Content withoutOptions(Content row) {
    try {
      JSONObject raw = new JSONObject(row.raw.toString());
      raw.remove(optionsKey(row.key.kind));
      return new Content(raw);
    } catch (JSONException e) {
      throw new IllegalStateException(e);
    }
  }

  private static void add(List<Bucket> order, Map<String, Bucket> byAlias, Content row) {
    Set<String> names = aliases(row);
    LinkedHashSet<Bucket> matches = new LinkedHashSet<>();
    for (String name : names) {
      Bucket found = byAlias.get(name);
      if (found != null) matches.add(found);
    }
    Bucket bucket;
    if (matches.isEmpty()) {
      bucket = new Bucket();
      order.add(bucket);
    } else {
      bucket = Collections.min(matches, Comparator.comparingInt(order::indexOf));
      for (Bucket other : matches)
        if (other != bucket) bucket.absorb(other);
    }
    bucket.add(row, names);
    for (String alias : bucket.aliases) byAlias.put(alias, bucket);
  }

  static List<Content> options(Content movie) {
    if (!versioned(movie.key.kind)) return Collections.singletonList(movie);
    JSONArray versions = movie.raw.optJSONArray(optionsKey(movie.key.kind));
    if (versions == null) return Collections.singletonList(movie);
    List<Content> result = new ArrayList<>();
    for (int i = 0; i < versions.length(); i++) {
      JSONObject raw = versions.optJSONObject(i);
      if (raw != null)
        try {
          result.add(new Content(raw));
        } catch (JSONException e) {
          throw new IllegalStateException(e);
        }
    }
    return result.isEmpty() ? Collections.singletonList(movie) : result;
  }

  static Content select(Content group, Content option) {
    if (group.key.kind != option.key.kind) throw new IllegalArgumentException("Different content kinds");
    try {
      JSONObject raw = new JSONObject(option.raw.toString());
      JSONArray versions = group.raw.optJSONArray(optionsKey(group.key.kind));
      if (versions != null) raw.put(optionsKey(group.key.kind), versions);
      return new Content(raw);
    } catch (JSONException e) {
      throw new IllegalStateException(e);
    }
  }

  static JSONObject retainOptions(Content selected, JSONObject detail) {
    if (!versioned(selected.key.kind)) return detail;
    JSONArray versions = selected.raw.optJSONArray(optionsKey(selected.key.kind));
    if (versions != null)
      try {
        detail.put(optionsKey(selected.key.kind), new JSONArray(versions.toString()));
      } catch (JSONException e) {
        throw new IllegalStateException(e);
      }
    return detail;
  }

  static String label(Content option) {
    String label = SourceCatalog.sourceName(option.raw) + " · " + option.title;
    if (option.key.kind == Kind.SERIES
        && !LANGUAGE_SUFFIX.matcher(withoutYear(normalize(option.title), option.year)).find()) {
      String language = option.raw.optString("series_language").trim();
      if (!language.isEmpty()) label += " · " + language;
    }
    String version = option.episodes.isEmpty() ? "" : option.episodes.get(0).name;
    return version.isEmpty() ? label : label + " · " + version;
  }

  private static Set<String> aliases(Content content) {
    Set<String> keys = new LinkedHashSet<>();
    if (!versioned(content.key.kind) || !content.year.matches("[12][0-9]{3}")) {
      keys.add(content.key.stable());
      return keys;
    }
    String prefix = content.key.kind.name() + ":" + content.year + ":";
    addAlias(keys, content.title, content.year, content.key.kind);
    String douban = content.raw.optString(content.key.kind == Kind.SERIES
        ? "series_douban_id" : "movie_douban_id");
    if (douban.matches("[1-9][0-9]{4,11}")) keys.add(prefix + "douban:" + douban);
    JSONArray other = content.raw.optJSONArray(content.key.kind == Kind.SERIES
        ? "series_aliases" : "movie_aliases");
    if (other != null)
      for (int i = 0; i < other.length(); i++)
        for (String part : other.optString(i).split("[/／|、;,；，]+"))
          addAlias(keys, part, content.year, content.key.kind);
    if (keys.isEmpty()) keys.add(content.key.stable());
    return keys;
  }

  private static String normalize(String title) {
    return title.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
  }

  private static String withoutYear(String title, String year) {
    return title.endsWith(year) && title.length() > year.length() + 1
        ? title.substring(0, title.length() - year.length()) : title;
  }

  private static void addAlias(Set<String> keys, String title, String year, Kind kind) {
    String normalized = withoutYear(normalize(title), year);
    if (kind == Kind.SERIES) normalized = withoutYear(
        LANGUAGE_SUFFIX.matcher(normalized).replaceFirst(""), year);
    if (normalized.length() >= 2
        && !normalized.matches("(?i)(?:hd|tc|dvd|bd|sd|uhd|4k|1080p|720p|中字|正片|全集|完整版|电影版|抢先版|未删减版|国语|粤语|英语|双语|高清|超清|蓝光|未知|暂无|电影|na|none|theseries|tvseries|season[0-9]+|第[一二三四五六七八九十0-9]+季)"))
      keys.add(kind.name() + ":" + year + ":" + normalized);
  }
}
