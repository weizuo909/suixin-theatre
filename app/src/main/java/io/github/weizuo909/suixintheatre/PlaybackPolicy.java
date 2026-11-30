package io.github.weizuo909.suixintheatre;

/** Pure policy, shared by playback and deterministic unit tests. Durations are media ms. */
final class PlaybackPolicy {
  static final long VIDEO_BUDGET = 500L * 1024 * 1024, IMAGE_BUDGET = 100L * 1024 * 1024;
  static final long LIVE_TARGET_OFFSET_MS = 40000;
  static final long LIVE_REFILL_TARGET_MS = 30000;

  static final class Profile {
    final int min, max, start, restart, memory, preloadMemory;

    Profile(boolean live, boolean shortForm, boolean lowMemory, long heap) {
      min = 30000;
      max = live ? 40000 : 60000;
      start = live ? 3000 : 1500;
      restart = live ? 8000 : shortForm ? 3000 : 4000;
      memory =
          (int)
              Math.min((lowMemory ? 32L : 64L) * 1024 * 1024, Math.max(4L * 1024 * 1024, heap / 6));
      preloadMemory =
          (int)
              Math.min((lowMemory ? 8L : 16L) * 1024 * 1024, Math.max(2L * 1024 * 1024, heap / 24));
    }
  }

  static boolean mayPreload(
      boolean foreground,
      boolean speech,
      boolean playing,
      boolean loading,
      long buffer,
      boolean live) {
    return foreground && !speech && playing && !loading && buffer >= (live ? 18000 : 8000);
  }

  static boolean liveNeedsRecovery(boolean foreground, boolean speech, boolean rendered,
      long preparingMs, long bufferingMs) {
    return foreground && !speech
        && (rendered ? bufferingMs >= 8000 : preparingMs >= 12000);
  }

  static long liveOffset(long segment, long holdBack, long window) {
    long desired = Math.max(LIVE_TARGET_OFFSET_MS, Math.max(segment * 3, holdBack));
    if (window > 0 && window <= Math.max(1000, segment)) return Math.max(1, window / 2);
    return window > 0
        ? Math.max(0, Math.min(desired, Math.max(0, window - Math.max(1000, segment))))
        : desired;
  }

  static long liveRefillTarget(long window, long segment) {
    if (window <= 0) return LIVE_REFILL_TARGET_MS;
    long available = window - Math.max(1000, segment);
    if (available <= 0) available = Math.max(1, window / 2);
    return Math.min(LIVE_REFILL_TARGET_MS, available);
  }

  static boolean liveRefillCanRelax(long noProgressMs, long bufferedMs, long targetMs) {
    return noProgressMs >= 15000 && bufferedMs >= 8000 && bufferedMs < targetMs;
  }

  static boolean liveRefillNeedsRecovery(long bufferingMs, long noProgressMs) {
    return bufferingMs >= 45000 || noProgressMs >= 20000;
  }

  static boolean liveRefillTooSlow(long bufferingMs, long gainedMs, int routeCount) {
    return routeCount > 1 && bufferingMs >= 25000 && gainedMs * 4 < bufferingMs * 3;
  }

  static long preloadDuration(boolean shortForm, long remaining) {
    // Media3 stops at end-of-source for episodes shorter than this target; byte caps still win.
    return !shortForm && remaining >= 0 && remaining < 45000 ? 60000 : 30000;
  }

  static final class Session {
    private long generation;
    private boolean ended;

    long begin() {
      ended = false;
      return ++generation;
    }

    boolean current(long token) {
      return token == generation;
    }

    boolean end(long token) {
      if (!current(token) || ended) return false;
      ended = true;
      return true;
    }
  }
}
