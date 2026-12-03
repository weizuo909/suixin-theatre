package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;

import android.Manifest;
import android.app.AlertDialog;
import android.app.UiModeManager;
import android.content.*;
import android.content.pm.*;
import android.content.res.Configuration;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.fragment.app.*;
import androidx.lifecycle.ViewModelProvider;
import java.util.*;
import java.util.function.IntConsumer;

/** Native phone/TV shell. View navigation never replaces an active playback engine. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class TheatreActivity extends FragmentActivity {
  static final int CONTENT_ID = 0x1800001;
  static final String[] MODULES = {"首页", "短剧", "电视剧", "电影", "TV直播", "新闻播报", "我的", "查找", "设置"};
  static final String[] TV_NAV = {"首页", "短剧", "电视剧", "电影", "我的", "查找", "设置"};
  static final String[] PHONE_NAV = {"首页", "短剧", "电视剧", "电影", "我的"};
  TheatreModel model;
  TheatreUi ui;
  PlayerScreen screen;
  FrameLayout root, content, full;
  View playerReturnFocus;
  LiveChannelDrawer liveDrawer;
  LinearLayout shell, nav;
  TextView toolbarClock;
  boolean clockRunning;
  boolean fullscreen, orientationLocked, restoreContentFocus, navigating;
  final Runnable clockTick =
      new Runnable() {
        public void run() {
          updateClock();
          if (clockRunning) main.postDelayed(this, 1000 - System.currentTimeMillis() % 1000);
        }
      };

  void updateClock() {
    if (toolbarClock != null) {
      String value = new java.text.SimpleDateFormat("HH:mm", Locale.CHINA).format(new Date());
      if (!value.contentEquals(toolbarClock.getText())) toolbarClock.setText(value);
    }
  }

  void startClock() {
    if (!ui.tv || clockRunning) return;
    clockRunning = true;
    main.post(clockTick);
  }

  void stopClock() {
    clockRunning = false;
    main.removeCallbacks(clockTick);
  }

  AlertDialog popup;
  RequestScope navigationTask;
  EditText voiceInput;
  OfflineVoiceService voiceService;
  boolean voiceBound, voiceRequested, tvSpeechActive;
  boolean voiceChannels, offlineVoiceActive;
  long voiceGeneration;
  int nextSpeechRequest = TvSpeechSearch.REQUEST_CODE, pendingSpeechRequest;
  java.util.function.Consumer<List<String>> voiceResult;
  TvSpeechSession systemSpeech;
  VoiceListeningSheet voiceSheet;
  SourceOrientation sourceOrientation;
  OrientationCatalog originalOrientation;
  final Handler main = new Handler(Looper.getMainLooper());

  @Override
  public void onCreate(Bundle saved) {
    super.onCreate(saved);
    model = new ViewModelProvider(this).get(TheatreModel.class);
    if (saved != null) {
      model.module = saved.getString("module", model.module);
      model.search = saved.getString("search", model.search);
      model.searchType = saved.getString("searchType", model.searchType);
      Bundle filters = saved.getBundle("filters");
      if (filters != null)
        for (String key : filters.keySet()) model.filters.put(key, filters.getStringArray(key));
      Bundle focus = saved.getBundle("focus");
      if (focus != null)
        for (String key : focus.keySet()) model.focus.put(key, focus.getString(key));
      Bundle positions = saved.getBundle("scroll");
      if (positions != null)
        for (String key : positions.keySet()) model.scroll.put(key, positions.getParcelable(key));
    }
    boolean tv =
        ((UiModeManager) getSystemService(UI_MODE_SERVICE)).getCurrentModeType()
            == Configuration.UI_MODE_TYPE_TELEVISION;
    ui = new TheatreUi(this, tv);
    setTheme(ui.dark ? R.style.AppThemeDark : R.style.AppThemeLight);
    originalOrientation = new OrientationCatalog(getSharedPreferences("video_orientation", 0));
    originalOrientation.seed(this);
    sourceOrientation =
        new SourceOrientation(
            model.repo.sources,
            model.repo.web,
            originalOrientation,
            getSharedPreferences("source_orientation", 0));
    orientationLocked = getPreferences(MODE_PRIVATE).getBoolean("direction_locked", false);
    content = new FrameLayout(this);
    content.setId(CONTENT_ID);
    screen = new PlayerScreen(this);
    buildShell();
    getSupportFragmentManager()
        .addOnBackStackChangedListener(
            () -> {
              restoreContentFocus = true;
              updateNav();
            });
    if (saved == null)
      open(getIntent().getBooleanExtra("open_live", false) ? "TV直播" : model.module);
    else {
      fullscreen =
          saved.getBoolean("fullscreen", false)
              && model.playback.player != null
              && model.playback.state != PlaybackController.State.IDLE;
      if (fullscreen) playerFullscreen();
    }
    if (android.os.Build.VERSION.SDK_INT >= 33)
      getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, this::back);
    applyOrientation();
  }

  void buildShell() {
    if (liveDrawer != null) {
      liveDrawer.close();
      liveDrawer = null;
    }
    if (content.getParent() != null) ((ViewGroup) content.getParent()).removeView(content);
    if (screen.getParent() != null) ((ViewGroup) screen.getParent()).removeView(screen);
    ui = new TheatreUi(this, ui.tv);
    root = new FrameLayout(this);
    root.setBackground(ui.pageBackground());
    shell = ui.column();
    root.addView(shell, new FrameLayout.LayoutParams(-1, -1));
    nav = ui.row();
    nav.setBackground(ui.chromeBackground());
    if (ui.tv) {
      buildNavigation();
      LinearLayout topbar = ui.row();
      topbar.setBackground(ui.chromeBackground());
      topbar.addView(nav, new LinearLayout.LayoutParams(0, -1, 1));
      toolbarClock = ui.text("", 14, true);
      toolbarClock.setGravity(Gravity.CENTER);
      toolbarClock.setContentDescription("本机时间");
      toolbarClock.setPadding(ui.dp(4), 0, ui.dp(12), 0);
      topbar.addView(toolbarClock, new LinearLayout.LayoutParams(ui.dp(60), -1));
      shell.addView(topbar, new LinearLayout.LayoutParams(-1, ui.dp(45)));
      updateClock();
    } else toolbarClock = null;
    shell.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
    if (!ui.tv) {
      buildNavigation();
      shell.addView(nav, new LinearLayout.LayoutParams(-1, ui.dp(64)));
    }
    full = new FrameLayout(this);
    full.setVisibility(View.GONE);
    root.addView(full, new FrameLayout.LayoutParams(-1, -1));
    setContentView(root);
    androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
    androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(
        root,
        (view, insets) -> {
          androidx.core.graphics.Insets bars =
              insets.getInsets(
                  androidx.core.view.WindowInsetsCompat.Type.systemBars()
                      | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
          int keyboard = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime()).bottom;
          shell.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, keyboard));
          androidx.core.graphics.Insets cutout =
              insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.displayCutout());
          // Video draws edge to edge; only player controls stay clear of a camera cutout.
          full.setPadding(0, 0, 0, 0);
          screen.setSafeInsets(cutout.left, cutout.top, cutout.right, cutout.bottom);
          return insets;
        });
    androidx.core.view.ViewCompat.requestApplyInsets(root);
    getWindow().setStatusBarColor(ui.BG);
    getWindow().setNavigationBarColor(ui.SHELL);
    if (!fullscreen) applyNormalSystemBars();
    if (Build.VERSION.SDK_INT >= 28) {
      WindowManager.LayoutParams window = getWindow().getAttributes();
      window.layoutInDisplayCutoutMode =
          WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
      getWindow().setAttributes(window);
    }
    screen.buildControls();
    if (fullscreen) {
      shell.setVisibility(View.GONE);
      full.setVisibility(View.VISIBLE);
      screen.attach(full);
    }
    updateNav();
  }

  void buildNavigation() {
    if (ui.tv) {
      LinearLayout brand = ui.row();
      brand.setPadding(ui.dp(12), 0, ui.dp(15), 0);
      brand.addView(ui.icon("146d6.svg", 25));
      brand.addView(ui.text(" 随心剧场", 17, true));
      nav.addView(brand);
    }
    String[] names = ui.tv ? TV_NAV : PHONE_NAV;
    String[] icons = {"e1c89.svg", "8e37b.svg", "a8245.svg", "380e2.svg", "51ef1.svg"};
    for (int i = 0; i < names.length; i++) {
      String name = names[i];
      LinearLayout item = ui.column();
      item.setTag(name);
      item.setGravity(ui.tv ? Gravity.CENTER : Gravity.TOP | Gravity.CENTER_HORIZONTAL);
      if (!ui.tv) item.setPadding(0, ui.dp(9), 0, 0);
      item.setFocusable(true);
      item.setClickable(true);
      item.setBackground(ui.tv ? ui.tvNavigationSurface() : ui.selectable(0x00000000));
      item.setContentDescription(name);
      item.setOnClickListener(v -> open(name));
      if (!ui.tv) {
        item.addView(ui.icon(icons[i], 22));
        ui.gap(item, 5);
      }
      TextView text = ui.text(ui.tv && name.equals("TV直播") ? "电视直播" : name,
          ui.tv ? 14 : 12, ui.tv);
      text.setGravity(Gravity.CENTER);
      text.setSingleLine();
      item.addView(text, new LinearLayout.LayoutParams(-1, ui.tv ? -2 : ui.dp(21)));
      if (ui.tv) {
        View underline = new View(this);
        underline.setBackgroundColor(ui.BLUE);
        LinearLayout.LayoutParams underlineSize = new LinearLayout.LayoutParams(-1, ui.dp(2));
        underlineSize.topMargin = ui.dp(5);
        item.addView(underline, underlineSize);
      }
      nav.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
    }
  }

  void applyNormalSystemBars() {
    getWindow()
        .getDecorView()
        .setSystemUiVisibility(
            ui.dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
  }

  String visibleModule() {
    Fragment f = getSupportFragmentManager().findFragmentById(CONTENT_ID);
    if (f instanceof HubFragment && f.getArguments() != null)
      return f.getArguments().getString("module", model.module);
    if (f instanceof LiveFragment) return "TV直播";
    if (f instanceof SettingsFragment) return "设置";
    return model.module;
  }

  void updateNav() {
    String active = visibleModule();
    if (ui.tv && (active.equals("TV直播") || active.equals("新闻播报"))) active = "首页";
    String[] normal = {"e1c89.svg", "8e37b.svg", "a8245.svg", "380e2.svg", "51ef1.svg"};
    String[] selected = {"c7cbd.svg", "ce07c.svg", "91278.svg", "e9d94.svg", "96e6a.svg"};
    for (int i = 0; i < nav.getChildCount(); i++) {
      View v = nav.getChildAt(i);
      boolean current = active.equals(v.getTag());
      v.setSelected(current);
      if (ui.tv && v.getTag() instanceof String && v instanceof LinearLayout) {
        LinearLayout tab = (LinearLayout) v;
        tab.setBackground(ui.tvNavigationSurface());
        ((TextView) tab.getChildAt(0))
            .setTextColor(current ? ui.BLUE : ui.MUTED);
        tab.getChildAt(1).setVisibility(current ? View.VISIBLE : View.INVISIBLE);
      }
      if (!ui.tv && v instanceof LinearLayout) {
        LinearLayout item = (LinearLayout) v;
        item.setBackgroundColor(ui.SHELL);
        ImageView icon = (ImageView) item.getChildAt(0);
        icon.setImageDrawable(ui.icon(current ? selected[i] : normal[i], 22).getDrawable());
        icon.setColorFilter(current ? ui.BLUE : ui.MUTED, android.graphics.PorterDuff.Mode.SRC_IN);
        TextView label = (TextView) item.getChildAt(2);
        label.setTextColor(current ? ui.BLUE : ui.MUTED);
        TheatreTypography.apply(label, current);
      }
    }
  }

  void open(String module) {
    if (navigating) return;
    navigating = true;
    try {
      openPage(module);
    } finally {
      navigating = false;
    }
  }

  private void openPage(String module) {
    FragmentManager fm = getSupportFragmentManager();
    if (isFinishing() || fm.isStateSaved()) return;
    fm.executePendingTransactions();
    cancelVoice();
    if (fullscreen) {
      closeLiveChannels();
      playerReturnFocus = null;
      fullscreen = false;
      full.setVisibility(View.GONE);
      shell.setVisibility(View.VISIBLE);
      applyNormalSystemBars();
      if (!module.equals("TV直播")) model.playback.stop();
    }
    if (!module.equals("TV直播") && model.playback.live) model.playback.stop();
    if (navigationTask != null) navigationTask.cancel();
    String previous = visibleModule();
    if (previous.equals(module)
        && getSupportFragmentManager().findFragmentById(CONTENT_ID) != null) {
      updateNav();
      if (ui.tv && module.equals("TV直播")) {
        playerFullscreen();
        screen.changed();
      }
      return;
    }
    boolean primary =
        ui.tv ? Arrays.asList(TV_NAV).contains(module) : Arrays.asList(PHONE_NAV).contains(module);
    Fragment f =
        module.equals("TV直播")
            ? new LiveFragment()
            : module.equals("设置") ? new SettingsFragment() : HubFragment.create(module);
    if (primary) fm.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
    FragmentTransaction tx = fm.beginTransaction().replace(CONTENT_ID, f, module);
    if (!primary) tx.addToBackStack(module);
    if (primary) model.module = module;
    restoreContentFocus = false;
    tx.commit();
    fm.executePendingTransactions();
    updateNav();
    if (ui.tv && module.equals("TV直播")) {
      playerFullscreen();
      screen.changed();
    }
  }

  boolean switchTvTab(int direction) {
    if (!ui.tv || fullscreen || nav == null) return false;
    View tab = nav.findFocus();
    if (tab == null) tab = getCurrentFocus();
    while (tab != null && tab.getParent() != nav) {
      if (!(tab.getParent() instanceof View)) return false;
      tab = (View) tab.getParent();
    }
    if (tab == null || !(tab.getTag() instanceof String)) return false;
    int index = Arrays.asList(TV_NAV).indexOf(tab.getTag());
    int next = index + direction;
    if (index < 0) return false;
    if (next < 0 || next >= TV_NAV.length) return true;
    String target = TV_NAV[next];
    View destination = nav.findViewWithTag(target);
    if (destination != null) destination.requestFocus();
    return true;
  }

  void showDetail(Content card) {
    FragmentManager fm = getSupportFragmentManager();
    if (isFinishing() || fm.isStateSaved()) return;
    fm.executePendingTransactions();
    if (navigationTask != null) navigationTask.cancel();
    Fragment current = fm.findFragmentById(CONTENT_ID);
    if (current instanceof DetailFragment
        && ((DetailFragment) current).content != null
        && ((DetailFragment) current).content.key.equals(card.key)) return;
    fm.beginTransaction()
        .replace(CONTENT_ID, DetailFragment.create(card), "详情")
        .addToBackStack("详情")
        .commit();
    fm.executePendingTransactions();
  }

  void resume(Content card) {
    if (navigationTask != null) navigationTask.cancel();
    navigationTask =
        model.repo.detail(
            card,
            new CatalogRepository.Callback<>() {
              public void result(Content detail) {
                navigationTask =
                    model.repo.resume(
                        detail,
                        new CatalogRepository.Callback<>() {
                          public void result(AppDatabase.Record progress) {
                            play(
                                detail,
                                progress == null
                                    ? 0
                                    : detail.episodeIndex(progress.episodeId, progress.episode),
                                progress == null ? 0 : progress.position);
                          }

                          public void error(String error) {
                            toast(error);
                            showDetail(detail);
                          }
                        });
              }

              public void error(String error) {
                toast(error);
                showDetail(card);
              }
            });
  }

  void play(Content item, int episode, long position) {
    cancelVoice();
    if (item.episodes.isEmpty()) {
      showDetail(item);
      return;
    }
    model.playback.play(item, episode, position);
    playerFullscreen();
  }

  void playerFullscreen() {
    if (!fullscreen) playerReturnFocus = content.findFocus();
    fullscreen = true;
    full.setVisibility(View.VISIBLE);
    shell.setVisibility(View.GONE);
    screen.attach(full);
    screen.showControls();
    full.setFocusable(true);
    full.setFocusableInTouchMode(true);
    full.requestFocus();
    getWindow()
        .getDecorView()
        .setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    applyOrientation();
  }

  void showLiveChannels(boolean focusSearch) {
    if (!ui.tv || !fullscreen || !visibleModule().equals("TV直播")) return;
    if (liveDrawer == null) {
      liveDrawer = new LiveChannelDrawer(this);
      FrameLayout.LayoutParams size = new FrameLayout.LayoutParams(ui.dp(410), -1, Gravity.START);
      size.topMargin = ui.dp(44);
      full.addView(liveDrawer, size);
    }
    liveDrawer.focusSearch(focusSearch);
  }

  void closeLiveChannels() {
    if (liveDrawer == null) return;
    cancelVoice();
    liveDrawer.close();
    full.removeView(liveDrawer);
    liveDrawer = null;
    if (fullscreen) {
      full.requestFocus();
      screen.showControls();
    }
  }

  void exitPlayerFullscreen() {
    if (!fullscreen) return;
    if (ui.tv && visibleModule().equals("TV直播")) {
      returnTvHome("TV直播");
      return;
    }
    closeLiveChannels();
    // Restoring the shell may focus its first tab; that is not a user navigation request.
    boolean wasNavigating = navigating;
    navigating = true;
    try {
      fullscreen = false;
      shell.setVisibility(View.VISIBLE);
      full.setVisibility(View.GONE);
    } finally {
      navigating = wasNavigating;
    }
    applyNormalSystemBars();
    if (model.playback.live) {
      Fragment f = getSupportFragmentManager().findFragmentById(CONTENT_ID);
      if (f instanceof LiveFragment) ((LiveFragment) f).attachPlayer();
      else open("TV直播");
    } else {
      model.playback.stop();
      model.refreshLibrary();
    }
    applyOrientation();
    restoreContentFocus = true;
    View target = playerReturnFocus;
    playerReturnFocus = null;
    if (ui.tv && target != null && target.isAttachedToWindow()) target.requestFocus();
  }

  void back() {
    if (voiceRequested || tvSpeechActive || voiceSheet != null) {
      cancelVoice();
      return;
    }
    if (popup != null && popup.isShowing()) {
      popup.dismiss();
      return;
    }
    if (liveDrawer != null) {
      closeLiveChannels();
      return;
    }
    if (fullscreen) {
      exitPlayerFullscreen();
      return;
    }
    if (ui.tv && (visibleModule().equals("TV直播") || visibleModule().equals("新闻播报"))) {
      returnTvHome(visibleModule());
      return;
    }
    if (navigationTask != null) {
      navigationTask.cancel();
      navigationTask = null;
    }
    cancelVoice();
    FragmentManager fm = getSupportFragmentManager();
    if (fm.getBackStackEntryCount() > 0) {
      if (model.playback.live) model.playback.stop();
      fm.popBackStackImmediate();
      restoreContentFocus = true;
      return;
    }
    if (!visibleModule().equals("首页")) {
      open("首页");
      return;
    }
    model.playback.stop();
    finish();
  }

  void returnTvHome(String entry) {
    cancelVoice();
    if (popup != null && popup.isShowing()) popup.dismiss();
    model.playback.stop();
    model.focus.put("home:return", entry);
    open("首页");
    applyOrientation();
    root.post(() -> {
      if (!fullscreen && visibleModule().equals("首页")) {
        View destination = content.findViewWithTag("home-quick:" + entry);
        if (destination != null) destination.requestFocus();
      }
    });
  }

  @android.annotation.SuppressLint("MissingSuperCall")
  @Override
  public void onBackPressed() {
    back();
  }

  void chooseEpisodes() {
    Content c = model.playback.content;
    if (c == null) return;
    LinearLayout body = ui.column(), groups = ui.row(), items = ui.column();
    final int[] page = {model.playback.episode / 20};
    Runnable fill =
        () -> {
          items.removeAllViews();
          GridLayout grid = new GridLayout(this);
          int cols = ui.tv ? 8 : 4;
          grid.setColumnCount(cols);
          items.addView(grid);
          for (int i = page[0] * 20; i < Math.min(c.episodes.size(), (page[0] + 1) * 20); i++) {
            final int index = i;
            TextView b =
                ui.button(
                    c.episodes.get(i).name,
                    () -> {
                      popup.dismiss();
                      play(c, index, 0);
                    });
            b.setSelected(i == model.playback.episode);
            GridLayout.LayoutParams p = new GridLayout.LayoutParams();
            p.width = 0;
            p.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            p.setMargins(3, 3, 3, 3);
            grid.addView(b, p);
          }
        };
    for (int i = 0; i < c.episodes.size(); i += 20) {
      int p = i / 20;
      groups.addView(
          ui.button(
              (i + 1) + "－" + Math.min(c.episodes.size(), i + 20),
              () -> {
                page[0] = p;
                fill.run();
              }));
    }
    body.addView(ui.horizontal(groups));
    body.addView(items);
    fill.run();
    dialog("选择剧集", body);
  }

  void toggleOrientation() {
    orientationLocked = !orientationLocked;
    getPreferences(0).edit().putBoolean("direction_locked", orientationLocked).apply();
    applyOrientation();
    screen.buildControls();
  }

  void applyOrientation() {
    if (ui.tv) {
      setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
      return;
    }
    setRequestedOrientation(
        orientationLocked
            ? ActivityInfo.SCREEN_ORIENTATION_LOCKED
            : ActivityInfo.SCREEN_ORIENTATION_FULL_USER);
  }

  String orientationDirection(String filter) {
    String wanted = filter.equals("竖屏") ? "portrait" : filter.equals("横屏") ? "landscape" : "";
    if (ui.tv && getSharedPreferences("preferences", 0).getBoolean("tv_landscape_only", false))
      wanted = "landscape";
    return wanted;
  }

  String orientationState(List<Content> items, String filter) {
    String wanted = orientationDirection(filter);
    if (wanted.isEmpty() || items.isEmpty()) return "";
    int unknown = 0, pending = 0, matched = 0;
    for (Content item : items) {
      String known = sourceOrientation.known(item.raw);
      if (known.equals(wanted)) matched++;
      else if (known.equals(OrientationCatalog.UNKNOWN)) {
        unknown++;
        if (sourceOrientation.pending.contains(SourceOrientation.key(item.raw))) pending++;
      }
    }
    String direction = wanted.equals("landscape") ? "横屏" : "竖屏";
    if (pending > 0)
      return "方向识别中 · " + pending + " 项正在处理 · 已识别 " + matched + " 项" + direction + "内容";
    if (unknown > 0 && originalOrientation.paused) return "方向识别已暂停 · 待识别 " + unknown + " 项";
    if (unknown > 0)
      return "仍有 "
          + unknown
          + " 项方向未知，刷新可重试"
          + (matched == 0 ? " · 暂无已识别的" + direction + "内容" : "");
    return matched == 0 ? "暂无已识别的" + direction + "内容" : "已识别 " + matched + " 项" + direction + "内容";
  }

  boolean acceptOrientation(Content c, String filter) {
    String wanted = orientationDirection(filter);
    if (wanted.isEmpty()) return true;
    String known = sourceOrientation.known(c.raw);
    if (known.equals("unknown"))
      sourceOrientation.request(
          c.raw,
          () ->
              main.post(
                  () -> {
                    Fragment f = getSupportFragmentManager().findFragmentById(CONTENT_ID);
                    if (f instanceof HubFragment) {
                      HubFragment h = (HubFragment) f;
                      for (TheatreModel.Listing listing : new ArrayList<>(h.observed))
                        listing.state.setValue(listing);
                    }
                  }));
    return wanted.equals(known);
  }

  void openNewsLive() {
    model.focus.put("live:requested", "CCTV13");
    open("TV直播");
  }

  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    setIntent(intent);
    if (intent.getBooleanExtra("open_live", false)) open("TV直播");
  }

  void select(String title, String[] labels, int checked, IntConsumer action) {
    popup =
        new AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(
                labels,
                checked,
                (d, index) -> {
                  d.dismiss();
                  action.accept(index);
                })
            .setNegativeButton("取消", null)
            .create();
    popup.show();
    ui.applyDialogTypography(popup.getWindow().getDecorView());
  }

  void dialog(String title, View view) {
    popup =
        new AlertDialog.Builder(this)
            .setTitle(title)
            .setView(view)
            .setNegativeButton("关闭", null)
            .create();
    popup.show();
    ui.applyDialogTypography(popup.getWindow().getDecorView());
  }

  void openSourcePage(android.net.Uri uri) {
    try {
      startActivity(new Intent(Intent.ACTION_VIEW, uri));
    } catch (ActivityNotFoundException unavailable) {
      toast("这台设备没有可打开网页的应用");
    }
  }

  void toast(String text) {
    Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
  }

  void clearLibrary(String bucket) {
    popup =
        new AlertDialog.Builder(this)
            .setTitle(bucket.equals("favorites") ? "清除收藏" : "清除观看记录")
            .setMessage("只删除所选记录，视频缓存、其他资料和设置保留。")
            .setNegativeButton("取消", null)
            .setPositiveButton(
                "清除",
                (d, w) ->
                    model.repo.clear(
                        bucket,
                        new CatalogRepository.Callback<>() {
                          public void result(Boolean done) {
                            model.refreshLibrary();
                            toast("已清除");
                          }

                          public void error(String m) {
                            toast(m);
                          }
                        }))
            .create();
    popup.show();
    ui.applyDialogTypography(popup.getWindow().getDecorView());
  }

  void removeLibrary(String bucket, Content content) {
    popup =
        new AlertDialog.Builder(this)
            .setTitle(bucket.equals("favorites") ? "取消收藏" : "删除观看记录")
            .setMessage("删除《" + content.title + "》的这条记录。视频缓存及其他记录保留。")
            .setNegativeButton("取消", null)
            .setPositiveButton(
                "删除",
                (d, w) ->
                    model.repo.remove(
                        bucket,
                        content,
                        new CatalogRepository.Callback<>() {
                          public void result(Boolean done) {
                            model.refreshLibrary();
                            toast("记录已删除");
                          }

                          public void error(String message) {
                            toast(message);
                          }
                        }))
            .create();
    popup.show();
    ui.applyDialogTypography(popup.getWindow().getDecorView());
  }

  void clearCache() {
    Set<String> protectedKeys = model.playback.protectedCacheKeys();
    popup =
        new AlertDialog.Builder(this)
            .setTitle("清理视频缓存")
            .setMessage("清理未在使用的视频文件与分片。当前播放和即将播放的数据受保护；收藏、历史、图片、设置和离线语音模型保留。")
            .setNegativeButton("取消", null)
            .setPositiveButton(
                "清理",
                (d, w) -> {
                  toast("正在清理缓存");
                  model.playback.cache.clean(
                      true,
                      protectedKeys,
                      new CatalogRepository.Callback<>() {
                        public void result(Long freed) {
                          toast(
                              String.format(Locale.CHINA, "已清理 %.1f MiB 视频缓存", freed / 1048576.0));
                          Fragment visible =
                              getSupportFragmentManager().findFragmentById(CONTENT_ID);
                          if (visible instanceof SettingsFragment)
                            ((SettingsFragment) visible).stats();
                        }

                        public void error(String m) {
                          toast(m);
                        }
                      });
                })
            .create();
    popup.show();
    ui.applyDialogTypography(popup.getWindow().getDecorView());
  }

  /** Keep the model ready while this activity is visible; no microphone is opened here. */
  void warmVoice() {
    if (!BuildConfig.BUNDLED_OFFLINE_VOICE) return;
    if (voiceBound) {
      if (voiceService != null) voiceService.warmUp();
      return;
    }
    voiceBound =
        bindService(
            new Intent(this, OfflineVoiceService.class), voiceConnection, Context.BIND_AUTO_CREATE);
    if (!voiceBound && voiceSheet != null) voiceSheet.showError("语音服务暂不可用，请重试");
  }

  void voice(EditText input) {
    voice(input, false, null);
  }

  void voice(EditText input, boolean channels, java.util.function.Consumer<List<String>> result) {
    if (voiceRequested || voiceSheet != null || tvSpeechActive) return;
    voiceGeneration++;
    voiceInput = input;
    voiceChannels = channels;
    voiceResult = result;
    voiceRequested = true;
    model.playback.speech(true);
    if (ui.tv || !BuildConfig.BUNDLED_OFFLINE_VOICE) {
      try {
        tvSpeechActive = true;
        pendingSpeechRequest = nextSpeechRequest++;
        launchSystemSpeech(TvSpeechSearch.request(channels), pendingSpeechRequest);
        android.util.Log.i("TheatreVoice", "provider=system_activity");
        return;
      } catch (ActivityNotFoundException | SecurityException missing) {
        tvSpeechActive = false;
        android.util.Log.w("TheatreVoice", "System speech activity unavailable: " + missing.getClass().getSimpleName(), missing);
      }
    }
    requestVoiceMicrophone();
  }

  void launchSystemSpeech(Intent request, int code) {
    startActivityForResult(request, code);
  }

  private void requestVoiceMicrophone() {
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        != PackageManager.PERMISSION_GRANTED) {
      requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 180);
      return;
    }
    startAvailableVoice();
  }

  private void showVoiceSheet() {
    if (voiceSheet != null) return;
    voiceSheet = new VoiceListeningSheet(this, ui, this::cancelVoice, voiceChannels);
    voiceSheet.show();
  }

  TvSpeechSession createSystemSpeech(TvSpeechSession.Callback callback) {
    return TvSpeechSession.create(this, TvSpeechSearch.request(voiceChannels), callback);
  }

  void startAvailableVoice() {
    final long generation = voiceGeneration;
    if (!voiceRequested) return;
    showVoiceSheet();
    if (ui.tv || !BuildConfig.BUNDLED_OFFLINE_VOICE) {
      try {
        systemSpeech = createSystemSpeech(new TvSpeechSession.Callback() {
          public void state(String value) {
            if (generation == voiceGeneration && voiceSheet != null) voiceSheet.showServiceState(value);
          }
          public void level(float value) {
            if (generation == voiceGeneration && voiceSheet != null) voiceSheet.setAudioLevel(value);
          }
          public void result(List<String> candidates) {
            if (generation == voiceGeneration) acceptVoice(candidates);
          }
          public void error(String message, boolean startupFailure) {
            if (generation != voiceGeneration) return;
            systemSpeech = null;
            android.util.Log.w("TheatreVoice", message);
            if (startupFailure) startOfflineVoice();
            else voiceError(message);
          }
        });
        if (systemSpeech != null) {
          android.util.Log.i("TheatreVoice", "provider=system_service");
          systemSpeech.start();
          return;
        }
      } catch (RuntimeException failure) {
        android.util.Log.w("TheatreVoice", "Cannot create system recognition service", failure);
      }
    }
    startOfflineVoice();
  }

  void startOfflineVoice() {
    if (!voiceRequested) return;
    if (!BuildConfig.BUNDLED_OFFLINE_VOICE) {
      voiceError("设备没有可用的语音识别服务，请改用文字搜索");
      return;
    }
    if (systemSpeech != null) { systemSpeech.cancel(); systemSpeech = null; }
    offlineVoiceActive = true;
    showVoiceSheet();
    android.util.Log.i("TheatreVoice", "provider=offline");
    voiceSheet.showPreparing(voiceService != null && voiceService.isReady());
    warmVoice();
    if (voiceService != null) startVoiceCapture();
    else if (!voiceBound) voiceError("应用内语音服务未能启动，请重试");
  }

  void voiceError(String message) {
    model.playback.speech(false);
    if (voiceSheet != null) voiceSheet.showError(message);
    else toast(message);
  }

  void acceptVoice(List<String> candidates) {
    EditText target = voiceInput;
    java.util.function.Consumer<List<String>> result = voiceResult;
    cancelVoice();
    if (target == null || !target.isAttachedToWindow() || candidates.isEmpty()) return;
    String text = candidates.get(0);
    target.setText(text);
    target.setSelection(text.length());
    if (result != null) result.accept(candidates);
    else target.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
  }

  void startVoiceCapture() {
    if (!voiceRequested || !offlineVoiceActive || voiceSheet == null || voiceService == null) return;
    final long generation = voiceGeneration;
    voiceService.start(
        new OfflineVoiceService.Listener() {
          public void state(String value) {
            if (generation == voiceGeneration && voiceSheet != null) voiceSheet.showServiceState(value);
          }

          public void level(float value) {
            if (generation == voiceGeneration && voiceSheet != null) voiceSheet.setAudioLevel(value);
          }

          public void result(String text) {
            if (generation == voiceGeneration) acceptVoice(Collections.singletonList(text));
          }

          public void error(String value) {
            if (generation == voiceGeneration) voiceError(value);
          }
        });
  }

  final ServiceConnection voiceConnection =
      new ServiceConnection() {
        public void onServiceConnected(ComponentName name, IBinder binder) {
          if (!voiceBound) return;
          if (!(binder instanceof OfflineVoiceService.LocalBinder)) {
            try {
              unbindService(voiceConnection);
            } catch (IllegalArgumentException ignored) {
            }
            voiceBound = false;
            voiceRequested = false;
            if (model != null) model.playback.speech(false);
            if (voiceSheet != null) voiceSheet.showError("语音服务连接失败，请重试");
            return;
          }
          voiceService = ((OfflineVoiceService.LocalBinder) binder).service();
          voiceService.warmUp();
          if (voiceRequested) startVoiceCapture();
        }

        public void onServiceDisconnected(ComponentName name) {
          voiceService = null;
          voiceRequested = false;
          if (voiceSheet != null) voiceSheet.showError("语音会话已中断，请关闭后重试");
          if (model != null) model.playback.speech(false);
        }
      };

  void cancelVoice() {
    voiceGeneration++;
    tvSpeechActive = false;
    voiceRequested = false;
    offlineVoiceActive = false;
    voiceResult = null;
    TvSpeechSession closingSystem = systemSpeech;
    systemSpeech = null;
    if (closingSystem != null) closingSystem.cancel();
    if (voiceService != null) voiceService.cancel();
    voiceInput = null;
    VoiceListeningSheet closing = voiceSheet;
    voiceSheet = null;
    if (closing != null && closing.isShowing()) closing.dismiss();
    if (model != null) model.playback.speech(false);
  }

  @Override
  protected void onActivityResult(int requestCode, int resultCode, Intent data) {
    super.onActivityResult(requestCode, resultCode, data);
    if (requestCode != pendingSpeechRequest || !tvSpeechActive) return;
    List<String> spoken = resultCode == RESULT_OK
        ? TvSpeechSearch.results(data == null ? null : data.getExtras()) : Collections.emptyList();
    if (!spoken.isEmpty()) acceptVoice(spoken);
    else {
      String noun = voiceChannels ? "频道名称" : "作品名称";
      cancelVoice();
      if (resultCode == RESULT_OK) toast("没有识别出" + noun + "，请重试或输入文字");
    }
  }

  void releaseVoice() {
    // The system recognizer takes foreground focus; keep its pending input until its result returns.
    if (!tvSpeechActive) cancelVoice();
    else if (voiceService != null) voiceService.cancel();
    if (voiceBound) {
      unbindService(voiceConnection);
      voiceBound = false;
    }
    voiceService = null;
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
    super.onRequestPermissionsResult(code, permissions, results);
    if (code == 180) {
      EditText input = voiceInput;
      if (results.length > 0
          && results[0] == PackageManager.PERMISSION_GRANTED
          && input != null
          && input.isAttachedToWindow() && voiceRequested) startAvailableVoice();
      else {
        cancelVoice();
        toast("未取得麦克风权限，仍可输入文字搜索");
      }
    }
  }

  @android.annotation.SuppressLint("RestrictedApi")
  @Override
  public boolean dispatchKeyEvent(KeyEvent event) {
    if (ui != null && ui.tv && !fullscreen && event.getAction() == KeyEvent.ACTION_DOWN
        && event.getRepeatCount() == 0
        && (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_LEFT
            || event.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT)
        && switchTvTab(event.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1)) return true;
    if (fullscreen && popup == null || fullscreen && popup != null && !popup.isShowing()) {
      int key = event.getKeyCode();
      if (event.getAction() == KeyEvent.ACTION_DOWN) {
        if (ui.tv && visibleModule().equals("TV直播") && key == KeyEvent.KEYCODE_MENU
            && event.getRepeatCount() == 0) {
          showLiveChannels(false);
          return true;
        }
        if (key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            || key == KeyEvent.KEYCODE_MEDIA_PLAY
            || key == KeyEvent.KEYCODE_MEDIA_PAUSE) {
          if (event.getRepeatCount() == 0) {
            boolean ready =
                model.playback.player != null && model.playback.player.getPlayWhenReady();
            if (key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                || key == KeyEvent.KEYCODE_MEDIA_PLAY && !ready
                || key == KeyEvent.KEYCODE_MEDIA_PAUSE && ready) model.playback.toggle();
          }
          return true;
        }
        if (ui.tv && getCurrentFocus() == full) {
          if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER) {
            if (event.getRepeatCount() == 0) model.playback.toggle();
            return true;
          }
          if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (!model.playback.live)
              model.playback.seek(
                  model.playback.position()
                      + (key == KeyEvent.KEYCODE_DPAD_RIGHT ? 10000 : -10000));
            return true;
          }
          if (key == KeyEvent.KEYCODE_DPAD_DOWN && event.getRepeatCount() == 0) {
            if (visibleModule().equals("TV直播")) showLiveChannels(false);
            else chooseEpisodes();
            return true;
          }
          if (key == KeyEvent.KEYCODE_DPAD_UP && event.getRepeatCount() == 0) {
            screen.showControls();
            screen.play.requestFocus();
            return true;
          }
        }
      }
    }
    return super.dispatchKeyEvent(event);
  }

  @Override
  public void onConfigurationChanged(Configuration config) {
    super.onConfigurationChanged(config);
    TheatreTheme updated = TheatreTheme.resolve(this, ui.tv);
    setTheme(updated.dark ? R.style.AppThemeDark : R.style.AppThemeLight);
    buildShell();
    Fragment f = getSupportFragmentManager().findFragmentById(CONTENT_ID);
    if (f != null) getSupportFragmentManager().beginTransaction().detach(f).commitNow();
    if (f != null) getSupportFragmentManager().beginTransaction().attach(f).commitNow();
    if (fullscreen) screen.attach(full);
  }

  void refreshAppearance() {
    onConfigurationChanged(getResources().getConfiguration());
  }

  @Override
  protected void onStart() {
    super.onStart();
    model.playback.foreground(true);
    warmVoice();
    startClock();
  }

  @Override
  protected void onStop() {
    stopClock();
    releaseVoice();
    model.playback.foreground(false);
    super.onStop();
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    Fragment f = getSupportFragmentManager().findFragmentById(CONTENT_ID);
    if (f instanceof HubFragment) ((HubFragment) f).saveView();
    out.putBoolean("fullscreen", fullscreen);
    out.putString("module", model.module);
    out.putString("search", model.search);
    out.putString("searchType", model.searchType);
    Bundle filters = new Bundle();
    for (Map.Entry<String, String[]> entry : model.filters.entrySet())
      filters.putStringArray(entry.getKey(), entry.getValue());
    out.putBundle("filters", filters);
    Bundle focus = new Bundle();
    for (Map.Entry<String, String> entry : model.focus.entrySet())
      focus.putString(entry.getKey(), entry.getValue());
    out.putBundle("focus", focus);
    Bundle scroll = new Bundle();
    for (Map.Entry<String, Parcelable> entry : model.scroll.entrySet())
      scroll.putParcelable(entry.getKey(), entry.getValue());
    out.putBundle("scroll", scroll);
    super.onSaveInstanceState(out);
  }

  @Override
  protected void onDestroy() {
    playerReturnFocus = null;
    if (navigationTask != null) navigationTask.cancel();
    if (liveDrawer != null) closeLiveChannels();
    releaseVoice();
    screen.close();
    sourceOrientation.close();
    originalOrientation.close();
    main.removeCallbacksAndMessages(null);
    super.onDestroy();
  }
}
