package io.github.weizuo909.suixintheatre;

import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import org.json.*;

/** Bounded, local diagnostics. No media URLs, headers or audio are recorded. */
final class PlaybackMetrics {
  private static final ExecutorService WRITER = Executors.newSingleThreadExecutor();
  final AtomicFile file;

  PlaybackMetrics(Context context) {
    file = new AtomicFile(new File(context.getFilesDir(), "playback-metrics.json"));
  }

  void record(
      String kind,
      String identity,
      long firstFrame,
      long played,
      long rebuffer,
      int stalls,
      long maxBuffer,
      long cacheBytes,
      boolean preloaded,
      boolean preparedLocal,
      boolean error) {
    if (firstFrame < 0 && !error) return;
    try {
      JSONObject row =
          new JSONObject()
              .put("at", System.currentTimeMillis())
              .put("kind", kind)
              .put("content", identity)
              .put("first_frame_ms", firstFrame)
              .put("played_ms", played)
              .put("rebuffer_ms", rebuffer)
              .put("stalls", stalls)
              .put("max_buffer_ms", maxBuffer)
              .put("cached_bytes_read", cacheBytes)
              .put("preloaded", preloaded)
              .put("prepared_local_cache", preparedLocal)
              .put("error", error)
              .put(
                  "heap_used_bytes",
                  Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory());
      WRITER.execute(() -> append(row));
    } catch (JSONException ignored) {
    }
  }

  private void append(JSONObject row) {
    FileOutputStream out = null;
    try {
      JSONArray previous = new JSONArray();
      try {
        previous = new JSONArray(new String(file.readFully(), StandardCharsets.UTF_8));
      } catch (Exception ignored) {
      }
      JSONArray next = new JSONArray();
      for (int i = Math.max(0, previous.length() - 99); i < previous.length(); i++)
        next.put(previous.get(i));
      next.put(row);
      out = file.startWrite();
      out.write(next.toString().getBytes(StandardCharsets.UTF_8));
      file.finishWrite(out);
    } catch (Exception e) {
      if (out != null) file.failWrite(out);
    }
  }
}
