package io.github.weizuo909.suixintheatre;

import java.util.*;
import org.json.*;

/** App-owned identities never depend on titles, volatile URLs or list positions. */
final class CatalogModels {
  enum Kind {
    SHORT,
    SERIES,
    MOVIE,
    NEWS
  }

  static final class ContentKey {
    final Kind kind;
    final String source, id;

    ContentKey(Kind kind, String source, String id) {
      if (source.isEmpty() || id.isEmpty())
        throw new IllegalArgumentException("Missing content identity");
      this.kind = kind;
      this.source = source;
      this.id = id;
    }

    String stable() {
      return kind.name() + ":" + source + ":" + id;
    }

    @Override
    public boolean equals(Object o) {
      return o instanceof ContentKey && stable().equals(((ContentKey) o).stable());
    }

    @Override
    public int hashCode() {
      return stable().hashCode();
    }
  }

  static final class Route {
    final String id, label, url, referer, versionId;

    Route(String id, String label, String url, String referer) {
      this(id, label, url, referer, "");
    }

    Route(String id, String label, String url, String referer, String versionId) {
      this.id = id;
      this.label = label;
      this.url = url;
      this.referer = referer;
      this.versionId = versionId == null ? "" : versionId;
    }

    boolean compatibleWith(Route other) {
      return other != null
          && ((!url.isEmpty() && url.equals(other.url))
              || (!versionId.isEmpty() && versionId.equals(other.versionId)));
    }
  }

  static final class Episode {
    final String id, name, sourceId;
    final int index;
    final List<Route> routes;

    Episode(String id, String name, String sourceId, int index, List<Route> routes) {
      this.id = id;
      this.name = name;
      this.sourceId = sourceId;
      this.index = index;
      this.routes = Collections.unmodifiableList(routes);
    }
  }

  static final class Content {
    final ContentKey key;
    final String title, cover, backdrop, intro, year, area, summary, date;
    final long updated;
    final List<String> genres;
    final List<Episode> episodes;
    final JSONObject raw;

    Content(JSONObject j) throws JSONException {
      raw = new JSONObject(j.toString());
      String provider = j.optString("source_id", "hongguo");
      Kind kind =
          provider.equals("cctv")
              ? Kind.NEWS
              : j.optBoolean("is_movie")
                  ? Kind.MOVIE
                  : provider.equals("liangzi") ? Kind.SERIES : Kind.SHORT;
      if ("demo".equals(provider)) kind = Kind.valueOf(j.getString("content_kind"));
      key = new ContentKey(kind, provider, j.optString("source_item_id", j.optString("series_id")));
      title = j.optString("series_name");
      cover = j.optString("series_cover");
      backdrop = j.optString("series_backdrop", cover);
      intro = j.optString("series_intro");
      year = j.optString("series_year");
      area = j.optString("series_area");
      updated = j.optLong("updated_at");
      summary = j.optString("episode_summary");
      date =
          j.optString(
              "program_date", kind == Kind.NEWS && updated > 0 ? NewsCatalog.date(updated) : "");
      List<String> gs = new ArrayList<>();
      JSONArray tags = j.optJSONArray("series_genres");
      if (tags == null) tags = j.optJSONArray("tags");
      if (tags != null)
        for (int i = 0; i < tags.length(); i++)
          for (String genre : tags.optString(i).split("[,，/、|;；\\s]+"))
            if (!genre.isEmpty() && !gs.contains(genre)) gs.add(genre);
      genres = Collections.unmodifiableList(gs);
      List<Episode> all = new ArrayList<>();
      JSONArray ids = j.optJSONArray("vid_list"), names = j.optJSONArray("episode_names");
      Map<String, Integer> duplicates = new HashMap<>();
      if (ids != null)
        for (int i = 0; i < ids.length(); i++) {
          String sourceId = ids.optString(i),
              name =
                  names == null ? "第 " + (i + 1) + " 集" : names.optString(i, "第 " + (i + 1) + " 集");
          String stablePart =
              provider.equals("hongguo") || provider.equals("hema") || provider.equals("cctv")
                  ? sourceId
                  : name.trim();
          int duplicate = duplicates.getOrDefault(stablePart, 0);
          duplicates.put(stablePart, duplicate + 1);
          String episodeId =
              key.stable() + "/" + stablePart + (duplicate == 0 ? "" : "/duplicate:" + duplicate);
          List<Route> routes = new ArrayList<>();
          JSONArray lines = j.optJSONArray("play_routes");
          if (lines != null)
            for (int k = 0; k < lines.length(); k++) {
              JSONObject line = lines.optJSONObject(k);
              if (line == null) continue;
              JSONArray en = line.optJSONArray("names"), urls = line.optJSONArray("urls");
              if (en == null || urls == null) continue;
              int at = -1;
              for (int e = 0; e < en.length(); e++)
                if (name.equals(en.optString(e))) {
                  if (at != -1) {
                    at = -2;
                    break;
                  }
                  at = e;
                }
              if (at >= 0)
                routes.add(
                    new Route(
                        line.optString("id"),
                        line.optString("name", "线路 " + (k + 1)),
                        urls.optString(at),
                        j.optString("play_referer")));
            }
          if (routes.isEmpty())
            routes.add(new Route("primary", "默认线路", sourceId, j.optString("play_referer")));
          all.add(new Episode(episodeId, name, sourceId, i, routes));
        }
      episodes = Collections.unmodifiableList(all);
    }

