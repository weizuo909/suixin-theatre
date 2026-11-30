package io.github.weizuo909.suixintheatre;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** Symmetric outward motion indicates listening; bar height follows real microphone RMS. */
final class VoiceWaveView extends View {
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private ValueAnimator animator;
  private float phase, level;

  VoiceWaveView(Context context) {
    super(context);
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
  }

  void setLevel(float value) {
    level = Math.max(0, Math.min(1, value));
    invalidate();
  }

  float level() {
    return level;
  }

  boolean isAnimating() {
    return animator != null && animator.isStarted();
  }

  void setActive(boolean active) {
    boolean enabled =
        android.os.Build.VERSION.SDK_INT >= 26
            ? ValueAnimator.areAnimatorsEnabled()
            : android.provider.Settings.Global.getFloat(
                    getContext().getContentResolver(),
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f)
                != 0f;
    if (!active || !enabled) {
      if (animator != null) animator.cancel();
      animator = null;
      phase = 0;
      level = 0;
      invalidate();
      return;
    }
    if (animator != null) return;
    animator = ValueAnimator.ofFloat(0, 1);
    animator.setDuration(1400);
    animator.setRepeatCount(ValueAnimator.INFINITE);
    animator.setInterpolator(new LinearInterpolator());
    animator.addUpdateListener(
        a -> {
          phase = (float) a.getAnimatedValue();
          invalidate();
        });
    animator.start();
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    float density = getResources().getDisplayMetrics().density;
    float center = getWidth() / 2f, mid = getHeight() / 2f;
    float start = 39 * density;
    float span = Math.max(0, center - start - 22 * density);
    int count = Math.max(3, Math.min(13, (int) (span / (8 * density))));
    for (int i = 0; i < count; i++) {
      float distance = (i + .5f) / count;
      float wave = .5f + .5f * (float) Math.cos((distance - phase) * Math.PI * 2);
      float height = (4 + (10 + level * 45) * wave * (1 - .4f * distance)) * density;
      height = Math.min(height, getHeight() - 8 * density);
      paint.setColor(i % 3 == 0 ? 0xff68d5ed : 0xff559bff);
      paint.setAlpha((int) (100 + 155 * wave));
      float x = start + distance * span, width = 3 * density;
      for (int side : new int[] {-1, 1}) {
        float left = center + side * x - width / 2;
        canvas.drawRoundRect(
            left, mid - height / 2, left + width, mid + height / 2, width / 2, width / 2, paint);
      }
    }
  }

  @Override
  protected void onDetachedFromWindow() {
    setActive(false);
    super.onDetachedFromWindow();
  }
}
