package io.github.weizuo909.suixintheatre;

import android.content.res.AssetManager;

final class VoiceEngineFactory {
  private VoiceEngineFactory() {}

  static VoiceEngine create(AssetManager assets) {
    throw new IllegalStateException("当前构建使用系统语音识别");
  }
}
