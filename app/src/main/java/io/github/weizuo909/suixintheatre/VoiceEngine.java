package io.github.weizuo909.suixintheatre;

/** Worker-thread contract shared by microphone capture and deterministic model validation. */
interface VoiceEngine extends AutoCloseable {
  int SAMPLE_RATE = 16000;
  int MAX_SECONDS = 12;
  void load();

  void resetSpeech();

  boolean acceptSpeech(float[] samples);

  boolean speechEnded();

  String decode(float[] samples);

  @Override
  void close();
}
