package io.github.weizuo909.suixintheatre;

import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Native client for the same public JSON payload rendered by hongguoduanju.com. */
public class WebCatalog {
    private android.content.SharedPreferences cache;
    void initialize(android.content.Context context){cache=context.getSharedPreferences("catalog_pages",0);}
    private String categoryKey(String type,String tag,int page){return type+"/"+tag+"/"+page;}
    JSONObject cachedCategory(String type,String tag,int page){
        if(cache==null)return null;String key=categoryKey(type,tag,page);
        if(System.currentTimeMillis()-cache.getLong(key+".at",0)>3600000)return null;
        try{return new JSONObject(cache.getString(key,""));}catch(Exception e){return null;}
    }
    public static final String ORIGIN = "https://hongguoduanju.com";
    public static final String UA = "Mozilla/5.0 (Linux; Android 9; TV) AppleWebKit/537.36 Chrome/120.0.0.0 Safari/537.36";
    public static byte[] download(String address, int maxBytes) throws Exception {
        return NetworkClients.bytes(address,null,ORIGIN+"/",Collections.emptyMap(),maxBytes);
    }
    public static JSONObject parsePage(String html, String requiredKey) throws Exception {
        String marker="_ROUTER_DATA = "; int start=html.indexOf(marker);
        if(start<0)throw new IOException("官网数据格式已变化，请稍后重试或更新应用");
        Object value=new JSONTokener(html.substring(start+marker.length())).nextValue();
        JSONObject loaders=((JSONObject)value).getJSONObject("loaderData");
        Iterator<String> keys=loaders.keys();
        while(keys.hasNext()) { JSONObject data=loaders.optJSONObject(keys.next());
            if(data!=null && data.has(requiredKey)) {
                if(!data.optBoolean("isSuccess",false))throw new IOException("官网暂时未返回可用内容");
                return data;
            }
        }
        throw new IOException("未找到节目数据，请重试");
    }
    private static final Pattern JSON_LD = Pattern.compile(
            "<script\\b[^>]*\\btype\\s*=\\s*[\"']application/ld\\+json[\"'][^>]*>(.*?)</script>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    public JSONObject page(String path,String field) throws Exception {
        String html = new String(download(ORIGIN + path, 8 * 1024 * 1024), "UTF-8");
        JSONObject result = parsePage(html, field);
        if ("vid".equals(field)) {
            String clip = publicPreview(html, path);
            if (!clip.isEmpty()) result.put("public_preview_url", clip);
        }
        return result;
    }

    static String publicPreview(String html, String playerPath) {
        Matcher scripts = JSON_LD.matcher(html);
        while (scripts.find()) {
            try {
                JSONObject video = new JSONObject(scripts.group(1));
                if (!"VideoObject".equals(video.optString("@type"))) continue;
                URI pageUrl = new URI(video.optString("url"));
                String host = pageUrl.getHost();
                if (!"https".equals(pageUrl.getScheme())
                        || !("hongguoduanju.com".equals(host) || "www.hongguoduanju.com".equals(host))
                        || !playerPath.equals(pageUrl.getPath())) continue;
                String clip = video.optString("contentUrl");
                if (SourceCatalog.media(clip)) return clip;
            } catch (JSONException | URISyntaxException invalid) {
                // An unrelated or invalid structured-data script is not a media source.
            }
        }
        return "";
    }
    public JSONObject category(String type,String tag,int page) throws Exception {
        if(!Arrays.asList("real-drama","comic-drama","ai-drama").contains(type))throw new IOException("不支持的分类");
        if(!tag.matches("[a-z-]*"))throw new IOException("无效的筛选");
        JSONObject saved=cachedCategory(type,tag,page);if(saved!=null)return saved;
        JSONObject result=page("/category/"+type+(tag.isEmpty()?"":"/"+tag)+"?page="+Math.max(1,page),"recommendList");
        if(cache!=null){String key=categoryKey(type,tag,page);cache.edit().putString(key,result.toString()).putLong(key+".at",System.currentTimeMillis()).apply();}
        return result;
    }
    public JSONObject search(String keyword)throws Exception{
        String query=keyword==null?"":keyword.trim();
        if(query.isEmpty()||query.length()>100)throw new IOException("请输入 1 到 100 个字的剧名或演员名");
        String path = "/api/search/result?query=" + SourceCatalog.encode(query);
        return new JSONObject(new String(download(ORIGIN + path, 8 * 1024 * 1024), "UTF-8"));
    }
    static String playerPath(String series, String video) throws IOException {
        if (!video.matches("[0-9]{1,24}|v1_[A-Za-z0-9_-]{1,128}")) {
            throw new IOException("无效的拾光分集编号，请刷新作品详情");
        }
        return "/player/" + SourceCatalog.numeric(series) + "/" + video;
    }
    public JSONObject detail(String series) throws Exception {
        return page("/detail?series_id=" + SourceCatalog.numeric(series), "seriesDetail");
    }
    private JSONObject playerData(String series, String video) throws Exception {
        JSONObject data = page(playerPath(series, video), "vid");
        if (!series.equals(data.optString("series_id")) || !video.equals(data.optString("vid"))) {
            throw new IOException("官网返回的集数不匹配");
        }
        return data;
    }
    JSONObject playerDimensions(String series, String video) throws Exception {
        JSONObject data = playerData(series, video);
        JSONObject legacy = data.optJSONObject("video_player_info");
        if (legacy != null) return legacy;
        JSONObject info = data.optJSONObject("publicVideoSeo");
        if (info == null || !series.equals(info.optString("seriesId"))
                || !video.equals(info.optString("itemId"))) return null;
        return info;
    }
    public JSONObject play(String series,String video) throws Exception {
        JSONObject data = playerData(series, video);
        JSONObject info = data.optJSONObject("video_player_info");
        if (!data.optBoolean("protectedPlayback") && info != null
                && SourceCatalog.media(info.optString("main_url"))) return info;
        String clip = data.optString("public_preview_url");
        if (SourceCatalog.media(clip))
            return new JSONObject().put("main_url", clip).put("public_preview", true);
        throw new IOException("官网暂未提供该集的公开播放地址");
    }
    public static int accessible(JSONObject series) {
        JSONArray ids=series.optJSONArray("vid_list");
        return ids==null?0:ids.length();
    }
}
