package io.github.weizuo909.suixintheatre;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.*;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** A bound local service. One worker owns both the microphone and all native model handles. */
public class OfflineVoiceService extends Service {
  interface Listener {
    void state(String text);

    void result(String text);

    void error(String text);

    default void level(float amplitude) {}
  }

  interface Microphone extends AutoCloseable {
    void start();

    int read(short[] samples, int length);

    @Override
    void close();
  }

  public final class LocalBinder extends Binder {
    OfflineVoiceService service() {
      return OfflineVoiceService.this;
    }
  }

  private static final int SAMPLE_RATE = VoiceEngine.SAMPLE_RATE;
  private static final int MAX_SAMPLES = SAMPLE_RATE * VoiceEngine.MAX_SECONDS;
  private final LocalBinder binder = new LocalBinder();
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private final Handler main = new Handler(Looper.getMainLooper());
  private final AtomicLong generation = new AtomicLong();
  private volatile long finishGeneration = -1;
  private volatile boolean destroyed;
  private volatile Listener listener;
  private VoiceEngine engine;
  private volatile boolean ready, capturing;
  private final java.util.concurrent.atomic.AtomicBoolean warming =
      new java.util.concurrent.atomic.AtomicBoolean();

  boolean isReady() {
    return ready;
  }

  boolean isCapturing() {
    return capturing;
  }

  /** Prepares JNI/model resources only; never checks permission or opens the microphone. */
  void warmUp() {
    if (destroyed || ready || !warming.compareAndSet(false, true)) return;
    submit(
        () -> {
          try {
            if (!destroyed) ensureModel();
          } catch (Exception | LinkageError | OutOfMemoryError failure) {
            releaseModels();
          } finally {
            warming.set(false);
          }
        });
  }

  private void ensureModel() {
    if (ready) return;
    if (engine == null) engine = createEngine();
    engine.load();
    ready = true;
  }

  private void level(long id, float value) {
    main.post(
        () -> {
          Listener current = listener;
          if (active(id) && current != null) current.level(value);
        });
  }

  @Override
  public IBinder onBind(Intent intent) {
    return binder;
  }

  void start(Listener callback) {
    if (destroyed) return;
    long id = generation.incrementAndGet();
    listener = callback;
    submit(() -> run(id));
  }

  private void submit(Runnable task) {
    try {
      worker.execute(task);
    } catch (RejectedExecutionException ignored) {
      // A queued UI click after destruction cannot resurrect a voice session.
    }
  }

  private boolean active(long id) {
    return !destroyed && generation.get() == id;
  }

  private void state(long id, String text) {
    main.post(
        () -> {
          Listener current = listener;
          if (active(id) && current != null) current.state(text);
        });
  }

  private void complete(long id, String text, boolean failed) {
    main.post(
        () -> {
          if (!active(id)) return;
          Listener current = listener;
          listener = null;
          if (current == null) return;
          if (failed) current.error(text);
          else current.result(text);
        });
  }

  boolean microphonePermissionGranted() {
    return checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
        == android.content.pm.PackageManager.PERMISSION_GRANTED;
  }

  VoiceEngine createEngine() {
    return VoiceEngineFactory.create(getAssets());
  }

  Microphone createMicrophone() {
    return new AndroidMicrophone(this);
  }

