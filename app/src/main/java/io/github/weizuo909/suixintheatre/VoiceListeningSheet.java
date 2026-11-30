package io.github.weizuo909.suixintheatre;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

/** Compact voice sheet with two-sided outward waves and real capture amplitude. */
final class VoiceListeningSheet extends Dialog {
  enum State {
    LOADING,
    LISTENING,
    DECODING,
    ERROR
  }

  private final TheatreUi ui;
  private final Activity owner;
  private final Runnable onClosed;
  private final boolean channelSearch;
  private final ViewTreeObserver.OnGlobalLayoutListener sizeListener = this::updateWindowSize;
  private ViewTreeObserver observedLayout;
  final ScrollView viewport;
  final FrameLayout panel;
  static final int PANEL_HEIGHT = 280;
  final VoiceWaveView waves;
  final ProgressBar busy;
  final FrameLayout microphoneWrapper;
  final TextView title, description, cancelButton;
  private State state = State.LOADING;
  private boolean closed, closeNotified, windowFocused = true;

  VoiceListeningSheet(Activity activity, TheatreUi ui, Runnable onClosed) {
    this(activity, ui, onClosed, false);
  }

  VoiceListeningSheet(Activity activity, TheatreUi ui, Runnable onClosed, boolean channelSearch) {
    super(activity);
    this.ui = ui;
    this.owner = activity;
    this.onClosed = onClosed;
    this.channelSearch = channelSearch;
    requestWindowFeature(Window.FEATURE_NO_TITLE);
    setCancelable(true);
    setCanceledOnTouchOutside(true);

    panel = new FrameLayout(activity);
    panel.setBackground(ui.background(ui.PANEL, 20, 0));
    panel.setClipChildren(false);
    panel.setClipToPadding(false);
    panel.setContentDescription("语音搜索");
    panel.setMinimumHeight(ui.dp(PANEL_HEIGHT));

    View handle = new View(activity);
    handle.setBackground(ui.background(0xff40536c, 2, 0));
    place(handle, 30, 4, 12);
    title = label(19, true);
    title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    place(title, FrameLayout.LayoutParams.MATCH_PARENT, 28, 34);
    description = label(13, false);
    description.setTextColor(ui.MUTED);
    description.setMaxLines(2);
    description.setEllipsize(TextUtils.TruncateAt.END);
    place(description, FrameLayout.LayoutParams.MATCH_PARENT, 36, 63);
    description.setPadding(ui.dp(20), 0, ui.dp(20), 0);

    waves = new VoiceWaveView(activity);
    place(waves, FrameLayout.LayoutParams.MATCH_PARENT, 84, 100);
    microphoneWrapper = new FrameLayout(activity);
    microphoneWrapper.setBackground(ui.background(0xff2467cf, 29, 0xff5aa4ff));
    ImageView microphone = ui.icon("db547.svg", 27);
    microphone.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    microphoneWrapper.addView(
        microphone, new FrameLayout.LayoutParams(ui.dp(21), ui.dp(27), Gravity.CENTER));
    place(microphoneWrapper, 58, 58, 113);
    busy = new ProgressBar(activity);
    busy.setIndeterminate(true);
    busy.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xff82b9ff));
    busy.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    place(busy, 72, 72, 106);

    cancelButton = label(16, false);
    cancelButton.setText("取消");
    cancelButton.setContentDescription("取消语音搜索");
    cancelButton.setFocusable(true);
    cancelButton.setClickable(true);
    StateListDrawable buttonBackground = new StateListDrawable();
    buttonBackground.addState(
        new int[] {android.R.attr.state_pressed}, ui.background(0xff315779, 24, ui.FOCUS));
    buttonBackground.addState(
        new int[] {android.R.attr.state_focused}, ui.background(0xff315779, 24, ui.FOCUS));
    buttonBackground.addState(new int[] {}, ui.background(0xff263b59, 24, 0xff4f7096));
    cancelButton.setBackground(buttonBackground);
    cancelButton.setOnClickListener(view -> cancel());
    place(cancelButton, 132, 44, 210);

    viewport = new ScrollView(activity);
    viewport.setFillViewport(false);
    viewport.setVerticalScrollBarEnabled(false);
    viewport.setBackground(ui.background(ui.PANEL, 20, 0));
    viewport.setClipToOutline(true);
    viewport.addView(panel, new ScrollView.LayoutParams(-1, ui.dp(PANEL_HEIGHT)));
    setContentView(viewport, new FrameLayout.LayoutParams(-1, -1));
    showState(State.LOADING);
  }

  private TextView label(float size, boolean bold) {
    TextView label = new TextView(getContext());
    label.setTextColor(Color.WHITE);
    label.setTextSize(TypedValue.COMPLEX_UNIT_SP, ui.sp(size));
    label.setIncludeFontPadding(false);
    label.setGravity(Gravity.CENTER);
    TheatreTypography.apply(label, bold);
    return label;
  }

  private void place(View view, int width, int height, int top) {
    FrameLayout.LayoutParams layout =
        new FrameLayout.LayoutParams(
            width < 0 ? width : ui.dp(width),
            ui.dp(height),
            Gravity.TOP | Gravity.CENTER_HORIZONTAL);
    layout.topMargin = ui.dp(top);
    panel.addView(view, layout);
  }

  @Override
  public void show() {
    closed = false;
    closeNotified = false;
    windowFocused = true;
    super.show();
    Window window = getWindow();
    if (window != null) {
      window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
      window.getDecorView().setPadding(0, 0, 0, 0);
      window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
      window.setDimAmount(.55f);
      window.setGravity(Gravity.BOTTOM);
      window.setSoftInputMode(
          WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
              | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
      window.setNavigationBarColor(ui.PANEL);
      updateWindowSize();
    }
    if (observedLayout == null) {
      observedLayout = owner.getWindow().getDecorView().getViewTreeObserver();
      observedLayout.addOnGlobalLayoutListener(sizeListener);
    }
    updatePulse();
    if (ui.tv) cancelButton.requestFocus();
  }

  private void updateWindowSize() {
    if (closed || !isShowing()) return;
    int available = owner.getResources().getDisplayMetrics().heightPixels;
    if (Build.VERSION.SDK_INT >= 30) {
      WindowMetrics metrics = owner.getWindowManager().getCurrentWindowMetrics();
      Insets bars =
          metrics
              .getWindowInsets()
              .getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
      available = Math.max(1, metrics.getBounds().height() - bars.top - bars.bottom);
    }
    View decor = owner.getWindow().getDecorView();
    Rect visible = new Rect();
    decor.getWindowVisibleDisplayFrame(visible);
    // This also reflects an IME still closing, older Android versions, and a split window.
    if (visible.height() > 0) available = Math.min(available, visible.height());
    if (decor.getHeight() > 0) available = Math.min(available, decor.getHeight());
    applyAvailableHeight(available);
  }

  /** Keep the design content intact; small windows scroll rather than crop the cancel control. */
  void applyAvailableHeight(int available) {
    if (closed) return;
    Window window = getWindow();
    if (window == null) return;
    int height = Math.min(ui.dp(PANEL_HEIGHT), Math.max(1, available));
    if (window.getAttributes().height != height
        || window.getAttributes().width != WindowManager.LayoutParams.MATCH_PARENT)
      window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, height);
    if (height == ui.dp(PANEL_HEIGHT)) viewport.scrollTo(0, 0);
  }

  void showState(State next) {
    if (closed) return;
    state = next;
    switch (next) {
      case LOADING:
        title.setText("语音准备中");
        description.setText("正在准备麦克风");
        break;
      case LISTENING:
        title.setText("正在聆听");
        description.setText(channelSearch ? "说出频道名称，例如中央十三台" : "说出片名，停顿后自动搜索");
        break;
      case DECODING:
        title.setText("正在识别");
        description.setText("正在识别，请稍候");
        break;
      case ERROR:
        title.setText("语音暂不可用");
        description.setText("请关闭后重试，或使用文字搜索");
        break;
    }
    updatePulse();
  }

  /** Adapter for the existing local service's real state callbacks. */
  void showServiceState(String message) {
    if (closed) return;
    if (message != null && (message.startsWith("正在聆听") || message.startsWith("麦克风已开启") || message.startsWith("已收到声音"))) {
      showState(State.LISTENING);
      if (!message.startsWith("正在聆听")) title.setText(message.split("，")[0]);
    } else if (message != null && (message.startsWith("正在设备内识别") || message.startsWith("正在识别"))) {
      showState(State.DECODING);
    } else {
      showState(State.LOADING);
      if (message != null && !message.isEmpty()) description.setText(message);
    }
  }

  void showError(String message) {
    if (closed) return;
    showState(State.ERROR);
    if (message != null && !message.isEmpty()) description.setText(message);
  }

  State state() {
    return state;
  }

  boolean isPulseRunning() {
    return waves.isAnimating();
  }

  void showPreparing(boolean ready) {
    if (closed) return;
    showState(State.LOADING);
    title.setText(ready ? "正在开启麦克风" : "语音准备中");
    description.setText(ready ? "请稍候" : "首次准备需要片刻，之后可直接说话");
  }

  void setAudioLevel(float value) {
    if (!closed && state == State.LISTENING && windowFocused) waves.setLevel(value);
  }

  private void updatePulse() {
    waves.setVisibility(state == State.LISTENING ? View.VISIBLE : View.GONE);
    waves.setActive(state == State.LISTENING && isShowing() && !closed && windowFocused);
    busy.setVisibility(
        isShowing()
                && !closed
                && windowFocused
                && (state == State.LOADING || state == State.DECODING)
            ? View.VISIBLE
            : View.GONE);
  }

  private void stopPulse() {
    waves.setActive(false);
    busy.setVisibility(View.GONE);
  }

  private void closeSession() {
    closed = true;
    if (observedLayout != null) {
      if (observedLayout.isAlive()) observedLayout.removeOnGlobalLayoutListener(sizeListener);
      observedLayout = null;
    }
    stopPulse();
    if (!closeNotified) {
      closeNotified = true;
      if (onClosed != null) onClosed.run();
    }
  }

  @Override
  public void dismiss() {
    closeSession();
    super.dismiss();
  }

  @Override
  public void cancel() {
    closeSession();
    super.cancel();
  }

  @Override
  protected void onStop() {
    closeSession();
    super.onStop();
  }

  @Override
  public void onWindowFocusChanged(boolean focused) {
    super.onWindowFocusChanged(focused);
    windowFocused = focused;
    if (focused) updatePulse();
    else stopPulse();
  }
}
