package io.github.weizuo909.suixintheatre;

import androidx.media3.common.Timeline;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.LoadControl;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.analytics.PlayerId;
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId;
import androidx.media3.exoplayer.source.TrackGroupArray;
import androidx.media3.exoplayer.trackselection.ExoTrackSelection;
import androidx.media3.exoplayer.upstream.Allocator;
import java.util.Objects;

/**
 * Gates background loading without removing prepared sources. UI writes a volatile gate and Media3's
 * playback thread observes it at the next load decision. Media3 can reclaim lower-priority sample
 * queues after a denial, so consumers must not assume completed samples remain retained indefinitely.
 * Current and preload players share this wrapper, and its delegate, via one builder.
 */
@UnstableApi
@SuppressWarnings("deprecation")
final class PreloadAwareLoadControl implements LoadControl {
  private final LoadControl delegate;
  private volatile boolean preloadAllowed;
  private volatile long preloadDenialGeneration;
  private volatile long liveRebufferTargetUs;

  PreloadAwareLoadControl(LoadControl delegate) {
    this.delegate = Objects.requireNonNull(delegate);
  }

  void setPreloadAllowed(boolean allowed) {
    preloadAllowed = allowed;
  }

  boolean isPreloadAllowed() {
    return preloadAllowed;
  }

  long preloadDenialGeneration() {
    return preloadDenialGeneration;
  }

  void setLiveRebufferTargetMs(long targetMs) {
    liveRebufferTargetUs = Math.max(0, targetMs) * 1000;
  }

  long liveRebufferTargetMs() {
    return liveRebufferTargetUs / 1000;
  }

  @Override
  public boolean shouldContinueLoading(Parameters parameters) {
    // DefaultPreloadManager uses this path, not shouldContinuePreloading().
    boolean background = PlayerId.PRELOAD.equals(parameters.playerId);
    boolean allowed = (!background || preloadAllowed)
        && delegate.shouldContinueLoading(parameters);
    // A denial lets DefaultPreloadManager reclaim another source's sample queues. It has no public
    // reclamation callback, so completed UI evidence must be invalidated conservatively.
    if (background && !allowed) preloadDenialGeneration++;
    return allowed;
  }

  @Override
  public boolean shouldContinuePreloading(
      PlayerId playerId, Timeline timeline, MediaPeriodId period, long bufferedDurationUs) {
    // ExoPlayer's own playlist-preloading path uses this overload.
    return preloadAllowed
        && delegate.shouldContinuePreloading(playerId, timeline, period, bufferedDurationUs);
  }

  @Override
  public void onPrepared(PlayerId playerId) {
    delegate.onPrepared(playerId);
  }

  @Override
  public void onPrepared() {
    delegate.onPrepared();
  }

  @Override
  public void onTracksSelected(
      Parameters parameters, TrackGroupArray groups, ExoTrackSelection[] selections) {
    delegate.onTracksSelected(parameters, groups, selections);
  }

  @Override
  public void onTracksSelected(
      PlayerId playerId,
      Timeline timeline,
      MediaPeriodId period,
      Renderer[] renderers,
      TrackGroupArray groups,
      ExoTrackSelection[] selections) {
    delegate.onTracksSelected(playerId, timeline, period, renderers, groups, selections);
  }

  @Override
  public void onTracksSelected(
      Timeline timeline,
      MediaPeriodId period,
      Renderer[] renderers,
      TrackGroupArray groups,
      ExoTrackSelection[] selections) {
    delegate.onTracksSelected(timeline, period, renderers, groups, selections);
  }

  @Override
  public void onTracksSelected(
      Renderer[] renderers, TrackGroupArray groups, ExoTrackSelection[] selections) {
    delegate.onTracksSelected(renderers, groups, selections);
  }

  @Override
  public void onStopped(PlayerId playerId) {
    delegate.onStopped(playerId);
  }

  @Override
  public void onStopped() {
    delegate.onStopped();
  }

  @Override
  public void onReleased(PlayerId playerId) {
    delegate.onReleased(playerId);
  }

  @Override
  public void onReleased() {
    delegate.onReleased();
  }

  @Override
  public Allocator getAllocator(PlayerId playerId) {
    return delegate.getAllocator(playerId);
  }

  @Override
  public long getBackBufferDurationUs(PlayerId playerId) {
    return delegate.getBackBufferDurationUs(playerId);
  }

  @Override
  public long getBackBufferDurationUs() {
    return delegate.getBackBufferDurationUs();
  }

  @Override
  public boolean retainBackBufferFromKeyframe(PlayerId playerId) {
    return delegate.retainBackBufferFromKeyframe(playerId);
  }

  @Override
  public boolean retainBackBufferFromKeyframe() {
    return delegate.retainBackBufferFromKeyframe();
  }

  @Override
  public boolean shouldContinueLoading(
      long playbackPositionUs, long bufferedDurationUs, float playbackSpeed) {
    return delegate.shouldContinueLoading(playbackPositionUs, bufferedDurationUs, playbackSpeed);
  }

  @Override
  public boolean shouldStartPlayback(Parameters parameters) {
    boolean ready = delegate.shouldStartPlayback(parameters);
    return ready && (!parameters.rebuffering || PlayerId.PRELOAD.equals(parameters.playerId)
        || parameters.bufferedDurationUs >= liveRebufferTargetUs);
  }

  @Override
  public boolean shouldStartPlayback(
      Timeline timeline,
      MediaPeriodId period,
      long bufferedDurationUs,
      float playbackSpeed,
      boolean rebuffering,
      long targetLiveOffsetUs) {
    boolean ready = delegate.shouldStartPlayback(
        timeline, period, bufferedDurationUs, playbackSpeed, rebuffering, targetLiveOffsetUs);
    return ready && (!rebuffering || bufferedDurationUs >= liveRebufferTargetUs);
  }

  @Override
  public boolean shouldStartPlayback(
      long bufferedDurationUs, float playbackSpeed, boolean rebuffering, long targetLiveOffsetUs) {
    boolean ready = delegate.shouldStartPlayback(
        bufferedDurationUs, playbackSpeed, rebuffering, targetLiveOffsetUs);
    return ready && (!rebuffering || bufferedDurationUs >= liveRebufferTargetUs);
  }
}
