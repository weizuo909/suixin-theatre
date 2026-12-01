package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;
import static org.junit.Assert.*;

import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class DemoCatalogTest {
  private final Context context = RuntimeEnvironment.getApplication();

  @Test public void detailAndResolvePreserveEpisodeIdentityAndReadLocalMedia() throws Exception {
    CatalogRepository repository = new CatalogRepository(context);
    try {
      for (Kind kind : Kind.values()) {
        String id;
        switch (kind) {
          case SHORT: id = "mist"; break;
          case SERIES: id = "route"; break;
          case MOVIE: id = "field"; break;
          case NEWS: id = "brief"; break;
          default: throw new AssertionError(kind);
        }
        ContentKey key = new ContentKey(kind, "demo", id);
        Content listed = new Content(repository.demo.detail(key));
        Content card = new Content(Library.compact(listed.raw));
        assertEquals(key, card.key);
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


}
