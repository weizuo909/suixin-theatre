package io.github.weizuo909.suixintheatre;
import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

final class Library {
    private final SharedPreferences prefs;
    Library(SharedPreferences p){prefs=p;}
    JSONObject object(String key){try{return new JSONObject(prefs.getString(key,"{}"));}catch(Exception e){return new JSONObject();}}
    boolean favorite(String id){return object("favorites").has(id);}
    void toggle(JSONObject drama)throws Exception {
        JSONObject data=object("favorites");String id=drama.getString("series_id");
        if(data.has(id))data.remove(id);else {JSONObject item=compact(drama);item.put("saved_at",System.currentTimeMillis());data.put(id,item);trim(data);}
        prefs.edit().putString("favorites",data.toString()).apply();
    }
    JSONObject resume(String id){JSONObject item=object("history").optJSONObject(id);return item==null?new JSONObject():item;}
    void save(JSONObject drama,int episode,int position){try {
        JSONObject data=object("history"),item=compact(drama);
        item.put("episode",episode);item.put("position",position);item.put("saved_at",System.currentTimeMillis());
        data.put(drama.getString("series_id"),item);trim(data);prefs.edit().putString("history",data.toString()).apply();
    }catch(Exception ignored){}}
    static JSONObject compact(JSONObject source)throws Exception {
        JSONObject item=new JSONObject();for(String k:new String[]{"content_kind","orientation","series_id","source_id","source_name","source_item_id","series_name","series_cover","episode_cnt","episode_summary","accessible_episode_cnt","series_intro","tags","is_movie","movie_genre"})if(source.has(k))item.put(k,source.get(k));return item;
    }
    private void trim(JSONObject data){if(data.length()<=100)return;String oldest=null;long time=Long.MAX_VALUE;Iterator<String> keys=data.keys();while(keys.hasNext()){String k=keys.next();long t=data.optJSONObject(k).optLong("saved_at");if(t<time){time=t;oldest=k;}}if(oldest!=null)data.remove(oldest);}
    List<JSONObject> list(String name){List<JSONObject> items=new ArrayList<>();JSONObject data=object(name);Iterator<String> keys=data.keys();while(keys.hasNext()){JSONObject d=data.optJSONObject(keys.next());if(d!=null)items.add(d);}Collections.sort(items,(a,b)->Long.compare(b.optLong("saved_at"),a.optLong("saved_at")));return items;}
}
