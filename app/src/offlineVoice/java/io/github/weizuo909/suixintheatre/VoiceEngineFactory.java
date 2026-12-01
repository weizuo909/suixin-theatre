package io.github.weizuo909.suixintheatre;

import android.content.res.AssetManager;

final class VoiceEngineFactory {
  private VoiceEngineFactory() {}

  static VoiceEngine create(AssetManager assets) {
    return new OfflineVoiceEngine(assets);
  }
}
