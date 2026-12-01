package io.github.weizuo909.suixintheatre;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

/** Exercises the production service scheduler with controllable capture/inference dependencies. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
@LooperMode(LooperMode.Mode.PAUSED)
public class OfflineVoiceServiceTest {
  private ServiceController<TestService> lifecycle;
  private TestService service;

  @Before
  public void create() {
    lifecycle = Robolectric.buildService(TestService.class).create();
    service = lifecycle.get();
  }

  @After
  public void destroy() throws Exception {
    service.fake.loadBlock.countDown();
    service.fake.decodeBlock.countDown();
    lifecycle.destroy();
    if (service.fake.loads.get() > 0) await(() -> service.fake.closed.get() > 0);
    shadowOf(Looper.getMainLooper()).idle();
  }

  @Test
  public void cancellationDuringLoadNeverStartsMicrophoneOrDeliversOldCallbacks() throws Exception {
    service.fake.blockLoad = true;
    Result result = new Result();
    service.start(result);
    await(() -> service.fake.loads.get() == 1);
    int statesBeforeCancel = result.states.get();
    service.cancel();
    service.fake.loadBlock.countDown();
    await(() -> service.fake.loadCompleted);
    shadowOf(Looper.getMainLooper()).idle();
    assertEquals(0, service.microphones.get());
    assertEquals(0, result.terminals.get());
    assertEquals(statesBeforeCancel, result.states.get());
  }

  @Test
  public void manualFinishClosesCaptureOnOwnerThreadBeforeInference() throws Exception {
    service.waitForManualFinish = true;
    Result result = new Result();
    service.start(result);
    await(() -> service.fake.frames.get() >= 4);
    service.finishRecording();
    await(() -> result.terminals.get() == 1);
    assertEquals("流浪地球", result.text);
    assertTrue(service.last.closed);
    assertSame(service.last.owner, service.last.closedBy);
    assertTrue(service.fake.captureClosedWhenDecoded);
    assertTrue(service.fake.decodedSamples >= 1600);
  }

  @Test
  public void rapidRestartSuppressesCompletedOldInferenceAndSerializesMicrophones()
      throws Exception {
    service.fake.blockFirstDecode = true;
    Result old = new Result(), latest = new Result();
    service.start(old);
    await(() -> service.fake.decodes.get() == 1);
    service.start(latest);
    service.fake.decodeBlock.countDown();
    await(() -> latest.terminals.get() == 1);
    assertEquals(0, old.terminals.get());
    assertEquals("流浪地球", latest.text);
    assertEquals(2, service.microphones.get());
    assertEquals(1, service.maxOpen.get());
    assertEquals(0, service.open.get());
  }

  @Test
  public void partialModelFailureIsReleasedAndNextAttemptRecovers() throws Exception {
    service.fake.failLoads.set(1);
    Result failed = new Result(), recovered = new Result();
    service.start(failed);
    await(() -> failed.terminals.get() == 1);
    assertTrue(failed.error.contains("model fixture failure"));
    assertEquals(1, service.fake.closed.get());
    service.start(recovered);
    await(() -> recovered.terminals.get() == 1);
    assertEquals("流浪地球", recovered.text);
    assertEquals(2, service.fake.loads.get());
  }

  @Test
  public void permissionDenialReturnsActionableErrorWithoutStartingCapture() throws Exception {
    service.permissionGranted = false;
    Result result = new Result();
    service.start(result);
    await(() -> result.terminals.get() == 1);
    assertTrue(result.error.contains("麦克风权限"));
    assertEquals(0, service.open.get());
    assertEquals(0, service.fake.loads.get());
  }

  @Test
  public void silenceHasBoundedCaptureAndNeverInvokesRecognition() throws Exception {
    service.fake.silence = true;
    Result result = new Result();
    service.start(result);
    await(() -> result.terminals.get() == 1);
    assertTrue(result.error.contains("没有听到"));
    assertEquals(0, service.fake.decodes.get());
    assertEquals(16000 * 12, service.last.totalRead);
    assertTrue(service.last.closed);
  }

  @Test
  public void noAudioInputIsDistinctFromSpeechSilence() throws Exception {
    service.noPcm = true;
    Result result = new Result();
    service.start(result);
    await(() -> service.last != null && service.last.readCalls > 0);
    shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(4));
    await(() -> result.terminals.get() == 1);
    assertTrue(result.error.contains("未收到麦克风输入"));
    assertEquals(0, service.fake.decodes.get());
    assertEquals(0, result.levels.get());
    assertTrue(service.last.closed);
    assertEquals(0, service.open.get());
  }

  @Test
  public void microphoneStartupFailureClosesCaptureAndDoesNotDecode() throws Exception {
    service.failMicrophoneStart = true;
    Result result = new Result();
    service.start(result);
    await(() -> result.terminals.get() == 1);
    assertTrue(result.error.contains("microphone startup fixture"));
    assertEquals(0, service.fake.decodes.get());
    assertEquals(0, service.open.get());
    assertTrue(service.last.closed);
  }

  @Test
  public void finishWhileModelLoadsDoesNotLeaveUiWaitingForever() throws Exception {
    service.fake.blockLoad = true;
    Result result = new Result();
    service.start(result);
    await(() -> service.fake.loads.get() == 1);
    service.finishRecording();
    service.fake.loadBlock.countDown();
    await(() -> result.terminals.get() == 1);
    assertTrue(result.error.contains("录音尚未开始"));
    assertEquals(0, service.microphones.get());
  }

  @Test
  public void memoryPressureCancelsCaptureAndReleasesNativeModel() throws Exception {
    service.waitForManualFinish = true;
    Result result = new Result();
    service.start(result);
    await(() -> service.fake.frames.get() >= 4);
    service.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW);
    await(() -> service.fake.closed.get() > 0);
    assertEquals(1, result.terminals.get());
    assertTrue(result.error.contains("内存紧张"));
    assertEquals(0, service.fake.decodes.get());
    assertTrue(service.last.closed);
  }

  @Test
  public void startupWarmupDoesNotRequestMicrophoneAndReusesModelAcrossSearches() throws Exception {
    service.permissionGranted = false;
    service.warmUp();
    service.warmUp();
    await(service::isReady);
    assertEquals(1, service.fake.loads.get());
    assertEquals(0, service.microphones.get());
    service.permissionGranted = true;
    Result first = new Result();
    service.start(first);
    await(() -> first.terminals.get() == 1);
    service.cancel();
    assertTrue(service.isReady());
    assertFalse(service.isCapturing());
    Result next = new Result();
    service.start(next);
    await(() -> next.terminals.get() == 1);
    assertEquals(1, service.fake.loads.get());
    assertEquals("流浪地球", next.text);
    assertEquals(0, service.fake.closed.get());
  }

  @Test
  public void clickDuringWarmupSharesOneLoadAndCancelRetainsReadyModel() throws Exception {
    service.fake.blockLoad = true;
    service.warmUp();
    await(() -> service.fake.loads.get() == 1);
    Result result = new Result();
    service.start(result);
    service.cancel();
    service.fake.loadBlock.countDown();
    await(service::isReady);
    assertEquals(0, service.microphones.get());
    assertEquals(0, result.terminals.get());
    assertEquals(1, service.fake.loads.get());
  }

  @Test
  public void waveLevelComesFromPcmAndStopsAfterCancel() throws Exception {
    service.waitForManualFinish = true;
    Result result = new Result();
    service.start(result);
    await(() -> result.levels.get() > 0);
    assertEquals(.625f, result.amplitude, .001f);
    service.cancel();
    int count = result.levels.get();
    await(() -> service.last.closed);
    assertEquals(count, result.levels.get());
    assertFalse(service.isCapturing());
  }

  static void await(BooleanSupplier ready) throws Exception {
    long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    while (System.nanoTime() < until) {
      shadowOf(Looper.getMainLooper()).idle();
      if (ready.getAsBoolean()) return;
      Thread.sleep(5);
    }
    fail("Timed out awaiting voice service state");
  }

  public static class TestService extends OfflineVoiceService {
    final FakeEngine fake = new FakeEngine(this);
    final AtomicInteger microphones = new AtomicInteger(),
        open = new AtomicInteger(),
        maxOpen = new AtomicInteger();
    volatile FakeMicrophone last;
    volatile boolean waitForManualFinish, denyMicrophone, noPcm, failMicrophoneStart;
    volatile boolean permissionGranted = true;

    @Override
    boolean microphonePermissionGranted() {
      return permissionGranted;
    }

    @Override
    VoiceEngine createEngine() {
      return fake;
    }

    @Override
    Microphone createMicrophone() {
      if (denyMicrophone) throw new SecurityException("denied");
      microphones.incrementAndGet();
      last = new FakeMicrophone(this);
      return last;
    }
  }

  static class FakeMicrophone implements OfflineVoiceService.Microphone {
    final TestService service;
    final Thread owner = Thread.currentThread();
    volatile Thread closedBy;
    volatile boolean closed;
    volatile int totalRead;
    volatile int readCalls;

    FakeMicrophone(TestService service) {
      this.service = service;
    }

    @Override
    public void start() {
      int count = service.open.incrementAndGet();
      service.maxOpen.updateAndGet(previous -> Math.max(previous, count));
      if (service.failMicrophoneStart) throw new IllegalStateException("microphone startup fixture");
    }

    @Override
    public int read(short[] samples, int length) {
      assertSame(owner, Thread.currentThread());
      readCalls++;
      if (service.noPcm) return 0;
      if (service.waitForManualFinish && totalRead >= 2048) return 0;
      Arrays.fill(samples, 0, length, (short) 4096);
      totalRead += length;
      return length;
    }

    @Override
    public void close() {
      if (!closed) service.open.decrementAndGet();
      closedBy = Thread.currentThread();
      closed = true;
    }
  }

  static class FakeEngine implements VoiceEngine {
    final TestService service;
    final AtomicInteger loads = new AtomicInteger(),
        frames = new AtomicInteger(),
        decodes = new AtomicInteger(),
        closed = new AtomicInteger(),
        failLoads = new AtomicInteger();
    final CountDownLatch loadBlock = new CountDownLatch(1), decodeBlock = new CountDownLatch(1);
    volatile boolean blockLoad, blockFirstDecode, loadCompleted, silence, captureClosedWhenDecoded;
    volatile int decodedSamples;

    FakeEngine(TestService service) {
      this.service = service;
    }

    @Override
    public void load() {
      loads.incrementAndGet();
      if (blockLoad) waitFor(loadBlock);
      if (failLoads.getAndUpdate(value -> Math.max(0, value - 1)) > 0) {
        throw new IllegalStateException("model fixture failure");
      }
      loadCompleted = true;
    }

    @Override
    public void resetSpeech() {
      frames.set(0);
    }

    @Override
    public boolean acceptSpeech(float[] samples) {
      frames.incrementAndGet();
      return !silence;
    }

    @Override
    public boolean speechEnded() {
      return !silence && !service.waitForManualFinish && frames.get() >= 4;
    }

    @Override
    public String decode(float[] samples) {
      int number = decodes.incrementAndGet();
      captureClosedWhenDecoded = service.last.closed;
      decodedSamples = samples.length;
      if (blockFirstDecode && number == 1) waitFor(decodeBlock);
      Arrays.fill(samples, 0);
      return "流浪地球";
    }

    @Override
    public void close() {
      closed.incrementAndGet();
    }

    private static void waitFor(CountDownLatch latch) {
      try {
        if (!latch.await(5, TimeUnit.SECONDS))
          throw new IllegalStateException("Fixture latch timed out");
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException(e);
      }
    }
  }

  static class Result implements OfflineVoiceService.Listener {
    final AtomicInteger states = new AtomicInteger(), terminals = new AtomicInteger();
    volatile String text = "", error = "";
    final AtomicInteger levels = new AtomicInteger();
    volatile float amplitude;

    @Override
    public void level(float value) {
      amplitude = value;
      levels.incrementAndGet();
    }

    @Override
    public void state(String message) {
      states.incrementAndGet();
    }

    @Override
    public void result(String value) {
      text = value;
      terminals.incrementAndGet();
    }

    @Override
    public void error(String value) {
      error = value;
      terminals.incrementAndGet();
    }
  }
}
