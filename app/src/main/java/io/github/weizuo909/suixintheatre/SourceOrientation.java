package io.github.weizuo909.suixintheatre;

import android.content.SharedPreferences;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

/** Source-aware dimension cache. Unknown videos never pass a landscape-only filter. */
final class SourceOrientation {
    final SourceCatalog sources; final WebCatalog web; final OrientationCatalog original;
    final SharedPreferences prefs;
    final ExecutorService pool = Executors.newFixedThreadPool(2);
    final Set<String> pending = ConcurrentHashMap.newKeySet();
    volatile boolean closed;
    SourceOrientation(SourceCatalog sources, WebCatalog web, OrientationCatalog original, SharedPreferences prefs) {
        this.sources=sources; this.web=web; this.original=original; this.prefs=prefs;
    }
    static String key(JSONObject item) { return SourceCatalog.sourceId(item)+"/"+item.optString("source_item_id",item.optString("series_id")); }
    String known(JSONObject item) {
        String key=key(item);
        if(System.currentTimeMillis()-prefs.getLong(key+".at",0)<30L*86400000) return prefs.getString(key,OrientationCatalog.UNKNOWN);
        return SourceCatalog.sourceId(item).equals("hongguo")?original.known(item):OrientationCatalog.UNKNOWN;
    }
    void request(JSONObject item,Runnable changed) {
        String key=key(item);
        if(closed||original.paused||pending.size()>=24||!known(item).equals(OrientationCatalog.UNKNOWN)||System.currentTimeMillis()-prefs.getLong(key+".fail",0)<3600000||!pending.add(key))return;
        pool.execute(()->{
            try {
                if(closed||original.paused)return;
                JSONObject detail=sources.detail(item).getJSONObject("seriesDetail");
                String value;
                if(SourceCatalog.sourceId(item).equals("hongguo")) value=original.resolve(web,detail);
                else {
                    int[] dimensions=Mp4Dimensions.read(sources.playUrl(detail,0),detail.optString("play_referer"));
                    value=OrientationCatalog.fromDimensions(dimensions[0],dimensions[1]);
                }
                if(value.equals(OrientationCatalog.UNKNOWN))prefs.edit().putLong(key+".fail",System.currentTimeMillis()).apply();
                else prefs.edit().putString(key,value).putLong(key+".at",System.currentTimeMillis()).remove(key+".fail").apply();
            }catch(Exception ignored){prefs.edit().putLong(key+".fail",System.currentTimeMillis()).apply();}
            finally {pending.remove(key);if(!closed)changed.run();}
        });
    }
    List<JSONObject> landscape(List<JSONObject> groups,String query) {
        List<JSONObject> accepted=new ArrayList<>();
        for(JSONObject group:groups)for(JSONObject item:variants(group))if(OrientationCatalog.LANDSCAPE.equals(known(item)))accepted.add(item);
        return FederatedCatalog.group(accepted,query);
    }
    static List<JSONObject> variants(JSONObject item) {JSONArray options=item.optJSONArray("source_options");return options==null?Collections.singletonList(item):SourceCatalog.objects(options);}
    int unknown(List<JSONObject> groups) {int count=0;for(JSONObject group:groups)for(JSONObject item:variants(group))if(OrientationCatalog.UNKNOWN.equals(known(item)))count++;return count;}
    void retry(){SharedPreferences.Editor edit=prefs.edit();for(String key:prefs.getAll().keySet())if(key.endsWith(".fail"))edit.remove(key);edit.apply();original.retry();}
    void close(){closed=true;pool.shutdownNow();}
}