    String legacyId() {
      return raw.optString("series_id");
    }

    int episodeIndex(String stableId, int fallback) {
      for (Episode e : episodes) if (e.id.equals(stableId)) return e.index;
      return Math.max(0, Math.min(fallback, episodes.size() - 1));
    }
  }

  static final class Filter {
    final Kind kind;
    final String genre, area, year, query, date, shortSource;
    final String titleKey;

    Filter(Kind kind, String genre, String area, String year, String query) {
      this(kind, genre, area, year, query, "");
    }

    Filter(Kind kind, String genre, String area, String year, String query, String date) {
      this(kind, genre, area, year, query, date, "");
    }

    Filter(Kind kind, String genre, String area, String year, String query, String date, String shortSource) {
      this.shortSource = clean(shortSource);
      this.kind = kind;
      this.genre = clean(genre);
      this.area = clean(area);
      this.year = clean(year);
      String typed = query == null ? "" : query.trim();
      String lookup = java.text.Normalizer.normalize(typed, java.text.Normalizer.Form.NFKC)
          .replaceFirst("^《(.+)》$", "$1").replaceAll("(?<=[\\u3400-\\u9fff])\\s+(?=[\\u3400-\\u9fff])", "").trim();
      this.query = lookup.isEmpty() ? typed : lookup;
      this.titleKey = normalize(this.query);
      this.date = date == null ? "" : date.trim();
      if (!this.date.isEmpty() && !NewsCatalog.validDate(this.date))
        throw new IllegalArgumentException("无效节目日期");
    }

    static String clean(String s) {
      return s == null || s.equals("全部") ? "" : s;
    }

    String cacheKey() {
      JSONArray key = new JSONArray()
          .put(kind.name())
          .put(genre)
          .put(area)
          .put(year)
          .put(query)
          .put(date);
      if (!shortSource.isEmpty()) key.put(shortSource);
      return key.toString();
    }

    boolean acceptsShortSource(String source) {
      switch (source) {
        case "hema": return shortSource.isEmpty() || shortSource.equals("星河");
        case "short_baofeng": return shortSource.isEmpty() || shortSource.equals("暴风");
        case "hongguo": return shortSource.equals("拾光");
        default: return false;
      }
    }

