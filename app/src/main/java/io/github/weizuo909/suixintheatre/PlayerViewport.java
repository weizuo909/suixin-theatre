package io.github.weizuo909.suixintheatre;

import androidx.media3.ui.AspectRatioFrameLayout;

/** Selects an undistorted video fit. Automatic mode fills close aspect ratios only. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class PlayerViewport {
  private PlayerViewport() {}

  static int resizeMode(
      String choice, boolean tv, int viewportWidth, int viewportHeight, int videoWidth, int videoHeight) {
    if ("等比填充".equals(choice)) return AspectRatioFrameLayout.RESIZE_MODE_ZOOM;
    if ("原始比例".equals(choice) || tv || viewportWidth <= 0 || viewportHeight <= 0
        || videoWidth <= 0 || videoHeight <= 0) return AspectRatioFrameLayout.RESIZE_MODE_FIT;
    float viewport = viewportWidth / (float) viewportHeight;
    float source = videoWidth / (float) videoHeight;
    float crop = Math.max(viewport / source, source / viewport);
    return crop <= 1.4f
        ? AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        : AspectRatioFrameLayout.RESIZE_MODE_FIT;
  }
}
