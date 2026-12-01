package io.github.weizuo909.suixintheatre;

import org.json.*;
import java.util.*;
import java.util.concurrent.*;

/** One cancellable search session; each source owns its page cursor and failure state. */
final class FederatedCatalog {
    interface Listener {void changed(Snapshot snapshot);}
    static final class Snapshot {
        final List<JSONObject> items;final Map<String,String> states;final boolean loading,more,failed;
        Snapshot(List<JSONObject> items,Map<String,String> states,boolean loading,boolean more,boolean failed){this.items=items;this.states=states;this.loading=loading;this.more=more;this.failed=failed;}
        String status(){return String.join(" · ",states.values());}
    }
    final SourceCatalog catalog;
    private final ExecutorService workers=Executors.newFixedThreadPool(6);
    private final ScheduledExecutorService deadlines=Executors.newSingleThreadScheduledExecutor();
    FederatedCatalog(SourceCatalog catalog){this.catalog=catalog;}
    Session start(String query,String source,Listener listener){Session session=new Session(query,source,"",false,listener);session.loadMore();return session;}
    Session startMovies(String source,String category,Listener listener){Session session=new Session("",source,category,true,listener);session.loadMore();return session;}
    void close(){workers.shutdownNow();deadlines.shutdownNow();}
    final class State {
        final SourceCatalog.Source source;final LinkedHashMap<String,JSONObject> items=new LinkedHashMap<>();
        int next=1,ticket;boolean more=true,pending=false;String error="";Future<?> task;ScheduledFuture<?> timeout;
        State(SourceCatalog.Source source){this.source=source;}
    }
    final class Session {
        final String query,category;final boolean movies;final Listener listener;final List<State> states=new ArrayList<>();boolean cancelled;
        final LinkedHashMap<String,JSONObject> discoveryOrder=new LinkedHashMap<>();
        Session(String query,String source,String category,boolean movies,Listener listener){this.query=query;this.category=category;this.movies=movies;this.listener=listener;for(SourceCatalog.Source s:catalog.sources)
            if((source.equals("all")||source.equals(s.id()))&&
                (movies?s instanceof SourceCatalog.MovieCms&&((SourceCatalog.MovieCms)s).supports(category):
                !(query.isEmpty()&&source.equals("all")&&(s.id().equals("liangzi")||s instanceof SourceCatalog.MovieCms))))
                states.add(new State(s));}
        synchronized void cancel(){cancelled=true;for(State s:states){if(s.task!=null)s.task.cancel(true);if(s.timeout!=null)s.timeout.cancel(false);}}
        synchronized void loadMore(){load(false);}
        synchronized void retryFailures(){load(true);}
        private void load(boolean retry){
            if(cancelled)return;for(State s:states)if(s.pending)return;
            List<State> requested=new ArrayList<>();
            for(State s:states)if(retry?!s.error.isEmpty():s.more&&s.error.isEmpty()){s.pending=true;s.error="";s.ticket++;requested.add(s);}
            emit();
            for(State s:requested){int ticket=s.ticket,page=s.next;
                s.task=workers.submit(()->{try{SourceCatalog.Page result=movies?s.source.fetchCategory(category,page):s.source.fetch(query,page);complete(s,ticket,result,null);}catch(Exception e){complete(s,ticket,null,e);}});
                final Future<?> task=s.task;
                s.timeout=deadlines.schedule(()->{if(complete(s,ticket,null,new java.io.IOException("请求超时")))task.cancel(true);},25,TimeUnit.SECONDS);
            }
        }
        private synchronized boolean complete(State s,int ticket,SourceCatalog.Page result,Exception error){
            if(cancelled||ticket!=s.ticket||!s.pending)return false;s.pending=false;if(s.timeout!=null)s.timeout.cancel(false);
            if(error!=null)s.error=error.getMessage()==null?"请求失败":error.getMessage();
            else{for(JSONObject item:result.items)s.items.put(item.optString("series_id"),item);s.next++;s.more=result.more;}
            emit();return true;
        }
        private void emit(){
            if(cancelled)return;List<JSONObject> rows=new ArrayList<>();Map<String,String> labels=new LinkedHashMap<>();boolean loading=false,more=false,failed=false;
            // Interleave sources so that the first source cannot fill the entire first screen.
            int max=0;List<List<JSONObject>> lists=new ArrayList<>();
            for(State s:states){List<JSONObject> list=new ArrayList<>(s.items.values());lists.add(list);max=Math.max(max,list.size());loading|=s.pending;more|=s.more&&s.error.isEmpty();failed|=!s.error.isEmpty();labels.put(s.source.id(),s.source.name()+" "+(s.pending?"搜索中":!s.error.isEmpty()?"暂不可用":list.size()+"部"));}
            for(int i=0;i<max;i++)for(List<JSONObject> list:lists)if(i<list.size())rows.add(list.get(i));
            List<JSONObject> grouped=group(rows,query);
            // Late sources and later pages append without moving cards already on screen.
            if(query.isEmpty()){for(JSONObject item:grouped)discoveryOrder.put(titleKey(item.optString("series_name")),item);grouped=new ArrayList<>(discoveryOrder.values());}
            listener.changed(new Snapshot(grouped,labels,loading,more,failed));
        }
    }
    static String titleKey(String title){return title.replaceAll("[\\s\\u3000]+","").toLowerCase(Locale.ROOT);}
    static List<JSONObject> group(List<JSONObject> rows,String keyword){
        LinkedHashMap<String,JSONObject> groups=new LinkedHashMap<>();Set<String> seen=new HashSet<>();
        try{for(JSONObject row:rows){String identity=SourceCatalog.sourceId(row)+"/"+row.optString("source_item_id",row.optString("series_id"));if(!seen.add(identity))continue;
            String key=titleKey(row.optString("series_name"));if(key.isEmpty())continue;JSONObject group=groups.get(key);
            JSONObject variant=new JSONObject(row.toString());variant.remove("source_options");
            if(group==null){group=new JSONObject(variant.toString());group.put("source_options",new JSONArray());groups.put(key,group);}
            group.getJSONArray("source_options").put(variant);
        }}catch(JSONException e){throw new IllegalStateException(e);}
        List<JSONObject> result=new ArrayList<>(groups.values());String query=titleKey(keyword);
        if(!query.isEmpty())Collections.sort(result,(a,b)->Integer.compare(rank(a,query),rank(b,query)));
        return result;
    }
    private static int rank(JSONObject item,String query){String title=titleKey(item.optString("series_name"));return title.equals(query)?0:title.startsWith(query)?1:title.contains(query)?2:3;}
    static List<JSONObject> filter(List<JSONObject> groups,String source,String query){
        if(source.equals("all"))return groups;List<JSONObject> rows=new ArrayList<>();for(JSONObject group:groups)for(JSONObject variant:SourceCatalog.objects(group.optJSONArray("source_options")))if(SourceCatalog.sourceId(variant).equals(source))rows.add(variant);return group(rows,query);
    }
}