  private void run(long id) {
    if (!active(id)) return;
    float[] samples = new float[MAX_SAMPLES];
    short[] chunk = new short[512];
    int used = 0;
    boolean heard = false;
    Microphone microphone = null;
    try {
      if (!microphonePermissionGranted()) throw new SecurityException("RECORD_AUDIO denied");
      if (!ready) state(id, "语音准备中…");
      ensureModel();
      if (!active(id)) return;
      if (finishGeneration == id) {
        complete(id, "录音尚未开始，请等待准备完成后重试", true);
        return;
      }
      engine.resetSpeech();
      microphone = createMicrophone();
      if (!active(id)) return;
      microphone.start();
      capturing = true;
      state(id, "麦克风已开启，等待声音");
      long started = SystemClock.elapsedRealtime(), lastLevel = -100;
      while (active(id)
          && finishGeneration != id
          && used < samples.length
          && SystemClock.elapsedRealtime() - started < 12000) {
        int count = microphone.read(chunk, Math.min(chunk.length, samples.length - used));
        if (!active(id) || finishGeneration == id) break;
        if (count < 0) throw new IllegalStateException("录音被中断，请重试");
        if (count == 0) {
          if (used == 0 && SystemClock.elapsedRealtime() - started >= 3000) {
            complete(id, "未收到麦克风输入，请检查电视是否允许此应用使用遥控器话筒", true);
            return;
          }
          Thread.sleep(12);
          continue;
        }
        float[] frame = new float[count];
        try {
          for (int i = 0; i < count; i++) {
            frame[i] = chunk[i] / 32768f;
            samples[used++] = frame[i];
          }
          boolean nowHeard = engine.acceptSpeech(frame);
          if (!heard && nowHeard) state(id, "已收到声音");
          heard |= nowHeard;
          long now = SystemClock.elapsedRealtime();
          if (now - lastLevel >= 80) {
            double energy = 0;
            for (float sample : frame) energy += sample * sample;
            level(id, Math.min(1f, (float) Math.sqrt(energy / count) * 5f));
            lastLevel = now;
          }
        } finally {
          Arrays.fill(frame, 0);
          Arrays.fill(chunk, (short) 0);
        }
        if (heard && engine.speechEnded()) break;
      }
      microphone.close();
      microphone = null;
      capturing = false;
      if (!active(id)) return;
      if (used == 0) {
        complete(id, "未收到麦克风输入，请检查电视的录音输入", true);
        return;
      }
      if (!heard || used < 1600) {
        complete(id, "没有听到清晰语音，请靠近麦克风再试", true);
        return;
      }
      state(id, "正在设备内识别…");
      String text = engine.decode(Arrays.copyOf(samples, used));
      if (!active(id)) return;
      complete(id, text.isEmpty() ? "未识别出清晰语音，请重新说一次" : text, text.isEmpty());
    } catch (SecurityException denied) {
      complete(id, "没有麦克风权限，可改用文字搜索", true);
    } catch (OutOfMemoryError exhausted) {
      releaseModels();
      complete(id, "设备可用内存不足，无法加载离线模型", true);
    } catch (Exception | LinkageError failure) {
      // Drop partial native initialization so the next attempt can recover cleanly.
      releaseModels();
      complete(
          id,
          "离线语音暂不可用："
              + (failure.getMessage() == null
                  ? failure.getClass().getSimpleName()
                  : failure.getMessage()),
          true);
    } finally {
      Arrays.fill(samples, 0);
      Arrays.fill(chunk, (short) 0);
      if (microphone != null) microphone.close();
      capturing = false;
    }
  }

  void finishRecording() {
    finishGeneration = generation.get();
  }

  void cancel() {
    generation.incrementAndGet();
    listener = null;
    // read() is nonblocking. The worker closes the microphone on its next iteration;
    // neither AudioRecord.release nor JNI release races an active read or inference.
  }

  private void releaseModels() {
    ready = false;
    VoiceEngine previous = engine;
    engine = null;
    if (previous != null) previous.close();
  }

  @Override
  public boolean onUnbind(Intent intent) {
    cancel();
    return false;
  }

  @Override
  public void onTrimMemory(int level) {
    super.onTrimMemory(level);
    if (level >= TRIM_MEMORY_RUNNING_LOW) {
      Listener current = listener;
      cancel();
      if (current != null) current.error("设备内存紧张，语音已停止，可稍后重试");
      submit(this::releaseModels);
    }
  }

  @Override
  public void onDestroy() {
    destroyed = true;
    cancel();
    submit(this::releaseModels);
    worker.shutdown();
    super.onDestroy();
  }

  private static final class AndroidMicrophone implements Microphone {
    private AudioRecord record;

    AndroidMicrophone(Context context) {
      if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
          != android.content.pm.PackageManager.PERMISSION_GRANTED) {
        throw new SecurityException("RECORD_AUDIO denied");
      }
      int minimum =
          AudioRecord.getMinBufferSize(
              SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
      if (minimum <= 0) throw new IllegalStateException("设备不支持 16 kHz 麦克风输入");
      record =
          new AudioRecord(
              MediaRecorder.AudioSource.VOICE_RECOGNITION,
              SAMPLE_RATE,
              AudioFormat.CHANNEL_IN_MONO,
              AudioFormat.ENCODING_PCM_16BIT,
              Math.max(minimum * 2, 8192));
      if (record.getState() != AudioRecord.STATE_INITIALIZED) {
        close();
        throw new IllegalStateException("麦克风不可用；部分电视遥控器不提供录音输入");
      }
    }

    @Override
    public void start() {
      record.startRecording();
      if (record.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
        throw new IllegalStateException("无法开始录音，请检查麦克风占用");
      }
      android.media.AudioDeviceInfo device = record.getRoutedDevice();
      android.util.Log.i("TheatreVoice", "AudioRecord started; input="
          + (device == null ? "unreported" : device.getType() + ":" + device.getProductName()));
    }

    @Override
    public int read(short[] samples, int length) {
      return record.read(samples, 0, length, AudioRecord.READ_NON_BLOCKING);
    }

    @Override
    public void close() {
      AudioRecord previous = record;
      record = null;
      if (previous == null) return;
      try {
        if (previous.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) previous.stop();
      } catch (IllegalStateException ignored) {
      } finally {
        previous.release();
      }
    }
  }
}
