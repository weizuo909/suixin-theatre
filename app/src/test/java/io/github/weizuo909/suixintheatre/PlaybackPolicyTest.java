package io.github.weizuo909.suixintheatre;

import static org.junit.Assert.*;

import org.junit.Test;

public class PlaybackPolicyTest {
  @Test
  public void liveOffsetRespectsSegmentsAndWindow() {
    assertEquals(28000, PlaybackPolicy.liveOffset(2000, 6000, 30000));
    assertEquals(30000, PlaybackPolicy.liveOffset(6000, 12000, 36000));
    assertEquals(40000, PlaybackPolicy.liveOffset(6000, 12000, 60000));
    assertEquals(4000, PlaybackPolicy.liveOffset(2000, 10000, 6000));
    assertEquals(3000, PlaybackPolicy.liveOffset(6000, 18000, 6000));
    assertEquals(500, PlaybackPolicy.liveOffset(6000, 18000, 1000));
  }

  @Test
  public void liveRefillAimsForThirtySecondsOnlyWhenTheLiveWindowCanSupplyIt() {
    assertEquals(30000, PlaybackPolicy.liveRefillTarget(0, 0));
    assertEquals(30000, PlaybackPolicy.liveRefillTarget(60000, 6000));
    assertEquals(17000, PlaybackPolicy.liveRefillTarget(27000, 10000));
    assertEquals(4000, PlaybackPolicy.liveRefillTarget(6000, 2000));
    assertEquals(500, PlaybackPolicy.liveRefillTarget(1000, 2000));
  }

  @Test
  public void liveRefillAllowsTimeForSegmentsButStillRecoversWhenSupplyStops() {
    assertFalse(PlaybackPolicy.liveRefillNeedsRecovery(19000, 19000));
    assertTrue(PlaybackPolicy.liveRefillNeedsRecovery(20000, 20000));
    assertFalse(PlaybackPolicy.liveRefillNeedsRecovery(44999, 1000));
    assertTrue(PlaybackPolicy.liveRefillNeedsRecovery(45000, 1000));
    assertTrue(PlaybackPolicy.liveRefillCanRelax(15000, 10000, 17000));
    assertFalse(PlaybackPolicy.liveRefillCanRelax(14999, 10000, 17000));
    assertFalse(PlaybackPolicy.liveRefillCanRelax(15000, 4000, 17000));
    assertFalse(PlaybackPolicy.liveRefillTooSlow(24999, 0, 2));
    assertFalse(PlaybackPolicy.liveRefillTooSlow(25000, 20000, 2));
    assertTrue(PlaybackPolicy.liveRefillTooSlow(25000, 12000, 2));
    assertFalse(PlaybackPolicy.liveRefillTooSlow(25000, 12000, 1));
  }

  @Test
  public void activePlaybackAlwaysWins() {
    assertTrue(PlaybackPolicy.mayPreload(true, false, true, false, 9000, false));
    assertFalse(PlaybackPolicy.mayPreload(true, false, true, true, 30000, false));
    assertFalse(PlaybackPolicy.mayPreload(true, false, true, false, 7000, false));
    assertFalse(PlaybackPolicy.mayPreload(true, true, true, false, 30000, false));
    assertFalse(PlaybackPolicy.mayPreload(false, false, true, false, 30000, false));
    assertFalse(PlaybackPolicy.mayPreload(true, false, true, false, 17000, true));
    assertTrue(PlaybackPolicy.mayPreload(true, false, true, false, 18000, true));
  }

  @Test
  public void liveProfileKeepsMoreForwardBufferWithoutExpandingTheByteBudget() {
    PlaybackPolicy.Profile profile = new PlaybackPolicy.Profile(true, false, true, 96L * 1024 * 1024);
    assertEquals(30000, profile.min);
    assertEquals(40000, profile.max);
    assertEquals(3000, profile.start);
    assertEquals(8000, profile.restart);
    assertEquals(16 * 1024 * 1024, profile.memory);
    assertEquals(40000, PlaybackPolicy.LIVE_TARGET_OFFSET_MS);
  }

  @Test
  public void liveStallWatchdogOnlyTripsForForegroundPlaybackPastItsBudget() {
    assertFalse(PlaybackPolicy.liveNeedsRecovery(true, false, false, 11999, 0));
    assertTrue(PlaybackPolicy.liveNeedsRecovery(true, false, false, 12000, 0));
    assertFalse(PlaybackPolicy.liveNeedsRecovery(true, false, true, 30000, 7999));
    assertTrue(PlaybackPolicy.liveNeedsRecovery(true, false, true, 30000, 8000));
    assertFalse(PlaybackPolicy.liveNeedsRecovery(false, false, true, 30000, 9000));
    assertFalse(PlaybackPolicy.liveNeedsRecovery(true, true, true, 30000, 9000));
  }

  @Test
  public void endIsConsumedOnceAndLateCallbacksAreRejected() {
    PlaybackPolicy.Session s = new PlaybackPolicy.Session();
    long first = s.begin();
    assertTrue(s.end(first));
    assertFalse(s.end(first));
    long second = s.begin();
    assertFalse(s.end(first));
    assertTrue(s.end(second));
  }

  @Test
  public void memoryBudgetFitsLowHeap() {
    PlaybackPolicy.Profile p = new PlaybackPolicy.Profile(false, false, true, 96L * 1024 * 1024);
    assertEquals(16 * 1024 * 1024, p.memory);
    assertEquals(4 * 1024 * 1024, p.preloadMemory);
    assertTrue(p.start <= p.min);
    assertTrue(p.restart <= p.min);
    assertEquals(60000, p.max);
  }

  @Test
  public void allVodProfilesTargetThirtyToSixtySecondsWithinTheirByteBudget() {
    for (boolean shortForm : new boolean[] {false, true}) {
      PlaybackPolicy.Profile profile = new PlaybackPolicy.Profile(false, shortForm, false, 256L * 1024 * 1024);
      assertEquals(30000, profile.min);
      assertEquals(60000, profile.max);
      assertTrue(profile.memory <= 64L * 1024 * 1024);
      assertTrue(profile.preloadMemory <= 16L * 1024 * 1024);
    }
  }

  @Test
  public void nextMediaBudgetGrowsOnlyNearEnd() {
    assertEquals(30000, PlaybackPolicy.preloadDuration(true, 90000));
    assertEquals(30000, PlaybackPolicy.preloadDuration(true, 12000));
    assertEquals(30000, PlaybackPolicy.preloadDuration(false, 120000));
    assertEquals(60000, PlaybackPolicy.preloadDuration(false, 10000));
  }
}
