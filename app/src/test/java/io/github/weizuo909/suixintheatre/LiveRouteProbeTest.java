package io.github.weizuo909.suixintheatre;

import static org.junit.Assert.*;
import android.os.SystemClock;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.*;
import okio.Buffer;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class LiveRouteProbeTest {
  MockWebServer server;
  LiveRouteProbe probe;

  @Before public void create() throws Exception {
    server = new MockWebServer();
    server.start();
    probe = new LiveRouteProbe(Runnable::run, new OkHttpClient());
  }

  @After public void close() throws Exception {
    probe.close();
    server.shutdown();
  }

  @Test public void hlsProbeReadsAnActualMediaSegmentRatherThanOnlyTheManifest() throws Exception {
    server.enqueue(new MockResponse().setBody("#EXTM3U\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:10\n#EXTINF:2,\npart.ts\n"));
    server.enqueue(mediaResponse());
    CountDownLatch ready = new CountDownLatch(1);
    probe.probe(Collections.singletonList(server.url("/live/list.m3u8").toString()), (route, ms) -> ready.countDown());
    assertTrue(ready.await(5, TimeUnit.SECONDS));
    RecordedRequest manifest = server.takeRequest(1, TimeUnit.SECONDS);
    RecordedRequest media = server.takeRequest(1, TimeUnit.SECONDS);
    assertEquals("GET", manifest.getMethod());
    assertEquals("/live/part.ts", media.getPath());
    assertEquals("GET", media.getMethod());
    assertEquals("bytes=0-32767", media.getHeader("Range"));
  }

  @Test public void redirectedManifestResolvesRelativeSegmentsAtTheFinalHostPath() throws Exception {
    MockWebServer edge = new MockWebServer();
    edge.start();
    try {
      server.enqueue(new MockResponse().setResponseCode(302)
          .addHeader("Location", edge.url("/edge/live.m3u8")));
      edge.setDispatcher(new Dispatcher() {
        @Override public MockResponse dispatch(RecordedRequest request) {
          if (request.getPath().equals("/edge/live.m3u8"))
            return new MockResponse().setBody("#EXTM3U\n#EXT-X-TARGETDURATION:4\n"
                + "#EXT-X-MEDIA-SEQUENCE:1\n#EXTINF:4,\nchunks/part.ts\n");
          if (request.getPath().equals("/edge/chunks/part.ts")) return mediaResponse();
          return new MockResponse().setResponseCode(404);
        }
      });
      CountDownLatch ready = new CountDownLatch(1);
      probe.probe(Collections.singletonList(server.url("/entry.m3u8").toString()),
          (route, ms) -> ready.countDown());
      assertTrue("The redirected stream must be accepted", ready.await(5, TimeUnit.SECONDS));
      assertEquals("/entry.m3u8", server.takeRequest(1, TimeUnit.SECONDS).getPath());
      assertEquals("/edge/live.m3u8", edge.takeRequest(1, TimeUnit.SECONDS).getPath());
      assertEquals("/edge/chunks/part.ts", edge.takeRequest(1, TimeUnit.SECONDS).getPath());
    } finally { edge.shutdown(); }
  }

  @Test public void twoWorkersProbeAllSixRoutesWithoutUnboundedParallelRequests() throws Exception {
    CountDownLatch firstTwo = new CountDownLatch(2), release = new CountDownLatch(1), finished = new CountDownLatch(6);
    AtomicInteger simultaneous = new AtomicInteger(), maximum = new AtomicInteger();
    server.setDispatcher(new Dispatcher() {
      @Override public MockResponse dispatch(RecordedRequest request) throws InterruptedException {
        int active = simultaneous.incrementAndGet();
        maximum.accumulateAndGet(active, Math::max);
        firstTwo.countDown();
        release.await(2, TimeUnit.SECONDS);
        simultaneous.decrementAndGet();
        return mediaResponse();
      }
    });
    List<String> urls = new ArrayList<>();
    for (int i = 0; i < 6; i++) urls.add(server.url("/" + i + ".ts").toString());
    probe.probe(urls, (route, ms) -> finished.countDown());
    try {
      assertTrue(firstTwo.await(2, TimeUnit.SECONDS));
      assertEquals(2, server.getRequestCount());
    } finally { release.countDown(); }
    assertTrue(finished.await(5, TimeUnit.SECONDS));
    assertEquals(6, server.getRequestCount());
    assertEquals(2, maximum.get());
  }

  @Test public void cancelRejectsAlreadyQueuedCallbacks() throws Exception {
    probe.close();
    BlockingQueue<Runnable> delivery = new LinkedBlockingQueue<>();
    probe = new LiveRouteProbe(delivery::add, new OkHttpClient());
    server.enqueue(mediaResponse());
    AtomicInteger results = new AtomicInteger();
    LiveRouteProbe.Batch batch = probe.probe(Collections.singletonList(server.url("/live.ts").toString()), (route, ms) -> results.incrementAndGet());
    Runnable callback = delivery.poll(5, TimeUnit.SECONDS);
    assertNotNull(callback);
    batch.cancel();
    callback.run();
    assertEquals(0, results.get());
  }

  @Test public void anHtmlErrorPageIsNotAcceptedAsAWorkingMediaRoute() throws Exception {
    server.enqueue(new MockResponse().setBody("<html>origin temporarily unavailable</html>"));
    try {
      probe.readMedia(server.url("/error").toString(), new RequestScope(), SystemClock.elapsedRealtime() + 3500, 0);
      fail("HTML must not win route selection");
    } catch (IOException expected) {
      assertTrue(expected.getMessage().contains("媒体"));
    }
  }

  private static MockResponse mediaResponse() {
    byte[] bytes = new byte[188 * 3];
    bytes[0] = bytes[188] = bytes[376] = 0x47;
    return new MockResponse().setBody(new Buffer().write(bytes));
  }
}
