package io.github.weizuo909.suixintheatre;

import android.content.*;
import android.graphics.Color;
import android.media.AudioManager;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.*;
import java.util.*;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class PlayerScreen extends FrameLayout implements PlaybackController.Listener {
  final TheatreActivity host;
  final PlaybackController controller;
  final PlayerView video;
  final GestureFeedback gestureFeedback;
  LinearLayout controls, top;
  TextView title, status, clock, play, previous, next, rewind, forward, selection, liveSearch;
  TextView homeExit, backButton;
  SeekBar seek;
  boolean dragging, gesture, held, moved, edge, wasPlaying;
  int safeLeft, safeTop, safeRight, safeBottom, lastResizeMode = -1;
  final Runnable hideControls = this::hideControlsNow;

  void hideControlsNow() {
    if (host.fullscreen
        && controller.player != null
        && controller.player.isPlaying()
        && !dragging
        && !gesture
        && (host.popup == null || !host.popup.isShowing())) {
      top.setVisibility(GONE);
      controls.setVisibility(GONE);
    }
  }

  void showControls() {
    if (!host.fullscreen) return;
    top.setVisibility(VISIBLE);
    controls.setVisibility(VISIBLE);
    handler.removeCallbacks(hideControls);
    handler.postDelayed(hideControls, 6000);
  }

  float downX, downY;
  long downAt, startPosition;
  float originalSpeed;
  final Handler handler = new Handler(Looper.getMainLooper());
  final Runnable hold = this::beginHold;

  void beginHold() {
    if (gesture
        && !moved
        && !edge
        && controller.player != null
        && controller.player.isPlaying()
        && !controller.live) {
      held = true;
      originalSpeed = controller.player.getPlaybackParameters().speed;
      controller.speed(1.5f, false);
      status.setText("长按 1.5 倍速");
    }
  }

  PlayerScreen(TheatreActivity host) {
    super(host);
    this.host = host;
    controller = host.model.playback;
    setBackgroundColor(Color.BLACK);
    video = new PlayerView(host);
    video.setUseController(false);
    video.setKeepContentOnPlayerReset(true);
    addView(video, new FrameLayout.LayoutParams(-1, -1));
    video.setOnTouchListener((v, event) -> touch(event));
    gestureFeedback = new GestureFeedback(host);
    addView(
        gestureFeedback,
        new FrameLayout.LayoutParams(host.ui.dp(176), host.ui.dp(78), Gravity.CENTER));
    buildControls();
    controller.setListener(this);
  }

  void setSafeInsets(int left, int topInset, int right, int bottom) {
    safeLeft = left;
    safeTop = topInset;
    safeRight = right;
    safeBottom = bottom;
    if (top != null)
      top.setPadding(host.ui.dp(host.ui.tv && host.visibleModule().equals("TV直播") ? 140 : 8) + left,
          host.ui.dp(4) + topInset, host.ui.dp(8) + right, host.ui.dp(4));
    if (controls != null)
      controls.setPadding(host.ui.dp(8) + left, host.ui.dp(2), host.ui.dp(8) + right, host.ui.dp(4) + bottom);
  }

  TextView action(String label, Runnable click) {
    TextView button = host.ui.button(label, click);
    button.setTextColor(Color.WHITE);
    android.graphics.drawable.StateListDrawable surface = new android.graphics.drawable.StateListDrawable();
    surface.addState(
        new int[] {android.R.attr.state_focused},
        host.ui.background(0xff204b84, 7, 0xff79adff));
    surface.addState(
        new int[] {android.R.attr.state_pressed},
        host.ui.background(0xff204b84, 7, 0xff79adff));
    surface.addState(new int[] {}, host.ui.background(0xff152237, 7, 0));
    button.setBackground(surface);
    button.setTextSize(host.ui.sp(host.ui.tv ? 12 : 12));
    button.setMinHeight(host.ui.dp(host.ui.tv ? 32 : 40));
    button.setMinWidth(host.ui.dp(host.ui.tv ? 46 : 42));
    button.setPadding(host.ui.dp(5), host.ui.dp(5), host.ui.dp(5), host.ui.dp(5));
    return button;
  }

  void buildControls() {
    if (controls != null) removeView(controls);
    if (top != null) removeView(top);
    if (homeExit != null) removeView(homeExit);
    TheatreUi ui = host.ui;
    top = ui.column();
    top.setBackgroundColor(0x8a000000);
    LinearLayout headline = ui.row();
    backButton = action("‹", host::back);
    headline.addView(backButton);
    title = ui.text("", ui.tv ? 18 : 17, true);
    title.setTextColor(Color.WHITE);
    title.setMaxLines(2);
    headline.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
    if (!ui.tv)
      headline.addView(
          action(host.orientationLocked ? "已锁定方向" : "方向锁", host::toggleOrientation));
    top.addView(headline);
    status = ui.text("", ui.tv ? 12 : 12, false);
    status.setTextColor(Color.WHITE);
    top.addView(status);
    addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
    controls = ui.column();
    controls.setBackgroundColor(0xb0000000);
    clock = ui.text("", ui.tv ? 12 : 12, false);
    clock.setTextColor(Color.WHITE);
    controls.addView(clock);
    seek = new SeekBar(host);
    seek.setMax(1000);
    seek.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.BLUE));
    seek.setSecondaryProgressTintList(android.content.res.ColorStateList.valueOf(0xff8da6c9));
    seek.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff2a3b54));
    seek.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onStartTrackingTouch(SeekBar b) {
            dragging = true;
            cancelGesture();
          }

          public void onStopTrackingTouch(SeekBar b) {
            controller.seek(controller.duration() * b.getProgress() / 1000);
            dragging = false;
          }

          public void onProgressChanged(SeekBar b, int p, boolean user) {
            if (user) {
              long target = controller.duration() * p / 1000;
              clock.setText(ui.time(target) + " / " + ui.time(controller.duration()));
              if (!dragging) controller.seek(target);
            }
          }
        });
    controls.addView(seek, new LinearLayout.LayoutParams(-1, ui.dp(30)));
    LinearLayout row = ui.row();
    previous = action("上集", () -> stepEpisode(-1));
    row.addView(previous);
    rewind = action("−10", () -> controller.seek(controller.position() - 10000));
    row.addView(rewind);
    play =
        action(
            "播放",
            () -> {
              if (controller.state == PlaybackController.State.ERROR) controller.retry();
              else controller.toggle();
            });
    row.addView(play);
    forward = action("+10", () -> controller.seek(controller.position() + 10000));
    row.addView(forward);
    next = action("下集", () -> stepEpisode(1));
    row.addView(next);
    selection = action("选集", () -> {
      if (!host.ui.tv && controller.live) host.exitPlayerFullscreen();
      else if (controller.live || host.ui.tv && host.visibleModule().equals("TV直播"))
        host.showLiveChannels(false);
      else host.chooseEpisodes();
    });
    row.addView(selection);
    liveSearch = action("查找频道", () -> host.showLiveChannels(true));
    row.addView(liveSearch);
    row.addView(action("更多", this::more));
    controls.addView(ui.horizontal(row));
    addView(controls, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    homeExit = action("‹ 返回首页", () -> host.returnTvHome("TV直播"));
    homeExit.setTag("live-return-home");
    FrameLayout.LayoutParams homeSize = new FrameLayout.LayoutParams(ui.dp(130), ui.dp(36), Gravity.TOP | Gravity.START);
    homeSize.setMargins(ui.dp(6), ui.dp(4), 0, 0);
    addView(homeExit, homeSize);
    setSafeInsets(safeLeft, safeTop, safeRight, safeBottom);
    changed();
    applyResizeMode();
  }

  void applyResizeMode() {
    String choice = controller.settings.getString("aspect", "智能适配");
    VideoSize size = controller.player == null ? null : controller.player.getVideoSize();
    int mode =
        PlayerViewport.resizeMode(
            choice, host.ui.tv, getWidth(), getHeight(), size == null ? 0 : size.width, size == null ? 0 : size.height);
    if (mode != lastResizeMode) {
      video.setResizeMode(mode);
      lastResizeMode = mode;
    }
  }

  @Override
  protected void onSizeChanged(int w, int h, int oldw, int oldh) {
    super.onSizeChanged(w, h, oldw, oldh);
    applyResizeMode();
  }

  void attach(ViewGroup parent) {
    if (getParent() == parent) return;
    if (getParent() != null) ((ViewGroup) getParent()).removeView(this);
    parent.addView(this, new ViewGroup.LayoutParams(-1, -1));
  }

  @Override
  public void playerChanged(ExoPlayer player) {
    video.setPlayer(player);
    applyResizeMode();
  }

  @Override
  public void changed() {
    if (title == null) return;
    boolean liveSurface = controller.live || host.ui.tv && host.visibleModule().equals("TV直播");
    boolean tvLive = host.ui.tv && host.visibleModule().equals("TV直播");
    homeExit.setVisibility(tvLive ? VISIBLE : GONE);
    backButton.setVisibility(tvLive ? GONE : VISIBLE);
    setSafeInsets(safeLeft, safeTop, safeRight, safeBottom);
    applyResizeMode();
    title.setText(
        controller.live && controller.channel != null
            ? LiveCatalog.displayName(controller.channel.name)
            : controller.content == null
                ? ""
                : controller.content.title
                    + " · "
                    + controller.content.episodes.get(controller.episode).name);
    String info = controller.message;
    if (info.isEmpty())
      info =
          controller.state == PlaybackController.State.PAUSED
              ? "已暂停"
              : controller.state == PlaybackController.State.ENDED
                  ? "播放完毕"
                  : controller.state == PlaybackController.State.BUFFERING ? "正在缓冲" : "";
    AudioManager audio = (AudioManager) host.getSystemService(Context.AUDIO_SERVICE);
    if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) info += " · 系统媒体音量为零";
    if (!held) status.setText(info);
    play.setText(
        controller.state == PlaybackController.State.ERROR
            ? "重试"
            : controller.player != null && controller.player.getPlayWhenReady() ? "暂停" : "播放");
    boolean seekable =
        !controller.live
            && controller.duration() > 0
            && controller.state != PlaybackController.State.RESOLVING
            && controller.state != PlaybackController.State.PREPARING;
    seek.setEnabled(seekable);
    rewind.setEnabled(seekable);
    forward.setEnabled(seekable);
    previous.setEnabled(!controller.live && controller.content != null);
    next.setEnabled(!controller.live && controller.content != null);
    previous.setVisibility(liveSurface ? GONE : VISIBLE);
    next.setVisibility(liveSurface ? GONE : VISIBLE);
    rewind.setVisibility(liveSurface ? GONE : VISIBLE);
    forward.setVisibility(liveSurface ? GONE : VISIBLE);
    selection.setText(liveSurface ? "频道" : "选集");
    liveSearch.setVisibility(tvLive ? VISIBLE : GONE);
    seek.setVisibility(controller.live ? GONE : VISIBLE);
    if (!dragging) {
      clock.setText(
          (controller.live
                  ? "直播"
                  : host.ui.time(controller.position())
                      + " / "
                      + host.ui.time(controller.duration()))
              + " · 已缓冲 "
              + String.format(Locale.CHINA, "%.1f", controller.buffered() / 1000f)
              + " 秒"
              + (controller.preloadMessage.isEmpty() ? "" : " · " + controller.preloadMessage));
      seek.setProgress(
          controller.duration() > 0
              ? (int) (controller.position() * 1000 / controller.duration())
              : 0);
      seek.setSecondaryProgress(
          controller.duration() > 0
              ? (int)
                  Math.min(
                      1000,
                      controller.bufferedPosition()
                          * 1000
                          / controller.duration())
              : 0);
    }
    if (controller.state == PlaybackController.State.ERROR) {
      android.net.Uri sourcePage = sourceEpisodePage();
      status.setText(controller.message + (sourcePage == null ? " · 点击重试" : " · 打开本集网页"));
      status.setFocusable(true);
      status.setOnClickListener(v -> {
        if (sourcePage == null) controller.retry();
        else host.openSourcePage(sourcePage);
      });
    } else {
      status.setFocusable(false);
      status.setOnClickListener(null);
    }
    boolean running = controller.player != null && controller.player.isPlaying();
    if (running != wasPlaying) {
      wasPlaying = running;
      showControls();
      if (!running) handler.removeCallbacks(hideControls);
    }
    host.getWindow()
        .setFlags(
            running ? WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON : 0,
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  }

  private android.net.Uri sourceEpisodePage() {
    CatalogModels.Content content = controller.content;
    if (content == null || !"hongguo".equals(content.key.source)
        || controller.episode < 0 || controller.episode >= content.episodes.size()) return null;
    try {
      String episode = content.episodes.get(controller.episode).sourceId;
      return android.net.Uri.parse(WebCatalog.ORIGIN + WebCatalog.playerPath(content.key.id, episode));
    } catch (java.io.IOException invalidId) {
      return null;
    }
  }

  void routes() {
    int n =
        controller.live && controller.channel != null
            ? controller.channel.urls.size()
            : controller.content == null
                ? 0
                : controller.content.episodes.get(controller.episode).routes.size();
    if (n == 0) {
      host.toast("尚无可选线路");
      return;
    }
    String[] labels = new String[n];
    for (int i = 0; i < n; i++) {
      labels[i] =
          controller.live
              ? "线路 " + (i + 1)
              : controller.content.episodes.get(controller.episode).routes.get(i).label;
      if (!controller.live && i != controller.route) {
        java.util.List<CatalogModels.Route> routes =
            controller.content.episodes.get(controller.episode).routes;
        if (!routes.get(controller.route).compatibleWith(routes.get(i)))
          labels[i] += " · 版本未确认，切换后从头播放";
      }
    }
    host.select("选择同一节目线路", labels, controller.route, i -> controller.route(i));
  }

  void tracks(int type) {
    if (controller.player == null) {
      host.toast("请先播放内容");
      return;
    }
    List<Tracks.Group> groups = new ArrayList<>();
    List<Integer> indices = new ArrayList<>();
    List<String> labels = new ArrayList<>();
    labels.add(type == C.TRACK_TYPE_TEXT ? "关闭可选字幕" : "自动");
    for (Tracks.Group g : controller.player.getCurrentTracks().getGroups())
      if (g.getType() == type)
        for (int i = 0; i < g.length; i++)
          if (g.isTrackSupported(i)) {
            Format f = g.getTrackFormat(i);
            groups.add(g);
            indices.add(i);
            labels.add(
                (f.label != null
                        ? f.label
                        : f.language != null ? f.language : "轨道 " + (labels.size()))
                    + (f.sampleMimeType != null ? " · " + f.sampleMimeType : ""));
          }
    if (groups.isEmpty()) {
      host.toast(type == C.TRACK_TYPE_TEXT ? "没有可选字幕轨道；画面内字幕不能关闭" : "没有可选音轨，请尝试同台其他线路");
      return;
    }
    host.select(
        type == C.TRACK_TYPE_TEXT ? "字幕" : "音轨",
        labels.toArray(new String[0]),
        0,
        selected -> {
          TrackSelectionParameters.Builder b =
              controller
                  .player
                  .getTrackSelectionParameters()
                  .buildUpon()
                  .clearOverridesOfType(type)
                  .setTrackTypeDisabled(type, type == C.TRACK_TYPE_TEXT && selected == 0);
          if (selected > 0)
            b.setOverrideForType(
                new TrackSelectionOverride(
                    groups.get(selected - 1).getMediaTrackGroup(), indices.get(selected - 1)));
          controller.player.setTrackSelectionParameters(b.build());
        });
  }

  void quality() {
    if (controller.player == null) return;
    TreeSet<Integer> heights = new TreeSet<>(Collections.reverseOrder());
    for (Tracks.Group group : controller.player.getCurrentTracks().getGroups())
      if (group.getType() == C.TRACK_TYPE_VIDEO)
        for (int i = 0; i < group.length; i++)
          if (group.isTrackSupported(i) && group.getTrackFormat(i).height > 0)
            heights.add(group.getTrackFormat(i).height);
    List<String> labels = new ArrayList<>();
    labels.add("自动");
    for (int h : heights) labels.add(h + "p");
    host.select(
        "当前媒体可用清晰度",
        labels.toArray(new String[0]),
        0,
        index -> {
          TrackSelectionParameters.Builder b =
              controller
                  .player
                  .getTrackSelectionParameters()
                  .buildUpon()
                  .clearOverridesOfType(C.TRACK_TYPE_VIDEO);
          if (index == 0) b.setMaxVideoSize(Integer.MAX_VALUE, Integer.MAX_VALUE);
          else b.setMaxVideoSize(Integer.MAX_VALUE, new ArrayList<>(heights).get(index - 1));
          controller.player.setTrackSelectionParameters(b.build());
        });
  }

  void more() {
    host.select(
        "播放选项",
        controller.live
            ? new String[] {"音轨", "线路", "清晰度", "字幕", "画面比例", "直播不支持倍速", "重试播放", "直播测试数据"}
            : new String[] {"音轨", "线路", "清晰度", "字幕", "画面比例", "倍速", "重试播放"},
        -1,
        i -> {
          switch (i) {
            case 0:
              tracks(C.TRACK_TYPE_AUDIO);
              break;
            case 1:
              routes();
              break;
            case 2:
              quality();
              break;
            case 3:
              tracks(C.TRACK_TYPE_TEXT);
              break;
            case 4:
              host.select(
                  "画面比例",
                  new String[] {"智能适配", "原始比例", "等比填充"},
                  Arrays.asList("智能适配", "原始比例", "等比填充")
                      .indexOf(controller.settings.getString("aspect", "智能适配")),
                  j -> {
                    controller
                        .settings
                        .edit()
                        .putString("aspect", new String[] {"智能适配", "原始比例", "等比填充"}[j])
                        .apply();
                    applyResizeMode();
                  });
              break;
            case 5:
              if (!controller.live) speed();
              break;
            case 6:
              controller.retry();
              break;
            case 7:
              if (controller.live) liveReport();
          }
        });
  }

  void liveReport() {
    if (controller.channel == null) return;
    host.popup = new android.app.AlertDialog.Builder(host)
        .setTitle("直播测试数据")
        .setMessage(controller.liveStats.report(
            LiveCatalog.displayName(controller.channel.name), controller.route,
            controller.channel.urls.size(), controller.buffered(), SystemClock.elapsedRealtime()))
        .setPositiveButton("关闭", null)
        .create();
    host.popup.show();
    host.ui.applyDialogTypography(host.popup.getWindow().getDecorView());
  }

  void speed() {
    LinearLayout box = host.ui.column();
    box.setPadding(host.ui.dp(20), host.ui.dp(20), host.ui.dp(20), host.ui.dp(20));
    TextView value = host.ui.text("", 22, true);
    box.addView(value);
    SeekBar slider = new SeekBar(host);
    slider.setMax(30);
    float current =
        controller.player == null || controller.live
            ? controller.settings.getFloat("speed", 1f)
            : controller.player.getPlaybackParameters().speed;
    slider.setProgress(Math.round((current - .5f) / .05f));
    value.setText(String.format(Locale.CHINA, "%.2f 倍", current));
    box.addView(slider);
    final boolean[] touching = {false};
    slider.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onStartTrackingTouch(SeekBar s) {
            touching[0] = true;
          }

          public void onStopTrackingTouch(SeekBar s) {
            touching[0] = false;
            controller.speed(.5f + s.getProgress() * .05f, true);
          }

          public void onProgressChanged(SeekBar s, int p, boolean user) {
            float speed = .5f + p * .05f;
            value.setText(String.format(Locale.CHINA, "%.2f 倍", speed));
            if (user && !touching[0]) controller.speed(speed, true);
          }
        });
    host.dialog("播放倍速", box);
  }

  void stepEpisode(int delta) {
    if (controller.live || controller.content == null) return;
    int next = controller.episode + delta;
    String message =
        EpisodeGesture.label(controller.episode, controller.content.episodes.size(), delta, true);
    if (next < 0 || next >= controller.content.episodes.size()) {
      gestureFeedback.show(message, 0, delta > 0 ? -1 : 1, true);
      host.toast(message);
      return;
    }
    gestureFeedback.show(message, 0, delta > 0 ? -1 : 1, true);
    host.play(controller.content, next, 0);
  }

  @Override
  public boolean dispatchTouchEvent(MotionEvent event) {
    if (event.getActionMasked() == MotionEvent.ACTION_DOWN) showControls();
    return super.dispatchTouchEvent(event);
  }

  @Override
  public boolean dispatchGenericMotionEvent(MotionEvent event) {
    if (event.getActionMasked() == MotionEvent.ACTION_HOVER_ENTER
        || event.getActionMasked() == MotionEvent.ACTION_HOVER_MOVE) showControls();
    return super.dispatchGenericMotionEvent(event);
  }

  boolean touch(MotionEvent e) {
    if (host.ui.tv) return false;
    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        downX = e.getX();
        downY = e.getY();
        downAt = SystemClock.elapsedRealtime();
        startPosition = controller.position();
        edge = downX < host.ui.dp(24) || downX > getWidth() - host.ui.dp(24);
        gesture = !edge;
        moved = false;
        held = false;
        if (edge) return false;
        handler.postDelayed(hold, 500);
        return true;
      case MotionEvent.ACTION_POINTER_DOWN:
        cancelGesture();
        return false;
      case MotionEvent.ACTION_MOVE:
        if (!gesture) return false;
        float dx = e.getX() - downX, dy = e.getY() - downY;
        if (Math.max(Math.abs(dx), Math.abs(dy)) > host.ui.dp(14)) {
          moved = true;
          handler.removeCallbacks(hold);
        }
        if (moved && held) cancelHold();
        if (moved && !controller.live) {
          boolean shortEpisode =
              controller.content != null && controller.content.key.kind == CatalogModels.Kind.SHORT;
          boolean landscape = getWidth() > getHeight();
          if (shortEpisode
              && (landscape ? Math.abs(dx) > Math.abs(dy) : Math.abs(dy) > Math.abs(dx))) {
            int direction = (landscape ? dx : dy) < 0 ? 1 : -1;
            String hint =
                EpisodeGesture.label(
                    controller.episode, controller.content.episodes.size(), direction, false);
            gestureFeedback.show(hint, landscape ? -direction : 0, landscape ? 0 : -direction, false);
          } else if (Math.abs(dx) > Math.abs(dy))
            gestureFeedback.show(
                "拖动到 " + host.ui.time(startPosition + (long) (dx / getWidth() * 120000)),
                dx < 0 ? -1 : 1,
                0,
                false);
        }
        return true;
      case MotionEvent.ACTION_UP:
        if (!gesture) return false;
        handler.removeCallbacks(hold);
        float x = e.getX() - downX, y = e.getY() - downY;
        boolean wasHeld = held;
        cancelHold();
        gesture = false;
        gestureFeedback.hide();
        if (wasHeld) return true;
        boolean shortEpisode =
            controller.content != null && controller.content.key.kind == CatalogModels.Kind.SHORT;
        boolean landscape = getWidth() > getHeight();
        if (moved
            && shortEpisode
            && (landscape
                ? Math.abs(x) > Math.abs(y) && Math.abs(x) > host.ui.dp(55)
                : Math.abs(y) > Math.abs(x) && Math.abs(y) > host.ui.dp(55)))
          stepEpisode((landscape ? x : y) < 0 ? 1 : -1);
        else if (moved && Math.abs(x) > Math.abs(y) && Math.abs(x) > host.ui.dp(24))
          controller.seek(startPosition + (long) (x / getWidth() * 120000));
        else if (!moved && SystemClock.elapsedRealtime() - downAt < 450) controller.toggle();
        changed();
        return true;
      case MotionEvent.ACTION_CANCEL:
        cancelGesture();
        return false;
      default:
        return gesture;
    }
  }

  void cancelHold() {
    if (held) {
      controller.speed(originalSpeed, false);
      held = false;
    }
  }

  void cancelGesture() {
    handler.removeCallbacks(hold);
    gesture = false;
    gestureFeedback.hide();
    cancelHold();
  }

  void close() {
    cancelGesture();
    handler.removeCallbacksAndMessages(null);
    video.setPlayer(null);
    controller.setListener(null);
  }
}
