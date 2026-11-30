package io.github.weizuo909.suixintheatre;

import android.net.Uri;
import android.os.SystemClock;
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Two bounded network workers measure actual media reachability, never audio/video decoding. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class LiveRouteProbe implements AutoCloseable {
  interface Result { void available(int route, long latencyMs); }
  static final long ROUTE_BUDGET_MS = 3500, BATCH_BUDGET_MS = 12000;
  static final int MAX_ROUTES = 6;
  private final Executor callbacks;
  private final OkHttpClient client;
  private final ThreadPoolExecutor workers;
  private final java.util.Set<Batch> batches = ConcurrentHashMap.newKeySet();
  private volatile boolean closed;

  LiveRouteProbe(Executor callbacks) { this(callbacks, NetworkClients.MEDIA); }

  LiveRouteProbe(Executor callbacks, OkHttpClient base) {
    this.callbacks = callbacks;
    client = base.newBuilder().connectTimeout(1500, TimeUnit.MILLISECONDS)
        .readTimeout(1500, TimeUnit.MILLISECONDS).callTimeout(ROUTE_BUDGET_MS, TimeUnit.MILLISECONDS).build();
    workers = new ThreadPoolExecutor(2, 2, 15, TimeUnit.SECONDS,
        new LinkedBlockingQueue<>(4), runnable -> {
          Thread thread = new Thread(runnable, "live-route-probe");
          thread.setDaemon(true);
          return thread;
        }, new ThreadPoolExecutor.AbortPolicy());
    workers.allowCoreThreadTimeOut(true);
  }

  final class Batch {
    final List<RequestScope> requests = new ArrayList<>();
    final java.util.concurrent.atomic.AtomicInteger remaining;
    volatile boolean cancelled;
    Batch(int count) { remaining = new java.util.concurrent.atomic.AtomicInteger(count); }
    void finished() { if (remaining.decrementAndGet() == 0) batches.remove(this); }
    void cancel() {
      cancelled = true;
      for (RequestScope request : requests) request.cancel();
      batches.remove(this);
      workers.purge();
    }
  }

  Batch probe(List<String> urls, Result result) {
    Batch batch = new Batch(Math.min(MAX_ROUTES, urls.size()));
    if (closed || urls.isEmpty()) { batch.cancel(); return batch; }
    batches.add(batch);
    for (int index = 0; index < Math.min(MAX_ROUTES, urls.size()); index++) {
      final int route = index;
      final String url = urls.get(index);
      RequestScope request = new RequestScope();
      batch.requests.add(request);
      try {
        Future<?> future = workers.submit(() -> {
          long started = SystemClock.elapsedRealtime();
          try {
            readMedia(url, request, started + ROUTE_BUDGET_MS, 0);
            request.check();
            long latency = Math.max(1, SystemClock.elapsedRealtime() - started);
            callbacks.execute(() -> {
              if (!closed && !batch.cancelled && !request.cancelled()) result.available(route, latency);
            });
          } catch (IOException | RuntimeException ignored) {
            // A failed probe is not evidence that the player cannot decode another route.
          } finally { batch.finished(); }
        });
        request.attach(future);
      } catch (java.util.concurrent.RejectedExecutionException full) {
        request.cancel();
        batch.finished();
      }
    }
    return batch;
  }

  void readMedia(String url, RequestScope request, long deadline, int depth) throws IOException {
    if (depth > 3) throw new IOException("直播清单嵌套过深");
    Fetched fetched = get(url, request, deadline, 64 * 1024);
    byte[] body = fetched.body;
    if (body.length == 0) throw new IOException("空媒体");
    String prefix = new String(body, 0, Math.min(body.length, 32), java.nio.charset.StandardCharsets.UTF_8).trim();
    if (!prefix.startsWith("#EXTM3U")) {
      boolean ts = body.length >= 188 && (body[0] & 255) == 0x47;
      String box = body.length >= 8 ? new String(body, 4, 4, java.nio.charset.StandardCharsets.US_ASCII) : "";
      if (ts || java.util.Arrays.asList("ftyp", "styp", "moov", "moof", "mdat").contains(box)) return;
      throw new IOException("线路未返回可识别媒体");
    }
    HlsPlaylist playlist = new HlsPlaylistParser().parse(Uri.parse(fetched.url), new ByteArrayInputStream(body));
    if (playlist instanceof HlsMultivariantPlaylist) {
      HlsMultivariantPlaylist master = (HlsMultivariantPlaylist) playlist;
      if (master.variants.isEmpty()) throw new IOException("没有直播版本");
      readMedia(master.variants.get(0).url.toString(), request, deadline, depth + 1);
    } else if (playlist instanceof HlsMediaPlaylist) {
      HlsMediaPlaylist media = (HlsMediaPlaylist) playlist;
      if (media.segments.isEmpty()) throw new IOException("没有已发布片段");
      String segment = media.segments.get(Math.max(0, media.segments.size() - 2)).url;
      String resolved = androidx.media3.common.util.UriUtil.resolve(media.baseUri, segment);
      if (get(resolved, request, deadline, 32 * 1024).body.length == 0) throw new IOException("空直播片段");
    } else throw new IOException("不支持的直播清单");
  }

  private static final class Fetched {
    final String url;
    final byte[] body;

    Fetched(String url, byte[] body) { this.url = url; this.body = body; }
  }

  private Fetched get(String url, RequestScope scope, long deadline, int limit) throws IOException {
    scope.check();
    long remaining = deadline - SystemClock.elapsedRealtime();
    if (remaining <= 0) throw new IOException("探测超时");
    Call call = client.newCall(new Request.Builder().url(url).header("User-Agent", NetworkClients.USER_AGENT)
        .header("Range", "bytes=0-" + (limit - 1)).build());
    call.timeout().timeout(remaining, TimeUnit.MILLISECONDS);
    scope.add(call);
    try (Response response = call.execute()) {
      if (!response.isSuccessful() || response.body() == null) throw new IOException("线路返回 " + response.code());
      try (InputStream input = response.body().byteStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
        byte[] bytes = new byte[4096];
        while (output.size() < limit) {
          scope.check();
          int read = input.read(bytes, 0, Math.min(bytes.length, limit - output.size()));
          if (read < 0) break;
          output.write(bytes, 0, read);
        }
        // Relative HLS segment paths are relative to the final URL after redirects.
        return new Fetched(response.request().url().toString(), output.toByteArray());
      }
    } finally { scope.remove(call); }
  }

  @Override public void close() {
    closed = true;
    for (Batch batch : new ArrayList<>(batches)) batch.cancel();
    workers.shutdownNow();
  }
}
