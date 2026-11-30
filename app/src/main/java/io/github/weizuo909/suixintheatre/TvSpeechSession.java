package io.github.weizuo909.suixintheatre;

import android.content.Context;
import android.content.Intent;
import android.os.*;
import android.speech.*;
import java.util.*;

/** One bounded system recognition session; its engine is released before delivering a result. */
final class TvSpeechSession implements RecognitionListener {
  interface Callback {
    void state(String state);
    void level(float amplitude);
    void result(List<String> candidates);
    void error(String message, boolean startupFailure);
  }

  interface Engine {
    void start(Intent request, RecognitionListener listener);
    void close();
  }

  static TvSpeechSession create(Context context, Intent request, Callback callback) {
    if (!SpeechRecognizer.isRecognitionAvailable(context)) return null;
    SpeechRecognizer recognizer = SpeechRecognizer.createSpeechRecognizer(context);
    return new TvSpeechSession(new Engine() {
      public void start(Intent intent, RecognitionListener listener) {
        recognizer.setRecognitionListener(listener);
        recognizer.startListening(intent);
      }
      public void close() {
        try { recognizer.cancel(); } finally { recognizer.destroy(); }
      }
    }, request, callback);
  }

  private final Engine engine;
  private final Intent request;
  private final Callback callback;
  private final Handler main = new Handler(Looper.getMainLooper());
  private boolean active = true, ready;
  private final Runnable startupTimeout = () -> fail("系统语音未能开启麦克风", true);
  private final Runnable sessionTimeout = () -> fail("语音等待超时，请重试", false);

  TvSpeechSession(Engine engine, Intent request, Callback callback) {
    this.engine = engine;
    this.request = request;
    this.callback = callback;
  }

  void start() {
    if (!active) return;
    main.postDelayed(startupTimeout, 8000);
    try { engine.start(request, this); }
    catch (SecurityException denied) { fail("系统语音没有录音权限", false); }
    catch (RuntimeException failure) {
      android.util.Log.w("TheatreVoice", "RecognitionService startup failed", failure);
      fail("系统识别服务启动失败", true);
    }
  }

  void cancel() {
    if (!active) return;
    active = false;
    main.removeCallbacksAndMessages(null);
    try { engine.close(); }
    catch (RuntimeException failure) { android.util.Log.w("TheatreVoice", "Speech cleanup failed", failure); }
  }

  private void fail(String message, boolean startup) {
    if (!active) return;
    cancel();
    callback.error(message, startup);
  }

  public void onReadyForSpeech(Bundle params) {
    if (!active) return;
    ready = true;
    main.removeCallbacks(startupTimeout);
    main.postDelayed(sessionTimeout, 20000);
    callback.state("正在聆听");
  }
  public void onBeginningOfSpeech() { if (active) callback.state("已收到声音"); }
  public void onRmsChanged(float rms) {
    if (active) callback.level(Math.max(0, Math.min(1, (rms + 2) / 12f)));
  }
  public void onEndOfSpeech() { if (active) callback.state("正在识别"); }
  public void onResults(Bundle results) {
    if (!active) return;
    List<String> candidates = TvSpeechSearch.results(results);
    if (candidates.isEmpty()) { fail("未识别出清晰语音，请重试", false); return; }
    cancel();
    callback.result(candidates);
  }
  public void onError(int error) {
    String message = error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "没有麦克风权限"
        : error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            ? "没有听到清晰语音，请重试"
        : error == SpeechRecognizer.ERROR_AUDIO ? "系统录音输入不可用"
        : "系统语音暂不可用（" + error + "）";
    boolean startup = !ready && error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
        && error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT;
    fail(message, startup);
  }
  public void onBufferReceived(byte[] buffer) {}
  public void onPartialResults(Bundle partial) {}
  public void onEvent(int event, Bundle params) {}
}