    boolean accepts(Content c) {
      if (kind == Kind.SHORT && !acceptsShortSource(c.key.source)) return false;
      if (c.key.kind != kind || (!date.isEmpty() && !date.equals(c.date))) return false;
      if (!genre.isEmpty()
          && !c.genres.contains(genre)
          && !c.raw.optString("movie_genre").contains(genre)) return false;
      if (!area.isEmpty() && !regionMatches(area, c.area)) return false;
      if (!year.isEmpty()) {
        if (year.equals("更早")) {
          try {
            if (Integer.parseInt(c.year) >= 2025) return false;
          } catch (Exception e) {
            return false;
          }
        } else if (!year.equals(c.year)) return false;
      }
      if (query.isEmpty()) return true;
      if (titleKey.isEmpty()) return false;
      if (titleKey.equals(normalize(c.title))) return true;
      JSONArray aliases = c.raw.optJSONArray(c.key.kind == Kind.MOVIE ? "movie_aliases" : "series_aliases");
      if (aliases != null)
        for (int i = 0; i < aliases.length(); i++)
          for (String alias : aliases.optString(i).split("[/／|、;,；，]+"))
            if (titleKey.equals(normalize(alias))) return true;
      return false;
    }
  }

  static boolean regionMatches(String expected, String actual) {
    String e = normalizeRegion(expected), a = normalizeRegion(actual);
    if (e.equals("其他地区")) return !a.isEmpty() && !a.contains("中国大陆");
    if (e.equals("欧美")) return a.matches(".*(美国|英国|法国|德国|加拿大|意大利|西班牙|澳大利亚).*");
    if (e.equals("日韩")) return a.contains("日本") || a.contains("韩国");
    return a.contains(e);
  }

  static String normalizeRegion(String text) {
    List<String> regions = new ArrayList<>();
    String normalized =
        text.trim()
            .replaceAll("(?i)hong\\s+kong", "香港")
            .replaceAll("(?i)united\\s+states", "美国")
            .replaceAll("(?i)united\\s+kingdom", "英国");
    for (String part : normalized.split("[/、,，;；\\s]+")) {
      switch (part.toLowerCase(Locale.ROOT)) {
        case "内地":
        case "国产":
        case "大陆":
        case "中国大陆":
          part = "中国大陆";
          break;
        case "香港":
        case "中国香港":
        case "hong kong":
        case "hk":
          part = "中国香港";
          break;
        case "台湾":
        case "中国台湾":
        case "台灣":
        case "中国台灣":
        case "tw":
          part = "中国台湾";
          break;
        case "usa":
        case "us":
        case "united states":
          part = "美国";
          break;
        case "uk":
        case "united kingdom":
          part = "英国";
          break;
        default:
          break;
      }
      if (!part.isEmpty() && !regions.contains(part)) regions.add(part);
    }
    return String.join(" / ", regions);
  }

  static String normalize(String text) {
    return java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC)
        .toLowerCase(Locale.ROOT).replaceAll("[\\p{P}\\p{Z}\\s]+", "");
  }

  static final class Cursor {
    final Map<String, Integer> pages = new LinkedHashMap<>();
    final Set<String> exhausted = new HashSet<>(), seen = new HashSet<>();
    boolean started;

    Cursor copy() {
      Cursor c = new Cursor();
      c.pages.putAll(pages);
      c.exhausted.addAll(exhausted);
      c.seen.addAll(seen);
      c.started = started;
      return c;
    }
  }

  static final class Page {
    final List<Content> items;
    final Map<String, String> errors;
    final Cursor cursor;
    final boolean more, offline;
    final long at;

    Page(
        List<Content> items,
        Map<String, String> errors,
        Cursor cursor,
        boolean more,
        boolean offline,
        long at) {
      this.items = Collections.unmodifiableList(items);
      this.errors = Collections.unmodifiableMap(errors);
      this.cursor = cursor;
      this.more = more;
      this.offline = offline;
      this.at = at;
    }
  }
}
