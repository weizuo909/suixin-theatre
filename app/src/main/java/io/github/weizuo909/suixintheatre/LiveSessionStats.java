package io.github.weizuo909.suixintheatre;

import java.util.Locale;

/** Small in-memory field report for one selected live channel; no media URL is retained. */
final class LiveSessionStats {
  long startedAtMs, firstFrameAtMs = -1, bufferingAtMs = -1, rebufferMs;
  long peakBufferedMs, refillTargetMs;
  int stalls, switches, errors, currentWidth, currentHeight, minimumWidth, minimumHeight;
  String lastError = "无";

  void start(long nowMs) {
    startedAtMs = nowMs;
    firstFrameAtMs = bufferingAtMs = -1;
    rebufferMs = 0;
    peakBufferedMs = refillTargetMs = 0;
    stalls = switches = errors = 0;
    currentWidth = currentHeight = minimumWidth = minimumHeight = 0;
    lastError = "无";
  }

  void firstFrame(long nowMs) {
    if (firstFrameAtMs < 0) firstFrameAtMs = nowMs;
  }

  void buffering(long nowMs) {
    if (firstFrameAtMs >= 0 && bufferingAtMs < 0) {
      bufferingAtMs = nowMs;
      stalls++;
    }
  }

  void ready(long nowMs) {
    if (bufferingAtMs >= 0) {
      rebufferMs += Math.max(0, nowMs - bufferingAtMs);
      bufferingAtMs = -1;
    }
  }

  void failed(String code, long nowMs) {
    ready(nowMs);
    errors++;
    lastError = code == null || code.isEmpty() ? "未知" : code;
  }

  void switched() { switches++; }

  void sampleBuffer(long bufferedMs) {
    peakBufferedMs = Math.max(peakBufferedMs, bufferedMs);
  }

  void refillTarget(long targetMs) {
    refillTargetMs = Math.max(0, targetMs);
  }

  void videoSize(int width, int height) {
    if (width <= 0 || height <= 0) return;
    currentWidth = width;
    currentHeight = height;
    if (minimumHeight == 0 || (long) width * height < (long) minimumWidth * minimumHeight) {
      minimumWidth = width;
      minimumHeight = height;
    }
  }

  String report(String channel, int routeIndex, int routeCount, long bufferedMs, long nowMs) {
    long elapsed = Math.max(0, nowMs - startedAtMs);
    long interrupted = rebufferMs + (bufferingAtMs < 0 ? 0 : Math.max(0, nowMs - bufferingAtMs));
    String current = currentHeight == 0 ? "尚未取得" : currentWidth + " × " + currentHeight;
    String minimum = minimumHeight == 0 ? "尚未取得" : minimumWidth + " × " + minimumHeight;
    String startup = firstFrameAtMs < 0 ? "尚未出画" : String.format(Locale.CHINA, "%.1f 秒", (firstFrameAtMs - startedAtMs) / 1000f);
    return channel + "\n"
        + String.format(Locale.CHINA, "本次观看：%d 分 %d 秒\n", elapsed / 60000, elapsed / 1000 % 60)
        + "首次出画：" + startup + "\n"
        + "当前线路：" + (routeIndex + 1) + " / " + routeCount + "；自动换线：" + switches + " 次\n"
        + "当前清晰度：" + current + "；本次最低：" + minimum + "\n"
        + String.format(Locale.CHINA, "播放中缓冲：%d 次 / %.1f 秒\n", stalls, interrupted / 1000f)
        + String.format(Locale.CHINA, "当前已缓冲：%.1f 秒\n", Math.max(0, bufferedMs) / 1000f)
        + String.format(Locale.CHINA, "缓冲目标：%.1f 秒；本次最高：%.1f 秒\n",
            refillTargetMs / 1000f, Math.max(peakBufferedMs, bufferedMs) / 1000f)
        + "线路错误：" + errors + " 次；最近：" + lastError;
  }
}
