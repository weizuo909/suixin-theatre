package io.github.weizuo909.suixintheatre;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static io.github.weizuo909.suixintheatre.CatalogModels.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE)
public class CatalogContractsTest {
    JSONObject record(String provider,String id,String title)throws Exception{
        return new JSONObject().put("source_id",provider).put("source_item_id",id).put("series_id",provider+":"+id).put("series_name",title);
    }
    @Test public void shortDramaSourcesKeepPublicEpisodesAndOfficialCatalogueSeparate() throws Exception {
        Filter all = new Filter(Kind.SHORT, "", "", "", "");
        assertTrue(all.acceptsShortSource("hema"));
        assertTrue(all.acceptsShortSource("short_baofeng"));
        assertFalse(all.acceptsShortSource("movie_baofeng"));
        assertFalse(all.accepts(new Content(record("hongguo", "7", "旧缓存"))));
        Filter official = new Filter(Kind.SHORT, "", "", "", "", "", "拾光");
        assertTrue(official.acceptsShortSource("hongguo"));
        assertNotEquals(all.cacheKey(), official.cacheKey());
        SourceCatalog sources = new SourceCatalog(new WebCatalog());
        SourceCatalog.Cms adapter = (SourceCatalog.Cms) sources.source("short_baofeng");
        assertEquals(java.util.Collections.singleton(58), adapter.allowed);
        JSONObject item = adapter.normalize(new JSONObject().put("vod_id", "17").put("vod_name", "短剧")
            .put("vod_play_url", "第1集$https://media.example.test/1.m3u8#第2集$https://media.example.test/2.m3u8"));
        Content c = new Content(item);
        assertEquals(Kind.SHORT, c.key.kind);
        assertEquals("https://media.example.test/2.m3u8", c.episodes.get(1).routes.get(0).url);
    }

    @Test public void identicalTitlesCannotMergeDifferentTypesOrProviders()throws Exception{
        Content movie=new Content(record("movie_liangzi","1","同名").put("is_movie",true));
        Content series=new Content(record("liangzi","1","同名"));
        Content another=new Content(record("movie_feifan","1","同名").put("is_movie",true));
        assertNotEquals(movie.key,series.key);assertNotEquals(movie.key,another.key);
    }
    @Test public void signedUrlAndInsertedEpisodeCannotMoveResumeIdentity()throws Exception{
        JSONObject old=record("liangzi","1","节目").put("vid_list",new JSONArray().put("https://a.test/e2.mp4?sig=old")).put("episode_names",new JSONArray().put("第2集"));
        JSONObject updated=record("liangzi","1","节目").put("vid_list",new JSONArray().put("https://a.test/e1.mp4").put("https://a.test/e2.mp4?sig=new")).put("episode_names",new JSONArray().put("第1集").put("第2集"));
        Content a=new Content(old),b=new Content(updated);
        assertEquals(a.episodes.get(0).id,b.episodes.get(1).id);assertEquals(1,b.episodeIndex(a.episodes.get(0).id,0));
    }
    @Test public void filtersUseRealMetadata()throws Exception{
        Content c=new Content(record("movie_baofeng","8","雪山").put("is_movie",true).put("series_area","内地").put("series_year","2025").put("series_genres",new JSONArray().put("悬疑")));
        assertTrue(new Filter(Kind.MOVIE,"悬疑","国产","2025","雪山").accepts(c));
        assertFalse(new Filter(Kind.MOVIE,"恐怖","全部","","").accepts(c));
        assertFalse(new Filter(Kind.MOVIE,"","美国","","").accepts(c));
        assertFalse(new Filter(Kind.MOVIE,"","","更早","").accepts(c));
    }
    @Test public void routeMappingUsesEpisodeNamesNotArrayPositions()throws Exception{
        JSONObject j=record("liangzi","9","片").put("vid_list",new JSONArray().put("https://a.test/e1.mp4").put("https://a.test/e2.mp4"))
            .put("episode_names",new JSONArray().put("1").put("2"))
            .put("play_routes",new JSONArray().put(new JSONObject().put("id","b").put("names",new JSONArray().put("2").put("1")).put("urls",new JSONArray().put("https://b.test/2.mp4").put("https://b.test/1.mp4"))));
        Content c=new Content(j);assertEquals("https://b.test/1.mp4",c.episodes.get(0).routes.get(0).url);
    }
    @Test public void cursorCopiesCannotMutatePreviousPage(){
        Cursor a=new Cursor();a.pages.put("a:6",2);a.seen.add("item");Cursor b=a.copy();b.pages.put("a:6",3);b.seen.add("new");
        assertEquals(Integer.valueOf(2),a.pages.get("a:6"));assertFalse(a.seen.contains("new"));
    }
    @Test public void cmsKeepsAllSafeRoutesAndActualYear()throws Exception{
        SourceCatalog.Cms cms=new SourceCatalog.Cms("liangzi","量子","https://a.test/api",13,new int[]{13});
        JSONObject data=cms.normalize(new JSONObject().put("vod_id",7).put("vod_name","节目").put("vod_year","1990").put("vod_play_from","A$$$B")
            .put("vod_play_url","1$https://a.test/1.m3u8$$$1$https://b.test/1.mp4"));
        assertEquals(2,data.getJSONArray("play_routes").length());assertEquals("1990",data.getString("series_year"));
    }
    @Test public void hongguoJsonSearchAcceptsResultsWithoutTheOldPageStatus() throws Exception {
        JSONObject video = new JSONObject().put("series_id", "7527125460430375961")
            .put("series_title", "一品布衣");
        JSONObject payload = new JSONObject().put("searchList",
            new JSONArray().put(new JSONObject().put("video_data", video)))
            .put("totalCount", "104").put("pageNum", 1).put("hasMore", true);
        CatalogSearch.Result result = CatalogSearch.parse(payload);
        assertEquals(104, result.totalMatches);
        assertEquals(1, result.items.size());
        assertEquals("一品布衣", result.items.get(0).getString("series_name"));

        payload.put("isSuccess", false);
        assertThrows(java.io.IOException.class, () -> CatalogSearch.parse(payload));
        assertThrows(java.io.IOException.class, () -> CatalogSearch.parse(new JSONObject()));
    }
    @Test public void hongguoOrientationReadsPublicGeometryForTheRequestedEpisode() throws Exception {
        JSONObject geometry = new JSONObject().put("seriesId", "123").put("itemId", "456")
            .put("width", 360).put("height", 640);
        JSONObject data = new JSONObject().put("isSuccess", true).put("series_id", "123")
            .put("vid", "456").put("protectedPlayback", true).put("publicVideoSeo", geometry);
        WebCatalog web = new WebCatalog() {
            @Override public JSONObject page(String path, String field) throws Exception {
                assertEquals("/player/123/456", path);
                return parsePage("<script>window._ROUTER_DATA = " + new JSONObject()
                    .put("loaderData", new JSONObject().put("player", data)) + ";</script>", field);
            }
        };
        JSONObject dimensions = web.playerDimensions("123", "456");
        assertEquals(OrientationCatalog.PORTRAIT,
            OrientationCatalog.fromDimensions(dimensions.getInt("width"), dimensions.getInt("height")));

        geometry.put("itemId", "789");
        assertNull(web.playerDimensions("123", "456"));
    }

