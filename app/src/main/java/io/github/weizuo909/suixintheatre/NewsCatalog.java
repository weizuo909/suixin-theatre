package io.github.weizuo909.suixintheatre;

import java.io.IOException;
import java.util.*;
import java.util.regex.*;
import org.json.*;

final class NewsCatalog {
  static final String[][] COLUMNS = {
    {"今日要闻", "新闻联播", "xwlb", "TOPC1451528971114112"},
    {"国内", "新闻30分", "xw30f", "TOPC1451559097947700"},
    {"国际", "中国新闻", "zgxw", "TOPC1451539894330405"},
    {"财经", "经济信息联播", "jjxxll", "TOPC1451533782742171"},
    {"社会", "共同关注", "gtgz", "TOPC1451558858788377"},
    {"深度报道", "新闻调查", "xwdc", "TOPC1451558819463311"}
  };

  // Verified from each official column page on 2026-09-24; never infer identity from unrelated
  // recommendations.
  String identity(int index) {
    return COLUMNS[index][3];
  }

  static final TimeZone ZONE = TimeZone.getTimeZone("Asia/Shanghai");

  static String date(long timestamp) {
    java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
    f.setTimeZone(ZONE);
    return f.format(new Date(timestamp));
  }

  static boolean validDate(String value) {
    if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) return false;
    java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
    f.setTimeZone(ZONE);
    f.setLenient(false);
    try {
      return f.format(f.parse(value)).equals(value);
    } catch (Exception e) {
      return false;
    }
  }

  static long firstDay(long now) {
    Calendar c = Calendar.getInstance(ZONE);
    c.setTimeInMillis(now);
    c.set(Calendar.HOUR_OF_DAY, 0);
    c.set(Calendar.MINUTE, 0);
    c.set(Calendar.SECOND, 0);
    c.set(Calendar.MILLISECOND, 0);
    c.add(Calendar.DATE, -6);
    return c.getTimeInMillis();
  }

  SourceCatalog.Page fetch(int column, int page) throws Exception {
    return fetch(column, page, "");
  }

  SourceCatalog.Page fetch(int column, int page, String selectedDate) throws Exception {
    String id = identity(column);
    JSONObject data =
        new JSONObject(
                SourceCatalog.request(
                    "https://api.cntv.cn/NewVideo/getVideoListByColumn?id="
                        + id
                        + "&p="
                        + page
                        + "&n=20&sort=desc&mode=0&serviceId=tvcctv",
                    null,
                    "https://tv.cctv.com"))
            .getJSONObject("data");
    return parse(column, data, System.currentTimeMillis(), selectedDate);
  }

  SourceCatalog.Page parse(int column, JSONObject data, long now, String selectedDate)
      throws Exception {
    if (!selectedDate.isEmpty() && !validDate(selectedDate)) throw new IOException("无效节目日期");
    List<JSONObject> list = new ArrayList<>();
    JSONArray rows = data.optJSONArray("list");
    if (rows == null) throw new IOException("新闻栏目数据格式已变化");
    long cutoff = firstDay(now);
    boolean hasInRange = false, hasUnknown = false;
    for (JSONObject row : SourceCatalog.objects(rows)) {
      long timestamp = row.optLong("time");
      if (timestamp > 0 && timestamp < 100000000000L) timestamp *= 1000;
      if (timestamp == 0) timestamp = SourceCatalog.Cms.timestamp(row.optString("time"));
      if (timestamp <= 0) {
        hasUnknown = true;
        continue;
      }
      if (timestamp < cutoff || timestamp > now + 60000) continue;
      hasInRange = true;
      String programDate = date(timestamp);
      if (!selectedDate.isEmpty() && !selectedDate.equals(programDate)) continue;
      String guid = row.optString("guid");
      if (!guid.matches("[A-Za-z0-9]{16,64}")) continue;
      JSONObject item =
          new JSONObject()
              .put("source_id", "cctv")
              .put("source_name", "央视 · " + COLUMNS[column][1])
              .put("source_item_id", guid)
              .put("series_id", "cctv:" + guid)
              .put("series_name", row.optString("title"))
              .put("series_cover", row.optString("image", row.optString("img")))
              .put("series_intro", row.optString("brief"))
              .put("updated_at", timestamp)
              .put("program_date", programDate)
              .put("series_genres", new JSONArray().put(COLUMNS[column][0]))
              .put("episode_summary", COLUMNS[column][1] + " · " + programDate)
              .put("vid_list", new JSONArray().put(guid))
              .put("episode_names", new JSONArray().put("完整节目"));
      list.add(item);
    }
    // A pinned old row cannot exhaust a page which still contains recent programmes.
    return new SourceCatalog.Page(list, rows.length() == 20 && (hasInRange || hasUnknown), 0);
  }

  String resolve(String guid) throws Exception {
    if (!guid.matches("[A-Za-z0-9]{16,64}")) throw new IOException("无效节目身份");
    JSONObject j =
        new JSONObject(
            SourceCatalog.request(
                "https://vdn.apps.cntv.cn/api/getHttpVideoInfo.do?pid=" + guid,
                null,
                "https://tv.cctv.com"));
    if (j.optInt("is_protected") == 1
        || j.optInt("is_invalid_copyright") == 1
        || j.optInt("is_preview") == 1) throw new IOException("节目尚未公开或当前不可播放");
    String url = j.optString("hls_url");
    if (!SourceCatalog.media(url)) throw new IOException("节目已下架或暂无公开媒体");
    return url;
  }
}
