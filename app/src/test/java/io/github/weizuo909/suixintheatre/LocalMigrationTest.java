package io.github.weizuo909.suixintheatre;
import android.content.Context;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE)
public class LocalMigrationTest {
    Context context;LocalStore store;
    private void offMain(java.util.concurrent.Callable<Void> action) throws Exception {
        java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
        try { worker.submit(action).get(); } finally { worker.shutdownNow(); }
    }
    @Before public void setup(){context=RuntimeEnvironment.getApplication();context.deleteDatabase("theatre.db");context.getSharedPreferences("library",0).edit().clear().commit();new java.io.File(context.getFilesDir(),"library-before-1.8.json").delete();store=new LocalStore(context);}
    @After public void finish(){store.close();}
    @Test public void migrationIsIdempotentAndPreservesProgress()throws Exception{
        offMain(() -> {
        JSONObject item=new JSONObject().put("series_id","hema:19").put("source_id","hema").put("source_item_id","19").put("series_name","旧节目").put("episode",8).put("position",42123).put("saved_at",100);
        store.legacy.edit().putString("history",new JSONObject().put("hema:19",item).toString()).putString("favorites",new JSONObject().put("hema:19",item).toString()).commit();
        store.migrate();store.migrate();
        assertEquals(1,store.list("history").size());assertEquals(1,store.list("favorites").size());
        AppDatabase.Record r=store.db.data().find("history","hema:19");assertEquals(8,r.episode);assertEquals(42123,r.position);
        assertTrue(new java.io.File(context.getFilesDir(),"library-before-1.8.json").isFile());
        store.clear("favorites");assertEquals(1,store.list("history").size());assertTrue(store.list("favorites").isEmpty());
        return null;
        });
    }
    @Test public void corruptLegacyJsonDoesNotWriteCompletionMarker()throws Exception{
        offMain(() -> {
        store.legacy.edit().putString("history","broken").commit();
        try{store.migrate();fail("Should preserve failed migration");}catch(JSONException expected){}
        assertNull(store.db.data().find("migration","1.7"));assertEquals("broken",store.legacy.getString("history",""));
        return null;
        });
    }
}