    @Test public void hongguoKeepsPreviewOutOfEpisodePlayback() throws Exception {
        String series = "7710503618658454553";
        String episode = "v1_OrVn8y1MeMEceiaS9W_vEwgRLqA";
        String clip = "https://media.example.test/preview.mp4";
        JSONObject geometry = new JSONObject().put("seriesId", series).put("itemId", episode)
            .put("width", 360).put("height", 640);
        JSONObject state = new JSONObject().put("series_id", series).put("vid", episode)
            .put("protectedPlayback", true).put("publicVideoSeo", geometry)
            .put("public_preview_url", clip);
        WebCatalog web = new WebCatalog() {
            @Override public JSONObject page(String path, String field) {
                assertEquals("/player/" + series + "/" + episode, path);
                assertEquals("vid", field);
                return state;
            }
        };
        SourceCatalog sources = new SourceCatalog(web);
        JSONObject detail = record("hongguo", series, "初见玫瑰")
            .put("vid_list", new JSONArray().put(episode));
        assertThrows(java.io.IOException.class, () -> sources.playUrl(detail, 0));
        assertEquals(360, web.playerDimensions(series, episode).getInt("width"));
        state.remove("public_preview_url");
        assertThrows(java.io.IOException.class, () -> sources.playUrl(detail, 0));
        assertThrows(java.io.IOException.class, () -> web.play(series, "v1_a/../b"));
        state.put("vid", "v1_unrelated");
        assertThrows(java.io.IOException.class, () -> sources.playUrl(detail, 0));
    }

    @Test public void hongguoPlaysOnlyPublicEpisodeMedia() throws Exception {
        JSONObject data = new JSONObject().put("series_id", "123").put("vid", "456")
            .put("video_player_info", new JSONObject().put("main_url", "https://media.example.test/full.mp4"));
        WebCatalog web = new WebCatalog() {
            @Override public JSONObject page(String path, String field) { return data; }
        };
        assertEquals("https://media.example.test/full.mp4", web.play("123", "456").getString("main_url"));
        data.put("protectedPlayback", true).put("public_preview_url", "https://media.example.test/preview.mp4");
        assertThrows(java.io.IOException.class, () -> web.play("123", "456"));
    }
}
