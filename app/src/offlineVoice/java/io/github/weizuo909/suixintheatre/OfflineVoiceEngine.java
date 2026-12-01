package io.github.weizuo909.suixintheatre;

import android.content.res.AssetManager;
import android.os.SystemClock;
import com.k2fsa.sherpa.onnx.*;
import java.util.Arrays;

/**
 * Owns all native handles for bundled SenseVoice and Silero. Call only on one worker thread. The
 * same assets and inference path are used by microphone search and native device tests.
 */
final class OfflineVoiceEngine implements VoiceEngine {
  private final AssetManager assets;
  private OfflineRecognizer recognizer;
  private Vad vad;
  private long coldLoadMs;
  private long lastDecodeMs;

  OfflineVoiceEngine(AssetManager assets) {
    this.assets = assets;
  }

  @Override
  public void load() {
    if (recognizer != null && vad != null) return;
    close();
    long started = SystemClock.elapsedRealtime();
    try {
      OfflineSenseVoiceModelConfig sense = new OfflineSenseVoiceModelConfig();
      sense.setModel("voice/model.int8.onnx");
      sense.setLanguage("zh");
      sense.setUseInverseTextNormalization(true);
      OfflineModelConfig model = new OfflineModelConfig();
      model.setSenseVoice(sense);
      model.setTokens("voice/tokens.txt");
      model.setProvider("cpu");
      model.setNumThreads(Math.max(1, Math.min(2, Runtime.getRuntime().availableProcessors())));
      OfflineRecognizerConfig config = new OfflineRecognizerConfig();
      config.setModelConfig(model);
      recognizer = new OfflineRecognizer(assets, config);

      SileroVadModelConfig silero = new SileroVadModelConfig();
      silero.setModel("voice/silero_vad.onnx");
      silero.setMinSilenceDuration(.7f);
      silero.setMinSpeechDuration(.15f);
      silero.setMaxSpeechDuration(MAX_SECONDS);
      VadModelConfig vadConfig = new VadModelConfig();
      vadConfig.setSileroVadModelConfig(silero);
      vadConfig.setSampleRate(SAMPLE_RATE);
      vadConfig.setNumThreads(1);
      vad = new Vad(assets, vadConfig);
      coldLoadMs = SystemClock.elapsedRealtime() - started;
    } catch (RuntimeException | Error failure) {
      // A recognizer without a successfully initialized VAD is never considered loaded.
      close();
      throw failure;
    }
  }

  @Override
  public void resetSpeech() {
    requireLoaded();
    vad.reset();
  }

  @Override
  public boolean acceptSpeech(float[] samples) {
    requireLoaded();
    vad.acceptWaveform(samples);
    return vad.isSpeechDetected() || !vad.empty();
  }

  @Override
  public boolean speechEnded() {
    requireLoaded();
    return !vad.empty();
  }

  @Override
  public String decode(float[] samples) {
    requireLoaded();
    OfflineStream stream = null;
    long started = SystemClock.elapsedRealtime();
    try {
      stream = recognizer.createStream();
      stream.acceptWaveform(samples, SAMPLE_RATE);
      recognizer.decode(stream);
      return recognizer.getResult(stream).getText().replaceAll("<\\|[^>]+\\|>", "").trim();
    } finally {
      lastDecodeMs = SystemClock.elapsedRealtime() - started;
      try {
        if (stream != null) stream.release();
      } finally {
        Arrays.fill(samples, 0);
      }
    }
  }

  long coldLoadMs() {
    return coldLoadMs;
  }

  long lastDecodeMs() {
    return lastDecodeMs;
  }

  private void requireLoaded() {
    if (recognizer == null || vad == null) {
      throw new IllegalStateException("离线语音模型尚未加载");
    }
  }

  @Override
  public void close() {
    Vad previousVad = vad;
    OfflineRecognizer previousRecognizer = recognizer;
    vad = null;
    recognizer = null;
    try {
      if (previousVad != null) previousVad.release();
    } finally {
      if (previousRecognizer != null) previousRecognizer.release();
    }
  }
}
