package io.github.weizuo909.suixintheatre;

import android.os.Looper;
import okhttp3.*;
import okhttp3.mockwebserver.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.Assert.*;
import static io.github.weizuo909.suixintheatre.CatalogModels.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE) @LooperMode(LooperMode.Mode.PAUSED)
public class RepositoryStateTest {
    CatalogRepository repository;
    interface Fetch {SourceCatalog.Page get(int page)throws Exception;}
    SourceCatalog.Source source(String id,Fetch fetch){
        return new SourceCatalog.Source(){
            public String id(){return id;}public String name(){return id;}
            public SourceCatalog.Page fetch(String q,int page)throws Exception{return fetch.get(page);}
            public JSONObject detail(String id)throws Exception{return new JSONObject();}
        };
    }
    JSONObject item(String source,String id,String area)throws Exception{
        return new JSONObject().put("source_id",source).put("source_item_id",id).put("series_id",source+":"+id).put("series_name","真实节目"+id).put("series_area",area);
    }
    void repository(SourceCatalog.Source... sources)throws Exception{
        android.content.Context context=RuntimeEnvironment.getApplication();context.deleteDatabase("theatre.db");context.getSharedPreferences("library",0).edit().clear().commit();
        repository=new CatalogRepository(context,new SourceCatalog(Arrays.asList(sources)));
        repository.storage.submit(()->{}).get();
    }
    Page load(Filter filter,Cursor cursor)throws Exception{return repository.workers.submit(()->repository.load(filter,cursor)).get(10,TimeUnit.SECONDS);}
    @After public void close(){if(repository!=null)repository.close();}
    @Test public void emptyLocalFilterPageDoesNotExhaustSource()throws Exception{
        repository(source("hema",page->new SourceCatalog.Page(Collections.singletonList(item("hema",""+page,page==1?"美国":"中国大陆")),page<2,0)));
        Filter filter=new Filter(Kind.SHORT,"","中国大陆","","");
        Page first=load(filter,null);assertTrue(first.items.isEmpty());assertTrue(first.more);
        Page second=load(filter,first.cursor);assertEquals(1,second.items.size());assertEquals("2",second.items.get(0).key.id);assertFalse(second.more);
    }
    @Test public void duplicatesAndFailedSourcesHaveIndependentCursors()throws Exception{
        repository(source("hema",page->new SourceCatalog.Page(Collections.singletonList(item("hema","same","")),page<2,0)),
            source("short_baofeng",page->{throw new java.io.IOException("offline");}));
        Filter filter=new Filter(Kind.SHORT,"","","","");
        Page first=load(filter,null);assertEquals(1,first.items.size());assertTrue(first.errors.containsKey("short_baofeng"));
        Page second=load(filter,first.cursor);assertTrue(second.items.isEmpty());assertEquals(Integer.valueOf(3),second.cursor.pages.get("hema:0"));
        assertNull(second.cursor.pages.get("short_baofeng:0"));assertTrue(second.more);
    }
    @Test public void cancelledLateResultCannotReachPage()throws Exception{
        repository();AtomicInteger delivered=new AtomicInteger();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        RequestScope request=repository.submit(repository.workers,()->{entered.countDown();try{release.await();}catch(InterruptedException ignored){}return "old";},new CatalogRepository.Callback<String>(){
            public void result(String value){delivered.incrementAndGet();}public void error(String error){delivered.incrementAndGet();}
        });
        assertTrue(entered.await(2,TimeUnit.SECONDS));request.cancel();release.countDown();repository.workers.submit(()->{}).get();
        Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(0,delivered.get());
    }
    @Test public void requestCancellationClosesTheActualHttpCall()throws Exception{
        try(MockWebServer server=new MockWebServer()){
            server.enqueue(new MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE));server.start();
            RequestScope scope=new RequestScope();Call call=new OkHttpClient().newCall(new Request.Builder().url(server.url("/slow")).build());scope.add(call);
            ExecutorService worker=Executors.newSingleThreadExecutor();
            try{
                Future<Boolean> result=worker.submit(()->{try(Response ignored=call.execute()){return false;}catch(java.io.IOException expected){return true;}});
                assertNotNull(server.takeRequest(2,TimeUnit.SECONDS));scope.cancel();
                assertTrue(call.isCanceled());assertTrue(result.get(2,TimeUnit.SECONDS));
            }finally{worker.shutdownNow();}
        }
    }
    @Test public void movieAllUsesDistinctChildLanesAndOtherSeriesAreReachable()throws Exception{
        android.content.Context context=RuntimeEnvironment.getApplication();repository=new CatalogRepository(context);
        List<CatalogRepository.Lane> movies=repository.lanes(new Filter(Kind.MOVIE,"","","",""));
        assertEquals(26,movies.size());Set<String> keys=new HashSet<>();for(CatalogRepository.Lane lane:movies){assertTrue(lane.category>1);assertTrue(keys.add(lane.key));}
        List<CatalogRepository.Lane> others=repository.lanes(new Filter(Kind.SERIES,"","其他地区","",""));
        assertTrue(others.stream().anyMatch(l->l.category==23));assertTrue(others.stream().anyMatch(l->l.category==24));
    }
}
