package io.github.weizuo909.suixintheatre;

import java.util.ArrayList;
import java.util.List;

/** Bounded selection only; the Media3 manager owns and reuses the actual media samples. */
final class LivePreloadPlan {
  static final int MAX_WARM_CHANNELS = 1;
  static final long FRESH_MS = 10000, MEDIA_TARGET_MS = 2000;

  static String key(LiveCatalog.Channel channel) {
    return channel == null ? "" : channel.group + "/" + LiveCatalog.stationKey(channel.name);
  }

  static List<LiveCatalog.Channel> choose(List<LiveCatalog.Channel> visible,
      LiveCatalog.Channel current, LiveCatalog.Channel focused) {
    List<LiveCatalog.Channel> result = new ArrayList<>();
    // Do not fetch neighboring HD streams continuously while the viewer watches one channel.
    if (focused == null || visible.isEmpty()) return result;
    for (LiveCatalog.Channel candidate : visible)
      if (key(candidate).equals(key(focused))) { add(result, candidate, current); break; }
    return result;
  }

  private static void add(List<LiveCatalog.Channel> result, LiveCatalog.Channel candidate,
      LiveCatalog.Channel current) {
    if (candidate == null || candidate.urls.isEmpty() || result.size() >= MAX_WARM_CHANNELS
        || key(candidate).equals(key(current))) return;
    for (LiveCatalog.Channel existing : result) if (key(existing).equals(key(candidate))) return;
    result.add(candidate);
  }
}
