package io.github.weizuo909.suixintheatre;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.DefaultLivePlaybackSpeedControl;
import androidx.media3.exoplayer.LivePlaybackSpeedControl;

/** Cross-thread publication of a measured HLS safety offset, applied on the playback thread. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class SafeLiveSpeedControl implements LivePlaybackSpeedControl {
  private final DefaultLivePlaybackSpeedControl delegate =
      new DefaultLivePlaybackSpeedControl.Builder()
          .setFallbackMinPlaybackSpeed(.97f)
          .setFallbackMaxPlaybackSpeed(1.03f)
          .setTargetLiveOffsetIncrementOnRebufferMs(2000)
          .build();
  private volatile long requested = C.TIME_UNSET;
  private long applied = C.TIME_UNSET;

  void targetMs(long value) {
    requested = value == C.TIME_UNSET ? C.TIME_UNSET : value * 1000;
  }

  private void apply() {
    long value = requested;
    if (value != applied) {
      applied = value;
      delegate.setTargetLiveOffsetOverrideUs(value);
    }
  }

  @Override
  public void setLiveConfiguration(MediaItem.LiveConfiguration c) {
    delegate.setLiveConfiguration(c);
    apply();
  }

  @Override
  public void setTargetLiveOffsetOverrideUs(long offset) {
    delegate.setTargetLiveOffsetOverrideUs(offset);
    applied = C.TIME_UNSET;
    apply();
  }

  @Override
  public void notifyRebuffer() {
    apply();
    delegate.notifyRebuffer();
  }

  @Override
  public float getAdjustedPlaybackSpeed(long offset, long buffered) {
    apply();
    return delegate.getAdjustedPlaybackSpeed(offset, buffered);
  }

  @Override
  public long getTargetLiveOffsetUs() {
    apply();
    return delegate.getTargetLiveOffsetUs();
  }
}
