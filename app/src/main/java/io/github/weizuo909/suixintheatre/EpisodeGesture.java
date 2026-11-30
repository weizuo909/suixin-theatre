package io.github.weizuo909.suixintheatre;

/** Shared labels for swipe feedback and first/last episode boundaries. */
final class EpisodeGesture {
  private EpisodeGesture() {}

  static String label(int current, int count, int delta, boolean release) {
    int next = current + delta;
    if (next < 0) return "已到第一集";
    if (next >= count) return "已到最后一集";
    if (delta > 0) return release ? "播放下一集" : "松开播放下一集";
    return release ? "播放上一集" : "松开播放上一集";
  }
}
