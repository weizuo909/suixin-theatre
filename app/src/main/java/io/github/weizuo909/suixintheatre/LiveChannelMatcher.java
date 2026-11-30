package io.github.weizuo909.suixintheatre;

import java.util.*;
import java.util.regex.*;

/** Matches spoken names against the loaded catalogue, without inventing a station. */
final class LiveChannelMatcher {
  private static final String[] REGIONS = {
    "北京", "天津", "河北", "山西", "内蒙古", "辽宁", "吉林", "黑龙江", "上海", "江苏", "浙江",
    "安徽", "福建", "江西", "山东", "河南", "湖北", "湖南", "广东", "广西", "海南", "重庆",
    "四川", "贵州", "云南", "西藏", "陕西", "甘肃", "青海", "宁夏", "新疆", "香港", "澳门", "台湾"
  };
  private static final Pattern CHINESE_NUMBER = Pattern.compile("[零〇一二两三四五六七八九十]+");
  private static final Pattern CCTV_NUMBER = Pattern.compile("^cctv(\\d{1,2})(\\+)?(?:台|套)?(?:综合|财经|综艺|中文国际|体育赛事|体育|电影|国防军事|电视剧|纪录|科教|戏曲|社会与法|新闻|少儿|音乐|奥林匹克|农业农村)?$");

  static final class Match {
    final LiveCatalog.Channel channel;
    final int score;
    Match(LiveCatalog.Channel channel, int score) { this.channel = channel; this.score = score; }
  }

  static String normalize(String value) {
    String text = java.text.Normalizer.normalize(value == null ? "" : value, java.text.Normalizer.Form.NFKC)
        .toLowerCase(Locale.ROOT).trim()
        .replaceFirst("^(?:请)?(?:帮我)?(?:切换到|换到|播放|打开|我想看|我要看|看一下)", "")
        .replaceAll("[\\s\\p{P}\\p{S}·—]+", " ").trim();
    // Preserve the '+' identity before punctuation removal (CCTV-5 and CCTV-5+ differ).
    String original = java.text.Normalizer.normalize(value == null ? "" : value, java.text.Normalizer.Form.NFKC);
    boolean plus = original.contains("+") || original.toLowerCase(Locale.ROOT).contains("plus");
    text = text.replace("中国中央电视台", "cctv").replace("中央电视台", "cctv")
        .replace("中央台", "cctv").replace("中央", "cctv").replace("央视", "cctv")
        .replace("频道", "").replace("电视台", "").replace("plus", "").replace(" ", "")
        .replaceAll("(?:超清|高清|标清|1080p|720p|hd|sd)$", "");
    Matcher numbers = CHINESE_NUMBER.matcher(text);
    StringBuffer converted = new StringBuffer();
    while (numbers.find()) numbers.appendReplacement(converted, Integer.toString(number(numbers.group())));
    numbers.appendTail(converted);
    text = converted.toString();
    if (text.equals("cctv新闻")) return "cctv13";
    if (text.equals("cctv体育赛事")) return "cctv5+";
    if (plus && text.startsWith("cctv")) text = text.replaceFirst("^(cctv\\d+)", "$1+");
    Matcher station = CCTV_NUMBER.matcher(text);
    if (station.matches()) return "cctv" + Integer.parseInt(station.group(1)) + (station.group(2) == null ? "" : "+");
    return text;
  }

  private static int number(String text) {
    String digits = "零一二三四五六七八九";
    text = text.replace('〇', '零').replace('两', '二');
    int tens = text.indexOf('十');
    if (tens >= 0) return (tens == 0 ? 1 : digits.indexOf(text.charAt(0))) * 10
        + (tens + 1 < text.length() ? digits.indexOf(text.charAt(tens + 1)) : 0);
    int value = 0;
    for (char c : text.toCharArray()) value = value * 10 + digits.indexOf(c);
    return value;
  }

  private static String region(String value) {
    for (String name : REGIONS) if (value.contains(name)) return name;
    return "";
  }

  static List<Match> rank(List<LiveCatalog.Channel> channels, List<String> spoken) {
    List<Match> results = new ArrayList<>();
    for (LiveCatalog.Channel channel : channels) {
      int best = 0;
      String name = normalize(LiveCatalog.displayName(channel.name));
      for (String phrase : spoken) {
        String query = normalize(phrase);
        best = Math.max(best, score(query, name));
        if (query.length() >= 2 && !query.startsWith("cctv")
            && LiveCatalog.displayName(channel.name).toLowerCase(Locale.ROOT).contains(query)) best = Math.max(best, 80);
      }
      if (best > 0) results.add(new Match(channel, best));
    }
    results.sort((left, right) -> Integer.compare(right.score, left.score));
    return results;
  }

  static LiveCatalog.Channel certain(List<Match> matches) {
    if (matches.isEmpty() || matches.get(0).score != 100) return null;
    String identity = LiveCatalog.stationKey(matches.get(0).channel.name);
    for (int i = 1; i < matches.size() && matches.get(i).score == 100; i++)
      if (!identity.equals(LiveCatalog.stationKey(matches.get(i).channel.name))) return null;
    return matches.get(0).channel;
  }

  private static int score(String query, String name) {
    if (query.isEmpty()) return 0;
    if (query.equals(name)) return 100;
    // A requested station number (including '+') must never become a different number.
    if (query.matches("cctv\\d+\\+?")) return 0;
    String requestedRegion = region(query), candidateRegion = region(name);
    if (!requestedRegion.isEmpty() && !requestedRegion.equals(candidateRegion)) return 0;
    if (query.length() >= 2 && (name.contains(query) || query.contains(name))) return 80;
    if (query.length() >= 4 && distance(query, name) <= 1) return 60;
    return !requestedRegion.isEmpty() && requestedRegion.equals(candidateRegion) ? 40 : 0;
  }

  private static int distance(String left, String right) {
    int[] previous = new int[right.length() + 1];
    for (int j = 0; j < previous.length; j++) previous[j] = j;
    for (int i = 1; i <= left.length(); i++) {
      int[] current = new int[right.length() + 1];
      current[0] = i;
      for (int j = 1; j <= right.length(); j++) current[j] = Math.min(Math.min(current[j - 1] + 1,
          previous[j] + 1), previous[j - 1] + (left.charAt(i - 1) == right.charAt(j - 1) ? 0 : 1));
      previous = current;
    }
    return previous[right.length()];
  }
}
