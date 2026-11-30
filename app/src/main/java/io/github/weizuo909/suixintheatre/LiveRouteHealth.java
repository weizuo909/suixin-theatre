package io.github.weizuo909.suixintheatre;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Remembers playback continuity per URL; short probe latency is not a stability score. */
final class LiveRouteHealth {
  static final long FAILURE_COOLDOWN_MS = 120_000;
  private final Map<String, Long> longestPlaybackMs = new HashMap<>();
  private final Map<String, Long> failedAtMs = new HashMap<>();

  void played(String url, long uninterruptedMs) {
    if (uninterruptedMs >= 15_000) {
      longestPlaybackMs.merge(url, uninterruptedMs, Math::max);
      failedAtMs.remove(url);
    }
  }

  void failed(String url, long nowMs) {
    failedAtMs.put(url, nowMs);
  }

  int best(List<String> urls, Set<Integer> excluded, long nowMs) {
    int best = -1;
    for (int index = 0; index < urls.size(); index++) {
      if (excluded.contains(index)) continue;
      if (best < 0 || compare(urls.get(index), urls.get(best), nowMs) < 0) best = index;
    }
    return best;
  }

  private int compare(String first, String second, long nowMs) {
    long firstFailed = failedAtMs.getOrDefault(first, Long.MIN_VALUE);
    long secondFailed = failedAtMs.getOrDefault(second, Long.MIN_VALUE);
    boolean firstCooling = failedAtMs.containsKey(first) && nowMs - firstFailed < FAILURE_COOLDOWN_MS;
    boolean secondCooling = failedAtMs.containsKey(second) && nowMs - secondFailed < FAILURE_COOLDOWN_MS;
    if (firstCooling != secondCooling) return firstCooling ? 1 : -1;
    if (firstCooling) return Long.compare(firstFailed, secondFailed);
    return Long.compare(
        longestPlaybackMs.getOrDefault(second, 0L),
        longestPlaybackMs.getOrDefault(first, 0L));
  }
}
