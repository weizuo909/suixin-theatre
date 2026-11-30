package io.github.weizuo909.suixintheatre;

/** One visible list's demand for subsequent pages; never owns or restarts network requests. */
final class AutoPagination {
  static final int MAX_EMPTY_CONTINUATIONS = 3;
  private long claimedGeneration = Long.MIN_VALUE;
  private int lastVisible = -1, emptyContinuations;

  /** A new user scroll permits another bounded search while preserving the source cursors. */
  void userScrolled() {
    emptyContinuations = 0;
  }

  boolean claim(
      long generation,
      boolean loading,
      boolean more,
      boolean pageAdvanced,
      int visibleCount,
      boolean nearEnd) {
    if (loading || !more || !pageAdvanced || !nearEnd || generation == claimedGeneration)
      return false;
    if (visibleCount > lastVisible) emptyContinuations = 0;
    else if (emptyContinuations >= MAX_EMPTY_CONTINUATIONS) return false;
    else emptyContinuations++;
    lastVisible = visibleCount;
    claimedGeneration = generation;
    return true;
  }
}
