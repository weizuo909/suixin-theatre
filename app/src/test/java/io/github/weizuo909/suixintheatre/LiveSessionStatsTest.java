package io.github.weizuo909.suixintheatre;

import static org.junit.Assert.*;
import org.junit.Test;

public class LiveSessionStatsTest {
  @Test public void reportAccumulatesAcrossAutomaticRouteSwitchesWithoutAUrl() {
    LiveSessionStats stats = new LiveSessionStats();
    stats.start(1_000);
    stats.firstFrame(4_000);
    stats.videoSize(1920, 1080);
    stats.refillTarget(17_000);
    stats.sampleBuffer(18_000);
    stats.sampleBuffer(7_000);
    stats.buffering(10_000);
    stats.ready(11_500);
    stats.failed("ERROR_CODE_IO_BAD_HTTP_STATUS", 20_000);
    stats.switched();
    stats.videoSize(1280, 720);
    String report = stats.report("河北卫视", 1, 2, 8_000, 61_000);
    assertTrue(report.contains("首次出画：3.0 秒"));
    assertTrue(report.contains("自动换线：1 次"));
    assertTrue(report.contains("本次最低：1280 × 720"));
    assertTrue(report.contains("播放中缓冲：1 次 / 1.5 秒"));
    assertTrue(report.contains("缓冲目标：17.0 秒；本次最高：18.0 秒"));
    assertTrue(report.contains("线路错误：1 次；最近：ERROR_CODE_IO_BAD_HTTP_STATUS"));
    assertFalse(report.contains("http://"));
  }

  @Test public void startupIsNotCountedAsPlaybackRebufferAndNewChannelResetsStats() {
    LiveSessionStats stats = new LiveSessionStats();
    stats.start(0);
    stats.buffering(100);
    stats.ready(2_000);
    assertEquals(0, stats.stalls);
    stats.firstFrame(3_000);
    stats.buffering(5_000);
    assertTrue(stats.report("台", 0, 1, 0, 6_000).contains("1 次 / 1.0 秒"));
    stats.start(10_000);
    assertEquals(0, stats.stalls);
    assertEquals(0, stats.errors);
    assertEquals(0, stats.peakBufferedMs);
    assertTrue(stats.report("新台", 0, 1, 0, 10_000).contains("首次出画：尚未出画"));
  }

  @Test public void minimumResolutionAlsoDetectsWidthDropsAtTheSameHeight() {
    LiveSessionStats stats = new LiveSessionStats();
    stats.start(1_000);
    stats.videoSize(1920, 1080);
    stats.videoSize(1440, 1080);
    assertTrue(stats.report("河北卫视", 0, 1, 0, 2_000)
        .contains("本次最低：1440 × 1080"));
  }
}
