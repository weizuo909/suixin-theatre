package io.github.weizuo909.suixintheatre;

import android.content.SharedPreferences;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

/** Video-size classification with reusable snapshots and completion-order updates. */
final class OrientationCatalog {
    static final String ALL="all",PORTRAIT="portrait",LANDSCAPE="landscape",UNKNOWN="unknown";
    private final SharedPreferences prefs;
    private final Map<String,Scan> scans=new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String,FutureTask<String>> pending=new ConcurrentHashMap<>();
    private final ExecutorService pool=Executors.newFixedThreadPool(4);
    private final Semaphore slots=new Semaphore(4);
    volatile boolean paused;
    interface Snapshot {void update(JSONObject value);}
    OrientationCatalog(SharedPreferences prefs){this.prefs=prefs;}
    void seed(android.content.Context context){
        try(java.io.InputStream input=context.getAssets().open("orientation-index.json")){
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] bytes=new byte[8192];int n;
            while((n=input.read(bytes))!=-1)out.write(bytes,0,n);
            JSONArray rows=new JSONObject(out.toString("UTF-8")).getJSONArray("entries");SharedPreferences.Editor edit=prefs.edit();
            for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);String vid=row.getString("vid");long at=row.getLong("checkedAt");if(at>prefs.getLong(vid+".at",0))edit.putString(vid,row.getString("direction")).putLong(vid+".at",at);}edit.apply();
        }catch(Exception ignored){}
    }
    static String fromDimensions(int w,int h){return w<=0||h<=0||w==h?UNKNOWN:w>h?LANDSCAPE:PORTRAIT;}
    static String label(String value){return PORTRAIT.equals(value)?"竖屏短剧":LANDSCAPE.equals(value)?"横屏短剧":"方向未识别";}
    String known(JSONObject item){JSONArray vids=item.optJSONArray("vid_list");if(vids==null||vids.length()==0)return UNKNOWN;String vid=vids.optString(0);if(System.currentTimeMillis()-prefs.getLong(vid+".at",0)>30L*86400000)return UNKNOWN;return prefs.getString(vid,UNKNOWN);}
    String resolve(WebCatalog api,JSONObject item)throws Exception{
        String cached=known(item);if(!UNKNOWN.equals(cached))return cached;
        JSONArray vids=item.optJSONArray("vid_list");if(vids==null||vids.length()==0)return UNKNOWN;
        String vid=vids.getString(0);if(paused||System.currentTimeMillis()-prefs.getLong(vid+".fail",0)<60000)return UNKNOWN;
        FutureTask<String> task=new FutureTask<>(()->{
            slots.acquire();try{
                if(paused)return UNKNOWN;
                JSONObject info=api.playerDimensions(item.getString("series_id"),vid);
                String value=info!=null?fromDimensions(info.optInt("width"),info.optInt("height")):UNKNOWN;
                if(!UNKNOWN.equals(value))prefs.edit().putString(vid,value).putLong(vid+".at",System.currentTimeMillis()).remove(vid+".fail").apply();else prefs.edit().putLong(vid+".fail",System.currentTimeMillis()).apply();return value;
            }catch(Exception e){prefs.edit().putLong(vid+".fail",System.currentTimeMillis()).apply();return UNKNOWN;}finally{slots.release();}
        });
        FutureTask<String> existing=pending.putIfAbsent(vid,task);if(existing!=null)return existing.get();try{task.run();return task.get();}finally{pending.remove(vid,task);}
    }
    static class Scan {
        final long created=System.currentTimeMillis();final List<JSONObject> matches=new ArrayList<>();final Set<String> ids=new HashSet<>(),unknown=new HashSet<>();JSONObject first;int next=1,total=1;
    }
    private JSONObject snapshot(Scan s,int page)throws Exception{
        synchronized(s){JSONObject result=s.first==null?new JSONObject():new JSONObject(s.first.toString());JSONArray list=new JSONArray();
            for(int i=(page-1)*24;i<Math.min(page*24,s.matches.size());i++)list.put(s.matches.get(i));
            return result.put("recommendList",list).put("pagination",new JSONObject().put("totalPages",Math.max(1,(s.matches.size()+23)/24)).put("total",s.matches.size()))
                .put("orientationFiltered",true).put("scanComplete",s.next>s.total).put("identified",s.matches.size()).put("unknownOrientation",s.unknown.size());}
    }
    private void accept(Scan s,JSONObject item,String value,String wanted){synchronized(s){String id=item.optString("series_id");if(UNKNOWN.equals(value))s.unknown.add(id);else{s.unknown.remove(id);if(wanted.equals(value)&&s.ids.add(id))s.matches.add(item);}}}
    void watch(WebCatalog api,String type,String tag,String direction,int page,CatalogSearch.Progress progress,Snapshot listener)throws Exception{
        String key=type+"/"+tag+"/"+direction;Scan s=scans.get(key);if(s==null||System.currentTimeMillis()-s.created>3600000){s=new Scan();scans.put(key,s);}
        if(s.first==null){for(int p=1;;p++){JSONObject source=api.cachedCategory(type,tag,p);if(source==null)break;if(p==1){s.first=source;s.total=source.getJSONObject("pagination").optInt("totalPages",1);}JSONArray items=source.getJSONArray("recommendList");for(int i=0;i<items.length();i++){JSONObject item=items.getJSONObject(i);String value=known(item);if(!UNKNOWN.equals(value))accept(s,item,value,direction);}if(p>=s.total)break;}}
        if(s.first!=null)listener.update(snapshot(s,page));
        while(s.next<=s.total){
            if(progress.cancelled()||paused)return;
            int sourcePage=s.next;JSONObject source=api.category(type,tag,sourcePage);if(progress.cancelled()||paused)return;if(s.first==null){s.first=source;s.total=source.getJSONObject("pagination").optInt("totalPages",1);}
            List<JSONObject> unresolved=new ArrayList<>();JSONArray items=source.getJSONArray("recommendList");
            for(int i=0;i<items.length();i++){JSONObject item=items.getJSONObject(i);String value=known(item);if(UNKNOWN.equals(value))unresolved.add(item);else accept(s,item,value,direction);}listener.update(snapshot(s,page));
            CompletionService<JSONObject> done=new ExecutorCompletionService<>(pool);List<Future<JSONObject>> jobs=new ArrayList<>();
            try{
                for(JSONObject item:unresolved)jobs.add(done.submit(()->{if(progress.cancelled()||paused)throw new InterruptedException();return new JSONObject().put("item",item).put("value",resolve(api,item));}));
                for(int i=0;i<jobs.size();i++){Future<JSONObject> result;while((result=done.poll(100,TimeUnit.MILLISECONDS))==null)if(progress.cancelled()||paused)return;if(progress.cancelled()||paused)return;
                    try{JSONObject found=result.get();accept(s,found.getJSONObject("item"),found.getString("value"),direction);}catch(ExecutionException ignored){}listener.update(snapshot(s,page));}
            }finally{for(Future<?> job:jobs)job.cancel(true);}
            if(progress.cancelled()||paused)return;s.next=Math.max(s.next,sourcePage+1);progress.update(s.next-1,s.total);listener.update(snapshot(s,page));
        }
    }
    JSONObject category(WebCatalog api,String type,String tag,String direction,int page,CatalogSearch.Progress progress)throws Exception{final JSONObject[] latest={null};watch(api,type,tag,direction,page,progress,data->latest[0]=data);return latest[0];}
    int filter(WebCatalog api,List<JSONObject> items,String direction,List<JSONObject> result,CatalogSearch.Progress progress)throws Exception{
        CompletionService<JSONObject> done=new ExecutorCompletionService<>(pool);List<Future<JSONObject>> jobs=new ArrayList<>();int unknown=0;
        try{for(JSONObject item:items)jobs.add(done.submit(()->new JSONObject().put("item",item).put("value",resolve(api,item))));for(int i=0;i<jobs.size();i++){if(progress.cancelled())throw new InterruptedException();try{JSONObject found=done.take().get();String value=found.getString("value");if(UNKNOWN.equals(value))unknown++;else if(direction.equals(value))result.add(found.getJSONObject("item"));}catch(ExecutionException e){unknown++;}}}finally{for(Future<?> job:jobs)job.cancel(true);}return unknown;
    }
    void retry(){scans.clear();SharedPreferences.Editor edit=prefs.edit();for(String key:prefs.getAll().keySet())if(key.endsWith(".fail"))edit.remove(key);edit.apply();}
    void close(){paused=true;pool.shutdownNow();}
}
