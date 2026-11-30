package io.github.weizuo909.suixintheatre;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;

public class LiveRouteHealthTest {
  private final List<String> urls = Arrays.asList("primary", "backup", "last", "fourth");
  private final LiveRouteHealth health = new LiveRouteHealth();

  @Test public void longUninterruptedPlaybackBeatsFastButUnprovenSources() {
    assertEquals(0, health.best(urls, Collections.emptySet(), 10_000));
    health.played("backup", 14_999);
    assertEquals(0, health.best(urls, Collections.emptySet(), 10_000));
    health.played("backup", 25_000);
    assertEquals(1, health.best(urls, Collections.emptySet(), 10_000));
  }

  @Test public void aFailedRouteCoolsDownAndHealthyBackupBecomesPreferred() {
    health.played("primary", 60_000);
    health.failed("primary", 10_000);
    assertEquals(1, health.best(urls, Collections.emptySet(), 10_001));
    assertEquals(0, health.best(urls, Collections.emptySet(), 130_001));
  }

  @Test public void everyUntriedRouteCanBeSelectedEvenBeyondThird() {
    assertEquals(3, health.best(urls, new HashSet<>(Arrays.asList(0, 1, 2)), 1_000));
    assertEquals(-1, health.best(urls, new HashSet<>(Arrays.asList(0, 1, 2, 3)), 1_000));
  }

  @Test public void whenEveryRouteRecentlyFailedTheOldestFailureIsTriedFirst() {
    health.failed("primary", 0);
    health.failed("backup", 11_000);
    assertEquals(0, health.best(urls.subList(0, 2), Collections.emptySet(), 12_000));
  }

  @Test public void stablePlaybackAfterRecoveryClearsFailureCooldown() {
    health.failed("primary", 10_000);
    assertEquals(1, health.best(urls, Collections.emptySet(), 10_001));
    health.played("primary", 14_999);
    assertEquals(1, health.best(urls, Collections.emptySet(), 20_000));
    health.played("primary", 15_000);
    assertEquals(0, health.best(urls, Collections.emptySet(), 20_000));
  }
}
