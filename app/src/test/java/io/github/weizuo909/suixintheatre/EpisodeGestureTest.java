package io.github.weizuo909.suixintheatre;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class EpisodeGestureTest {
  @Test
  public void swipeShowsDirectionAndBothBoundaryMessages() {
    assertEquals("松开播放下一集", EpisodeGesture.label(0, 35, 1, false));
    assertEquals("播放下一集", EpisodeGesture.label(0, 35, 1, true));
    assertEquals("松开播放上一集", EpisodeGesture.label(2, 35, -1, false));
    assertEquals("已到第一集", EpisodeGesture.label(0, 35, -1, false));
    assertEquals("已到第一集", EpisodeGesture.label(0, 35, -1, true));
    assertEquals("已到最后一集", EpisodeGesture.label(34, 35, 1, false));
    assertEquals("已到最后一集", EpisodeGesture.label(34, 35, 1, true));
  }
}
