package io.github.weizuo909.suixintheatre;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A reviewed local snapshot of streams; each channel keeps its tested fallbacks. */
final class LiveCatalog {
    static final String[] GROUPS = {"风景", "简报"};
    static final Pattern GROUP = Pattern.compile("group-title=\"([^\"]+)\"");
    static final Pattern CCTV_KEY = Pattern.compile("CCTV0?(\\d{1,2})(?:综合|财经|综艺|中文国际|体育|电影|国防军事|电视剧|纪录|科教|戏曲|社会与法|新闻|少儿|音乐|奥林匹克|农业农村)?");

    static final class Channel {
        final String name, group;
        final List<String> urls = new ArrayList<>();
        Channel(String name, String group) { this.name = name; this.group = group; }
    }

    static List<Channel> read(InputStream input) throws IOException {
        LinkedHashMap<String, Channel> stations = new LinkedHashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, "UTF-8"))) {
            String line, pendingName = null, pendingGroup = null;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.startsWith("#EXTINF:")) {
                    int comma = line.lastIndexOf(',');
                    Matcher group = GROUP.matcher(line);
                    pendingName = comma < 0 ? null : line.substring(comma + 1).trim();
                    pendingGroup = group.find() ? group.group(1) : null;
                } else if (!line.isEmpty() && !line.startsWith("#")) {
                    if (pendingName != null && allowedGroup(pendingGroup) && safeUrl(line)) {
                        String key = pendingGroup + "/" + stationKey(pendingName);
                        Channel channel = stations.get(key);
                        if (channel == null) {
                            channel = new Channel(pendingName, pendingGroup);
                            stations.put(key, channel);
                        }
                        if (!channel.urls.contains(line)) channel.urls.add(line);
                    }
                    pendingName = null;
                    pendingGroup = null;
                }
            }
        }
        List<Channel> result = new ArrayList<>(stations.values());
        result.sort((first, second) -> {
            int groupOrder = Integer.compare(groupIndex(first.group), groupIndex(second.group));
            if (groupOrder != 0) return groupOrder;
            int left = cctvNumber(first.name), right = cctvNumber(second.name);
            if (left > 0 && right > 0) return Integer.compare(left, right);
            if (left > 0) return -1;
            if (right > 0) return 1;
            return 0;
        });
        return result;
    }

    static boolean allowedGroup(String group) {
        if (group == null) return false;
        for (String known : GROUPS) if (known.equals(group)) return true;
        return false;
    }

    static String stationKey(String name) {
        String compact = name.toUpperCase(Locale.ROOT).replaceAll("[\\s_\\-—·（）()]", "")
            .replaceAll("(?:超清|高清|标清|1080P|720P|HD|SD)$", "");
        Matcher cctv = CCTV_KEY.matcher(compact);
        if (cctv.matches()) return "CCTV" + Integer.parseInt(cctv.group(1));
        return compact.equals("CGTN记录") ? "CGTN纪录" : compact;
    }

    static int nextRouteIndex(int next, int routeCount) {
        if (routeCount <= 0) throw new IllegalArgumentException("routeCount");
        return next >= routeCount ? 0 : Math.max(0, next);
    }

    static int groupIndex(String group) {
        for (int index = 0; index < GROUPS.length; index++) if (GROUPS[index].equals(group)) return index;
        return GROUPS.length;
    }

    static int cctvNumber(String name) {
        Matcher matcher = Pattern.compile("^CCTV[- ]?0?(\\d{1,2})(?:\\D.*)?$", Pattern.CASE_INSENSITIVE).matcher(name);
        return matcher.matches() ? Integer.parseInt(matcher.group(1)) : -1;
    }

    static String displayName(String name) {
        Matcher matcher = Pattern.compile("^CCTV[- ]?0?(\\d{1,2})$", Pattern.CASE_INSENSITIVE).matcher(name);
        if (!matcher.matches()) return name;
        int number = Integer.parseInt(matcher.group(1));
        String[] descriptions = {"", "综合", "财经", "综艺", "中文国际", "体育", "电影", "国防军事", "电视剧", "纪录", "科教", "戏曲", "社会与法", "新闻", "少儿", "音乐", "奥林匹克", "农业农村"};
        return "CCTV-" + number + (number < descriptions.length ? " " + descriptions[number] : "");
    }

    static boolean safeUrl(String value) {
        if (value.startsWith("asset:")) return SourceCatalog.media(value);
        if (value.contains(";") || value.contains("\"") || value.contains(" ") || value.contains("#") || value.indexOf("://", 8) >= 0) return false;
        try {
            URL url = new URL(value);
            return "https".equals(url.getProtocol())
                && url.getHost() != null && !url.getHost().isEmpty() && !value.contains("@");
        } catch (Exception e) { return false; }
    }
}
