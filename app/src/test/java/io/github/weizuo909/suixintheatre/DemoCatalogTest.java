package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;
import static org.junit.Assert.*;

import android.content.Context;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class DemoCatalogTest {
  private final Context context = RuntimeEnvironment.getApplication();

  @Test public void pagesAndSearchReturnOnlyMatchingDemoWorks() throws Exception {
    DemoCatalog demo = new DemoCatalog(context);
    Filter allShorts = new Filter(Kind.SHORT, "", "", "", "");
    SourceCatalog.Page first = demo.fetch(allShorts, 1);
    assertEquals(6, first.items.size());
    assertTrue(first.more);
    assertEquals(1, demo.fetch(allShorts, 2).items.size());
    assertFalse(demo.fetch(allShorts, 2).more);
    Filter query = new Filter(Kind.SHORT, "", "", "", "蓝色车票");
    assertEquals(1, demo.fetch(query, 1).items.size());
    assertTrue(demo.fetch(new Filter(Kind.MOVIE, "", "", "", "蓝色车票"), 1).items.isEmpty());
  }

  @Test public void detailAndResolvePreserveEpisodeIdentityAndReadLocalMedia() throws Exception {
    CatalogRepository repository = new CatalogRepository(context);
    try {
      for (Kind kind : Kind.values()) {
        Content card = repository.load(new Filter(kind, "", "", "", ""), null).items.get(0);
        Content detail = repository.loadDetail(card);
        assertEquals(card.key, detail.key);
        CatalogRepository.Resolved media = repository.resolveMedia(detail, 0, 0, true);
        assertEquals(detail.episodes.get(0).id, media.episode.id);
        assertTrue(media.url.startsWith("asset:///demo/"));
        try (java.io.InputStream file = context.getAssets().open(media.url.substring("asset:///".length()))) {
          assertTrue(file.read() >= 0);
        }
      }
    } finally {
      repository.close();
    }
  }

  @Test public void channelsUsePackagedMediaAndRejectUntrustedSchemes() throws Exception {
    List<LiveCatalog.Channel> list = LiveCatalog.read(context.getAssets().open("live-channels.m3u"));
    assertEquals(2, list.size());
    assertEquals("海岸放映", list.get(0).name);
    assertEquals("山间简报", list.get(1).name);
    assertTrue(list.get(0).urls.get(0).startsWith("asset:///demo/"));
    assertFalse(LiveCatalog.safeUrl("asset:///demo/../private.mp4"));
    assertFalse(LiveCatalog.safeUrl("http://example.test/stream.m3u8"));
  }
}
