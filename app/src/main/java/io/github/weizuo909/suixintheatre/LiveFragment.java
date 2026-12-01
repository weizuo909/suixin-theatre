package io.github.weizuo909.suixintheatre;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.annotation.*;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.*;
import java.util.*;

/** The channel browser changes only views; playback remains owned by the retained model. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class LiveFragment extends Fragment {
  TheatreActivity host;
  TheatreUi ui;
  LinearLayout root, groups, channelsPanel;
  FrameLayout video;
  RecyclerView channels;
  ChannelAdapter adapter;
  TextView current, status, soundLabel, trackLabel, liveBadge;
  LinearLayout phoneControls;
  String lastChannelState = "";
  static final String[] PHONE_GROUPS = {"全部", "央视", "卫视", "地方", "新闻", "体育", "少儿"};
  String group = "央视";
  boolean browsing = true;
  // ---- Live-only ink/surface rules; TheatreUi globals stay untouched for other pages. ----
  /** Player overlays sit on arbitrary video frames, so ink and scrim are theme-independent. */
  static final int OVERLAY_INK = 0xffffffff;
  /** 70% black: white 10-11sp text composited over a pure-white frame stays ~8.6:1. */
  static final int OVERLAY_SCRIM = 0xb3000000;
  static final int OVERLAY_SCRIM_FOCUSED = 0xe6000000;
  /** The only ink allowed on ui.BLUE-family fills. */
  static final int ON_BLUE_INK = 0xffffffff;

  private static final int FOCUSED = android.R.attr.state_focused;
  private static final int PRESSED = android.R.attr.state_pressed;
  private static final int SELECTED = android.R.attr.state_selected;
  private static final int ENABLED = android.R.attr.state_enabled;

  private GradientDrawable liveSurface(int fill, float radius, int stroke, float strokeDp) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(fill);
    d.setCornerRadius(ui.dp(radius));
    if (stroke != 0 && strokeDp > 0) d.setStroke(Math.max(1, ui.dp(strokeDp)), stroke);
    return d;
  }

  /** Darkens a theme token instead of introducing a parallel palette. */
  static int shade(int color, float factor) {
    return Color.argb(
        Color.alpha(color),
        Math.round(Color.red(color) * factor),
        Math.round(Color.green(color) * factor),
        Math.round(Color.blue(color) * factor));
  }

  /** Phone controls: PANEL at rest, FOCUS_PANEL pressed/focused; focus is the only 2dp ring. */
  StateListDrawable phoneControlSurface(int restStroke) {
    StateListDrawable d = new StateListDrawable();
    d.addState(new int[] {FOCUSED}, liveSurface(ui.FOCUS_PANEL, 6, ui.FOCUS, 2));
    d.addState(new int[] {PRESSED}, liveSurface(ui.FOCUS_PANEL, 6, ui.FOCUS, 1));
    d.addState(new int[] {}, liveSurface(ui.PANEL, 6, restStroke, 1));
    return d;
  }

  /** Invariant: SELECTED <=> BLUE-family fill <=> white ink. Order mirrors phoneChipInk(). */
  StateListDrawable phoneChipSurface() {
    int pressedBlue = shade(ui.BLUE, 0.82f);
    StateListDrawable d = new StateListDrawable();
    d.addState(new int[] {SELECTED, FOCUSED}, liveSurface(ui.BLUE, 15, ui.TEXT, 2));
    d.addState(new int[] {SELECTED, PRESSED}, liveSurface(pressedBlue, 15, 0, 0));
    d.addState(new int[] {SELECTED}, liveSurface(ui.BLUE, 15, 0, 0));
    d.addState(new int[] {-ENABLED}, liveSurface(ui.PANEL, 15, ui.BORDER, 1));
    d.addState(new int[] {FOCUSED}, liveSurface(ui.FOCUS_PANEL, 15, ui.FOCUS, 2));
    d.addState(new int[] {PRESSED}, liveSurface(ui.FOCUS_PANEL, 15, ui.FOCUS, 1));
    d.addState(new int[] {}, liveSurface(ui.PANEL, 15, ui.BORDER, 1));
    return d;
  }

  ColorStateList phoneChipInk() {
    return new ColorStateList(
        new int[][] {{SELECTED}, {-ENABLED}, {}},
        new int[] {ON_BLUE_INK, ui.MUTED, ui.TEXT});
  }

  /** Rows never use blue fill; ink is constant so no child state propagation is needed. */
  StateListDrawable phoneRowSurface() {
    StateListDrawable d = new StateListDrawable();
    d.addState(new int[] {FOCUSED}, liveSurface(ui.FOCUS_PANEL, 5, ui.FOCUS, 2));
    d.addState(new int[] {PRESSED}, liveSurface(ui.FOCUS_PANEL, 5, ui.FOCUS, 2));
    d.addState(new int[] {SELECTED}, liveSurface(ui.FOCUS_PANEL, 5, ui.FOCUS, 1));
    d.addState(new int[] {}, liveSurface(ui.PANEL, 5, 0, 0));
    return d;
  }

  /** Mirrors ui.selectable() order: focused/pressed -> FOCUS_PANEL, selected -> BLUE. */
  ColorStateList tvInk(int rest) {
    return new ColorStateList(
        new int[][] {{FOCUSED}, {PRESSED}, {SELECTED}, {}},
        new int[] {rest, rest, ON_BLUE_INK, rest});
  }

  Drawable fullscreenSurface() {
    float r = ui.dp(6);
    boolean rtl =
        ui.context.getResources().getConfiguration().getLayoutDirection()
            == View.LAYOUT_DIRECTION_RTL;
    // Button docks to the bottom-end corner; round only the exposed top-start corner.
    float[] radii = rtl ? new float[] {0, 0, r, r, 0, 0, 0, 0} : new float[] {r, r, 0, 0, 0, 0, 0, 0};
    StateListDrawable d = new StateListDrawable();
    d.addState(new int[] {PRESSED}, overlayShape(ui.BLUE, radii, 0));
    d.addState(new int[] {FOCUSED}, overlayShape(OVERLAY_SCRIM_FOCUSED, radii, ui.FOCUS));
    d.addState(new int[] {}, overlayShape(OVERLAY_SCRIM, radii, 0));
    return d;
  }

  private GradientDrawable overlayShape(int fill, float[] radii, int stroke) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(fill);
    g.setCornerRadii(radii.clone());
    if (stroke != 0) g.setStroke(ui.dp(2), stroke);
    return g;
  }

  Drawable headerActionSurface() {
    StateListDrawable d = new StateListDrawable();
    d.addState(new int[] {FOCUSED}, liveSurface(ui.FOCUS_PANEL, 8, ui.FOCUS, 2));
    d.addState(new int[] {PRESSED}, liveSurface(ui.FOCUS_PANEL, 8, 0, 0));
    d.addState(new int[] {}, liveSurface(Color.TRANSPARENT, 8, 0, 0));
    return new InsetDrawable(d, ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(8));
  }

  /** Rasterize the small SVG before tinting: PictureDrawable ignores its own color filter. */
  private ImageView tintIcon(ImageView image, int ink) {
    Drawable source = image.getDrawable();
    if (source == null) return image;
    int sourceWidth = Math.max(1, source.getIntrinsicWidth());
    int sourceHeight = Math.max(1, source.getIntrinsicHeight());
    float scale = Math.max(1, ui.dp(20)) / (float) Math.max(sourceWidth, sourceHeight);
    int width = Math.max(1, Math.round(sourceWidth * scale));
    int height = Math.max(1, Math.round(sourceHeight * scale));
    android.graphics.Bitmap pixels = android.graphics.Bitmap.createBitmap(
        width, height, android.graphics.Bitmap.Config.ARGB_8888);
    android.graphics.Canvas canvas = new android.graphics.Canvas(pixels);
    canvas.scale(width / (float) sourceWidth, height / (float) sourceHeight);
    source.setBounds(0, 0, sourceWidth, sourceHeight);
    source.draw(canvas);
    image.setImageBitmap(pixels);
    image.setLayerType(View.LAYER_TYPE_NONE, null);
    image.setColorFilter(ink, PorterDuff.Mode.SRC_IN);
    return image;
  }
  final Handler handler = new Handler(Looper.getMainLooper());
  final Runnable tick =
      new Runnable() {
        public void run() {
          if (root == null) return;
          PlaybackController p = host.model.playback;
          if (p.channel != null) {
            current.setText(LiveCatalog.displayName(p.channel.name));
            status.setText(
                (p.player != null && p.player.isPlaying()
                        ? "正在直播"
                        : p.message.isEmpty() ? "已暂停" : p.message)
                    + " · 线路 "
                    + (p.route + 1)
                    + " · 缓冲 "
                    + String.format(Locale.CHINA, "%.1f", p.buffered() / 1000f)
                    + " 秒");
          }
          if (!ui.tv) {
            liveBadge.setText(p.player != null && p.player.isPlaying() ? "直播中" : "直播");
            android.media.AudioManager audio =
                (android.media.AudioManager)
                    ui.context.getSystemService(android.content.Context.AUDIO_SERVICE);
            boolean silent =
                audio != null
                    && audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) == 0;
            soundLabel.setText(silent ? "已静音" : "声音");
            trackLabel.setText(
                p.player != null
                        && p.player.getTrackSelectionParameters().overrides.values().stream()
                            .anyMatch(o -> o.getType() == androidx.media3.common.C.TRACK_TYPE_AUDIO)
                    ? "音轨 手动"
                    : "音轨 自动");
            String channelState =
                (p.channel == null ? "" : p.channel.group + "/" + p.channel.name)
                    + ":"
                    + channelStatus(p);
            if (!channelState.equals(lastChannelState)) {
              lastChannelState = channelState;
              if (adapter != null) adapter.notifyItemRangeChanged(0, adapter.getItemCount());
            }
          }
          handler.postDelayed(this, 500);
        }
      };

  @Nullable
  public View onCreateView(
      @NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle saved) {
    host = (TheatreActivity) requireActivity();
    ui = host.ui;
    root = ui.column();
    group = host.model.focus.getOrDefault("live:group", "央视");
    if (!ui.tv && group.equals("地方台")) group = "地方";
    if (ui.tv && !Arrays.asList(LiveCatalog.GROUPS).contains(group)) group = "央视";
    return root;
  }

  public void onViewCreated(@NonNull View view, @Nullable Bundle saved) {
    if (ui.tv) buildTvLayout();
    else buildPhoneLayout();
    host.model.channelsState.observe(
        getViewLifecycleOwner(),
        available -> {
          updateGroup();
          if (available.isEmpty()) {
            current.setText("频道列表暂不可用");
            return;
          }
          PlaybackController p = host.model.playback;
          String requested = host.model.focus.remove("live:requested");
          if (requested != null) {
            for (LiveCatalog.Channel c : available)
              if (LiveCatalog.stationKey(c.name).equals(requested)) {
                p.playLive(c, 0);
                return;
              }
          }
          if (!p.live || p.channel == null) {
            String last = p.settings.getString("last_channel", "");
            LiveCatalog.Channel selected = available.get(0);
            for (LiveCatalog.Channel c : available)
              if ((c.group + "/" + LiveCatalog.stationKey(c.name)).equals(last)) {
                selected = c;
                break;
              }
            p.playLive(selected, 0);
          }
        });
    attachPlayer();
    handler.post(tick);
  }

  void buildTvLayout() {
    LinearLayout title = ui.row();
    title.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10));
    title.addView(ui.text("电视直播", 24, true), new LinearLayout.LayoutParams(0, -2, 1));
    title.addView(ui.button("查找", () -> host.open("查找")));
    root.addView(title);
    LinearLayout body = ui.row();
    root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
    channelsPanel = ui.row();
    groups = ui.column();
    buildGroups(LiveCatalog.GROUPS);
    createChannels();
    channelsPanel.addView(groups, new LinearLayout.LayoutParams(ui.dp(80), -1));
    channelsPanel.addView(channels, new LinearLayout.LayoutParams(ui.dp(266), -1));
    LinearLayout playerPanel = ui.column();
    playerPanel.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(8));
    video = new FrameLayout(ui.context);
    playerPanel.addView(video, new LinearLayout.LayoutParams(-1, 0, 1));
    current = ui.text("正在加载频道", 23, true);
    status = ui.text("", 12, false);
    status.setTextColor(ui.MUTED);
    ui.gap(playerPanel, 8);
    playerPanel.addView(current);
    ui.gap(playerPanel, 5);
    playerPanel.addView(status);
    ui.gap(playerPanel, 6);
    LinearLayout controls = ui.row();
    controls.addView(ui.button("播放 / 暂停", () -> host.model.playback.toggle()));
    controls.addView(ui.button("全屏", () -> host.playerFullscreen()));
    controls.addView(ui.button("线路", () -> host.screen.routes()));
    controls.addView(
        ui.button("音轨", () -> host.screen.tracks(androidx.media3.common.C.TRACK_TYPE_AUDIO)));
    controls.addView(
        ui.button(
            "频道栏",
            () -> {
              browsing = !browsing;
              channelsPanel.setVisibility(browsing ? View.VISIBLE : View.GONE);
            }));
    playerPanel.addView(ui.horizontal(controls));
    body.addView(channelsPanel, new LinearLayout.LayoutParams(ui.dp(350), -1));
    body.addView(playerPanel, new LinearLayout.LayoutParams(0, -1, 1));
  }

  /** Layout is constructed separately so tests exercise the real views without a media session. */
  void buildPhoneLayout() {
    root.setBackgroundColor(ui.BG);
    FrameLayout header = new FrameLayout(ui.context);
    header.setBackgroundColor(ui.SHELL);
    View back = iconAction("76f89.svg", 7.2f, 12.7f, "返回", () -> host.back());
    header.addView(back, new FrameLayout.LayoutParams(ui.dp(48), -1, Gravity.START));
    TextView heading = ui.text("TV直播", 17, true);
    heading.setTextColor(ui.TEXT);
    FrameLayout.LayoutParams headingLayout =
        new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL);
    headingLayout.leftMargin = ui.dp(42);
    header.addView(heading, headingLayout);
    View search = iconAction("39dff.svg", 15.7f, 15.7f, "查找", () -> host.open("查找"));
    FrameLayout.LayoutParams searchLayout =
        new FrameLayout.LayoutParams(ui.dp(44), -1, Gravity.END);
    searchLayout.rightMargin = ui.dp(70);
    header.addView(search, searchLayout);
    liveBadge = ui.text("直播", 10, false);
    liveBadge.setTextColor(ui.TEXT);
    liveBadge.setGravity(Gravity.CENTER);
    liveBadge.setBackground(ui.background(ui.FOCUS_PANEL, 12, 0));
    FrameLayout.LayoutParams badgeLayout =
        new FrameLayout.LayoutParams(ui.dp(62), ui.dp(23), Gravity.END | Gravity.CENTER_VERTICAL);
    badgeLayout.rightMargin = ui.dp(11);
    header.addView(liveBadge, badgeLayout);
    root.addView(header, new LinearLayout.LayoutParams(-1, ui.dp(56)));

    LinearLayout body = ui.column();
    body.setPadding(ui.dp(9), 0, ui.dp(9), 0);
    root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
    ui.gap(body, 12);
    video =
        new FrameLayout(ui.context) {
          @Override
          protected void onMeasure(int widthSpec, int heightSpec) {
            int width = View.MeasureSpec.getSize(widthSpec);
            super.onMeasure(
                widthSpec,
                View.MeasureSpec.makeMeasureSpec(
                    Math.round(width * 172f / 372f), View.MeasureSpec.EXACTLY));
          }
        };
    video.setBackgroundColor(android.graphics.Color.BLACK);
    body.addView(video, new LinearLayout.LayoutParams(-1, ui.dp(172)));
    current = ui.text("正在加载频道", 11, true);
    current.setTextColor(OVERLAY_INK);
    current.setPadding(ui.dp(6), ui.dp(3), ui.dp(6), ui.dp(3));
    current.setBackgroundColor(OVERLAY_SCRIM);
    video.addView(current, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START));
    status = ui.text("", 10, false);
    status.setTextColor(OVERLAY_INK);
    status.setSingleLine(true);
    status.setEllipsize(android.text.TextUtils.TruncateAt.END);
    status.setPadding(ui.dp(6), ui.dp(3), ui.dp(44), ui.dp(3));
    status.setBackgroundColor(OVERLAY_SCRIM);
    video.addView(status, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    TextView fullscreen = ui.text("全屏", 11, false);
    fullscreen.setTextColor(OVERLAY_INK);
    fullscreen.setBackground(fullscreenSurface());
    fullscreen.setGravity(Gravity.CENTER);
    fullscreen.setContentDescription("全屏播放当前频道");
    fullscreen.setFocusable(true);
    fullscreen.setClickable(true);
    fullscreen.setOnClickListener(v -> host.playerFullscreen());
    video.addView(
        fullscreen,
        new FrameLayout.LayoutParams(ui.dp(44), ui.dp(32), Gravity.BOTTOM | Gravity.END));
    fullscreen.setTag("live:fullscreen");
    ui.gap(body, 2);
    phoneControls = ui.row();
    soundLabel = ui.text("声音", 12, false);
    trackLabel = ui.text("音轨 自动", 12, false);
    addPhoneControl(
        "39c05.svg",
        15.8f,
        14.1f,
        soundLabel,
        102,
        false,
        false,
        () -> {
          android.media.AudioManager audio =
              (android.media.AudioManager)
                  ui.context.getSystemService(android.content.Context.AUDIO_SERVICE);
          if (audio != null)
            audio.adjustStreamVolume(
                android.media.AudioManager.STREAM_MUSIC,
                android.media.AudioManager.ADJUST_SAME,
                android.media.AudioManager.FLAG_SHOW_UI);
        });
    addPhoneControl(
        "563f1.svg",
        20,
        20,
        trackLabel,
        123,
        true,
        false,
        () -> host.screen.tracks(androidx.media3.common.C.TRACK_TYPE_AUDIO));
    addPhoneControl(
        "ca751.svg",
        19.6f,
        14.6f,
        ui.text("换线路", 12, false),
        131,
        false,
        true,
        () -> host.screen.routes());
    body.addView(phoneControls, new LinearLayout.LayoutParams(-1, ui.dp(40)));
    LinearLayout help = ui.row();
    help.setPadding(ui.dp(5), 0, 0, 0);
    help.addView(
        iconWrapper("f83bf.svg", 15.5f, 15.5f, ui.MUTED),
        new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
    TextView note = ui.text("没有声音？检查音轨或换线路", 11, false);
    note.setTextColor(ui.MUTED);
    LinearLayout.LayoutParams noteLayout = new LinearLayout.LayoutParams(-2, -2);
    noteLayout.leftMargin = ui.dp(2);
    help.addView(note, noteLayout);
    body.addView(help, new LinearLayout.LayoutParams(-1, ui.dp(28)));
    ui.gap(body, 6);
    channelsPanel = ui.column();
    groups = ui.row();
    buildGroups(PHONE_GROUPS);
    channelsPanel.addView(ui.horizontal(groups), new LinearLayout.LayoutParams(-1, ui.dp(29)));
    ui.gap(channelsPanel, 6);
    createChannels();
    channelsPanel.addView(channels, new LinearLayout.LayoutParams(-1, 0, 1));
    body.addView(channelsPanel, new LinearLayout.LayoutParams(-1, 0, 1));
  }

  private FrameLayout iconWrapper(String asset, float width, float height, int ink) {
    FrameLayout wrapper = new FrameLayout(ui.context);
    ImageView image = tintIcon(ui.icon(asset, 20), ink);
    image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    wrapper.addView(
        image, new FrameLayout.LayoutParams(ui.dp(width), ui.dp(height), Gravity.CENTER));
    return wrapper;
  }

  private View iconAction(String asset, float width, float height, String label, Runnable action) {
    FrameLayout button = iconWrapper(asset, width, height, ui.TEXT);
    button.setBackground(headerActionSurface());
    button.setContentDescription(label);
    button.setFocusable(true);
    button.setClickable(true);
    button.setOnClickListener(v -> action.run());
    return button;
  }

  private void addPhoneControl(
      String asset,
      float width,
      float height,
      TextView label,
      int weight,
      boolean arrow,
      boolean accent,
      Runnable action) {
    LinearLayout button = ui.row();
    button.setPadding(ui.dp(8), 0, ui.dp(8), 0);
    button.setBackground(phoneControlSurface(accent ? ui.FOCUS : ui.BORDER));
    button.setFocusable(true);
    button.setClickable(true);
    button.setOnClickListener(v -> action.run());
    button.addView(
        iconWrapper(asset, width, height, ui.TEXT),
        new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
    label.setSingleLine(true);
    label.setTextColor(ui.TEXT);
    LinearLayout.LayoutParams textLayout = new LinearLayout.LayoutParams(0, -2, 1);
    textLayout.leftMargin = ui.dp(4);
    button.addView(label, textLayout);
    if (arrow)
      button.addView(
          iconWrapper("869ae.svg", 20, 20, ui.MUTED),
          new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
    LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(0, -1, weight);
    if (phoneControls.getChildCount() > 0)
      layout.leftMargin = ui.dp(phoneControls.getChildCount() == 1 ? 7 : 9);
    phoneControls.addView(button, layout);
  }

  void buildGroups(String[] names) {
    for (String name : names) {
      TextView button = ui.tv ? ui.button(name, () -> selectGroup(name)) : ui.text(name, 11, false);
      if (ui.tv) {
        // ui.button's ink disagrees with ui.selectable on selected+pressed; mirror it locally.
        button.setTextColor(tvInk(ui.TEXT));
      } else {
        button.setGravity(Gravity.CENTER);
        button.setFocusable(true);
        button.setClickable(true);
        button.setBackground(phoneChipSurface());
        button.setTextColor(phoneChipInk());
        button.setOnClickListener(v -> selectGroup(name));
      }
      button.setTag(name);
      LinearLayout.LayoutParams layout =
          new LinearLayout.LayoutParams(
              ui.dp(ui.tv ? 76 : name.equals("全部") ? 48 : 53), ui.dp(ui.tv ? 41 : 29));
      if (!ui.tv && groups.getChildCount() > 0) layout.leftMargin = ui.dp(3);
      groups.addView(button, layout);
    }
  }

  private void selectGroup(String selected) {
    group = selected;
    host.model.focus.put("live:group", group);
    updateGroup();
  }

  private void createChannels() {
    channels = new RecyclerView(ui.context);
    channels.setLayoutManager(new LinearLayoutManager(ui.context));
    channels.setItemAnimator(null);
    adapter = new ChannelAdapter();
    channels.setAdapter(adapter);
  }

  static boolean inPhoneGroup(LiveCatalog.Channel channel, String selected) {
    String name = LiveCatalog.displayName(channel.name);
    String key = LiveCatalog.stationKey(channel.name);
    switch (selected) {
      case "全部":
        return true;
      case "地方":
        return channel.group.equals("地方台");
      case "新闻":
        return name.contains("新闻") || key.equals("CCTV13") || key.startsWith("CGTN");
      case "体育":
        return channel.group.equals("体育")
            || name.contains("体育")
            || key.equals("CCTV5")
            || key.equals("CCTV16");
      case "少儿":
        return name.contains("少儿") || name.contains("卡通") || key.equals("CCTV14");
      default:
        return channel.group.equals(selected);
    }
  }

  static boolean sameChannel(LiveCatalog.Channel a, LiveCatalog.Channel b) {
    return a != null
        && b != null
        && a.group.equals(b.group)
        && LiveCatalog.stationKey(a.name).equals(LiveCatalog.stationKey(b.name));
  }

  static String channelStatus(PlaybackController playback) {
    if (!playback.message.isEmpty()) return playback.message;
    if (playback.player != null && playback.player.isPlaying()) return "正在直播";
    if (playback.state == PlaybackController.State.PAUSED) return "已暂停";
    if (playback.state == PlaybackController.State.ERROR) return "播放失败，可换线路";
    return "正在准备";
  }

  void attachPlayer() {
    if (video != null && !host.fullscreen) {
      host.screen.attach(video);
      host.screen.top.setVisibility(View.GONE);
      host.screen.controls.setVisibility(View.GONE);
      if (!ui.tv) {
        current.bringToFront();
        status.bringToFront();
        View fullscreenButton = video.findViewWithTag("live:fullscreen");
        if (fullscreenButton != null) fullscreenButton.bringToFront();
      }
    }
  }

  void updateGroup() {
    if (adapter == null) return;
    List<LiveCatalog.Channel> visible = new ArrayList<>();
    for (LiveCatalog.Channel c : host.model.channels)
      if (ui.tv ? c.group.equals(group) : inPhoneGroup(c, group)) visible.add(c);
    adapter.items = visible;
    host.model.playback.setLiveBrowseCandidates(visible);
    adapter.notifyDataSetChanged();
    for (int i = 0; i < groups.getChildCount(); i++) {
      TextView button = (TextView) groups.getChildAt(i);
      boolean selectedGroup = group.equals(button.getTag());
      button.setSelected(selectedGroup);
      if (!ui.tv) TheatreTypography.apply(button, selectedGroup);
    }
    String selected = host.model.focus.get("live:focus:" + group);
    if (selected != null)
      for (int i = 0; i < visible.size(); i++)
        if (visible.get(i).name.equals(selected)) {
          channels.scrollToPosition(i);
          break;
        }
  }

  final class ChannelAdapter extends RecyclerView.Adapter<ChannelHolder> {
    List<LiveCatalog.Channel> items = Collections.emptyList();

    public ChannelHolder onCreateViewHolder(ViewGroup parent, int type) {
      if (!ui.tv) return createPhoneChannel();
      LinearLayout line = ui.row();
      line.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
      line.setBackground(ui.selectable(ui.PANEL));
      line.setFocusable(true);
      line.setClickable(true);
      TextView name = ui.text("", ui.tv ? 16 : 15, true), sub = ui.text("", ui.tv ? 10 : 11, false);
      // Row focus is not dispatched to children; duplicate the row's state (must precede addView)
      // so ink always matches ui.selectable(): focused/pressed -> FOCUS_PANEL, selected -> BLUE.
      name.setDuplicateParentStateEnabled(true);
      sub.setDuplicateParentStateEnabled(true);
      name.setTextColor(tvInk(ui.TEXT));
      sub.setTextColor(tvInk(ui.MUTED));
      line.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
      line.addView(sub);
      RecyclerView.LayoutParams p = new RecyclerView.LayoutParams(-1, ui.dp(ui.tv ? 42 : 51));
      p.setMargins(2, 2, 2, 2);
      line.setLayoutParams(p);
      return new ChannelHolder(line, name, sub);
    }

    public void onBindViewHolder(ChannelHolder h, int position) {
      LiveCatalog.Channel c = items.get(position);
      if (ui.tv) {
        h.name.setText(LiveCatalog.displayName(c.name));
        h.sub.setText(c.urls.size() + " 条线路");
        h.itemView.setSelected(sameChannel(host.model.playback.channel, c));
      } else
        bindPhoneChannel(
            h,
            c,
            position,
            sameChannel(host.model.playback.channel, c),
            channelStatus(host.model.playback));
      if (ui.tv) h.itemView.setContentDescription(LiveCatalog.displayName(c.name));
      h.itemView.setOnFocusChangeListener(
          (v, focus) -> {
            if (focus) {
              host.model.focus.put("live:focus:" + group, c.name);
              host.model.playback.focusChannel(c);
            }
          });
      h.itemView.setOnClickListener(
          v -> {
            host.model.focus.put("live:focus:" + group, c.name);
            if (!sameChannel(host.model.playback.channel, c)) host.model.playback.playLive(c, 0);
            notifyDataSetChanged();
          });
    }

    public int getItemCount() {
      return items.size();
    }
  }

  ChannelHolder createPhoneChannel() {
    LinearLayout line = ui.row();
    line.setPadding(ui.dp(15), 0, ui.dp(12), 0);
    line.setBackground(phoneRowSurface());
    line.setFocusable(true);
    line.setClickable(true);
    TextView number = ui.text("", 12, false);
    number.setTextColor(ui.MUTED);
    line.addView(number, new LinearLayout.LayoutParams(ui.dp(35), -2));
    LinearLayout labels = ui.column();
    labels.setGravity(Gravity.CENTER_VERTICAL);
    TextView name = ui.text("", 12, true);
    name.setTextColor(ui.TEXT);
    name.setSingleLine(true);
    name.setEllipsize(android.text.TextUtils.TruncateAt.END);
    TextView sub = ui.text("", 10, false);
    sub.setTextColor(ui.MUTED);
    sub.setSingleLine(true);
    sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
    labels.addView(name);
    ui.gap(labels, 3);
    labels.addView(sub);
    line.addView(labels, new LinearLayout.LayoutParams(0, -1, 1));
    line.addView(
        iconWrapper("ae6e1.svg", 20, 20, ui.TEXT),
        new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)));
    RecyclerView.LayoutParams layout = new RecyclerView.LayoutParams(-1, ui.dp(47));
    layout.bottomMargin = ui.dp(2);
    line.setLayoutParams(layout);
    return new ChannelHolder(line, name, sub, number);
  }

  static void bindPhoneChannel(
      ChannelHolder holder,
      LiveCatalog.Channel channel,
      int position,
      boolean selected,
      String playbackStatus) {
    holder.number.setText(String.format(Locale.CHINA, "%02d", position + 1));
    holder.name.setText(LiveCatalog.displayName(channel.name));
    holder.sub.setText(selected ? playbackStatus : channel.urls.size() + " 条线路 · 点击观看");
    holder.itemView.setSelected(selected);
    holder.itemView.setContentDescription(
        LiveCatalog.displayName(channel.name) + "，" + holder.sub.getText());
  }

  static final class ChannelHolder extends RecyclerView.ViewHolder {
    final TextView name, sub, number;

    ChannelHolder(View v, TextView name, TextView sub) {
      this(v, name, sub, null);
    }

    ChannelHolder(View v, TextView name, TextView sub, TextView number) {
      super(v);
      this.name = name;
      this.sub = sub;
      this.number = number;
    }
  }

  @Override
  public void onDestroyView() {
    host.model.playback.setLiveBrowseCandidates(Collections.emptyList());
    handler.removeCallbacksAndMessages(null);
    if (channels != null) channels.setAdapter(null);
    root = null;
    video = null;
    channels = null;
    adapter = null;
    groups = null;
    channelsPanel = null;
    phoneControls = null;
    current = status = soundLabel = trackLabel = liveBadge = null;
    lastChannelState = "";
    super.onDestroyView();
  }
}
