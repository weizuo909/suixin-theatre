package io.github.weizuo909.suixintheatre;

import android.content.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.annotation.*;
import androidx.fragment.app.Fragment;
import com.bumptech.glide.Glide;
import java.util.*;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class SettingsFragment extends Fragment {
  TheatreActivity host;
  TheatreUi ui;
  SharedPreferences prefs;
  LinearLayout root;
  TextView cacheSize;

  @Nullable
  public View onCreateView(
      @NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
    host = (TheatreActivity) requireActivity();
    ui = host.ui;
    prefs = host.model.playback.settings;
    root = ui.column();
    return root;
  }

  public void onViewCreated(@NonNull View view, @Nullable Bundle saved) {
    if (!ui.tv) {
      buildPhone();
      return;
    }
    LinearLayout header = ui.row();
    header.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
    if (!ui.tv) header.addView(ui.button("‹", host::back));
    header.addView(ui.text("设置", 25, true));
    root.addView(header);
    LinearLayout body = ui.column();
    body.setPadding(ui.dp(ui.tv ? 24 : 16), 0, ui.dp(ui.tv ? 24 : 16), ui.dp(24));
    ScrollView scroll = ui.scroll(body);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout layout = ui.tv ? ui.row() : ui.column();
    layout.setGravity(Gravity.TOP);
    body.addView(layout);
    LinearLayout middle = ui.column(), right = ui.column();
    if (ui.tv) {
      LinearLayout side = ui.section("通用设置");
      side.addView(ui.button("播放", () -> focusSection(middle.getChildAt(0))));
      side.addView(ui.button("画面", () -> focusSection(middle.getChildAt(2))));
      side.addView(ui.button("存储与关于", () -> focusSection(right.getChildAt(0))));
      layout.addView(side, new LinearLayout.LayoutParams(ui.dp(146), -2));
      layout.addView(middle, new LinearLayout.LayoutParams(0, -2, 1.6f));
      layout.addView(right, new LinearLayout.LayoutParams(0, -2, 1));
      middle.setPadding(ui.dp(12), 0, ui.dp(12), 0);
    } else {
      layout.addView(middle);
      layout.addView(right);
    }
    LinearLayout playback = ui.section("播放设置");
    middle.addView(playback);
    toggle(playback, "自动连播", "最后一集结束后停止", "auto_next", true);
    choice(playback, "默认清晰度", "quality", new String[] {"自动", "1080p", "720p"}, "自动");
    toggle(playback, "播放失败切换线路", "仅在同一节目或相同版本内尝试", "failover", true);
    playback.addView(
        ui.button(
            "音轨：自动 / 当前节目选择", () -> host.screen.tracks(androidx.media3.common.C.TRACK_TYPE_AUDIO)));
    toggle(playback, "可选字幕", "画面内字幕无法关闭", "subtitles", false);
    playback.addView(ui.button("点播倍速", () -> host.screen.speed()));
    ui.gap(middle, 12);
    LinearLayout picture = ui.section("画面设置");
    middle.addView(picture);
    choice(picture, "画面比例", "aspect", new String[] {"智能适配", "原始比例", "等比填充"}, "智能适配");
    if (ui.tv) toggle(picture, "仅看横屏内容", "只展示已经识别为横屏的节目", "tv_landscape_only", false);
    toggle(picture, "放大界面文字", "重新计算卡片与文字布局", "large_text", false);
    choice(picture, "界面主题", "theme", new String[] {TheatreTheme.AUTO, TheatreTheme.DARK, TheatreTheme.LIGHT}, TheatreTheme.AUTO);
    if (!ui.tv) ui.gap(right, 12);
    LinearLayout storage = ui.section("存储管理");
    right.addView(storage);
    cacheSize = ui.text("正在统计缓存…", 14, false);
    storage.addView(cacheSize);
    ui.gap(storage, 8);
    storage.addView(ui.text("视频与临时文件共用 500 MiB\n图片上限 100 MiB · 视频闲置 7 天清理", 12, false));
    ui.gap(storage, 12);
    storage.addView(ui.primary("清理视频缓存", host::clearCache));
    ui.gap(storage, 8);
    storage.addView(
        ui.button(
            "清理图片缓存",
            () -> {
              Glide.get(requireContext()).clearMemory();
              host.model.repo.submit(
                  host.model.repo.storage,
                  () -> {
                    Glide.get(host).clearDiskCache();
                    return true;
                  },
                  new CatalogRepository.Callback<>() {
                    public void result(Boolean done) {
                      host.toast("图片缓存已清理");
                      stats();
                    }

                    public void error(String m) {
                      host.toast(m);
                    }
                  });
            }));
    ui.gap(right, 12);
    LinearLayout about = ui.section("关于随心剧场");
    right.addView(about);
    about.addView(
        ui.text(
            "版本 " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")", 15, true));
    ui.gap(about, 8);
    about.addView(ui.text("直接连接内容来源\n收藏与观看记录保存在本机\n手机语音在设备内处理；电视系统语音可能联网", 13, false));
    ui.gap(about, 12);
    about.addView(ui.button("开源组件与许可", this::licenses));
    about.addView(
        ui.button(
            "数据恢复说明",
            () -> {
              TextView t =
                  ui.text(
                      "升级会保留旧资料备份。清理视频缓存不会删除收藏、历史和语音模型。恢复应使用相同签名、递增版本号的恢复安装包；请保留原应用数据。", 15, false);
              host.dialog("资料保留与恢复", t);
            }));
    stats();
  }

  void buildPhone() {
    FrameLayout header = new FrameLayout(ui.context);
    TextView title = ui.text("设置", 18, true);
    title.setGravity(Gravity.CENTER);
    header.addView(title, new FrameLayout.LayoutParams(-1, -1));
    header.addView(
        ui.iconButton("76f89.svg", "返回", host::back),
        new FrameLayout.LayoutParams(
            ui.dp(44), ui.dp(44), Gravity.START | Gravity.CENTER_VERTICAL));
    root.addView(header, new LinearLayout.LayoutParams(-1, ui.dp(56)));
    LinearLayout body = ui.column();
    body.setPadding(ui.dp(9), ui.dp(14), ui.dp(9), ui.dp(16));
    root.addView(ui.scroll(body), new LinearLayout.LayoutParams(-1, 0, 1));

    LinearLayout play = phoneGroup(ui, "播放", "5db3c.svg");
    ui.add(body, play);
    phoneToggle(play, "自动连播", "播完自动播放下一集，末集停止", "auto_next", true);
    phoneChoice(
        play, "默认清晰度", "优先选择节目实际可用清晰度", "quality", new String[] {"自动", "1080p", "720p"}, "自动");
    phoneToggle(play, "播放失败切换线路", "仅在同一节目或相同版本内尝试", "failover", true);
    phoneAction(
        play,
        "音轨",
        "选择当前节目的可用音轨",
        "选择 ›",
        () -> host.screen.tracks(androidx.media3.common.C.TRACK_TYPE_AUDIO));
    PhoneRow subtitles =
        new PhoneRow(
            ui, "可选字幕", "画面内字幕无法关闭", prefs.getBoolean("subtitles", false) ? "开启 ›" : "关闭 ›");
    subtitles.action(
        () ->
            host.select(
                "可选字幕",
                new String[] {"关闭", "开启"},
                prefs.getBoolean("subtitles", false) ? 1 : 0,
                index -> {
                  prefs.edit().putBoolean("subtitles", index == 1).apply();
                  subtitles.value.setText(index == 1 ? "开启 ›" : "关闭 ›");
                  host.model.playback.applySettings();
                  host.screen.buildControls();
                }));
    addPhoneRow(ui, play, subtitles);
    phoneAction(play, "点播倍速", "支持 0.5～2 倍速", "调整 ›", () -> host.screen.speed());

    ui.gap(body, 8);
    LinearLayout picture = phoneGroup(ui, "画面", "8d137.svg");
    ui.add(body, picture);
    phoneChoice(picture, "画面比例", "自动减少黑边，也可手动切换", "aspect", new String[] {"智能适配", "原始比例", "等比填充"}, "智能适配");
    phoneChoice(
        picture,
        "界面主题",
        "跟随手机明暗模式，也可手动选择",
        "theme",
        new String[] {TheatreTheme.AUTO, TheatreTheme.DARK, TheatreTheme.LIGHT},
        TheatreTheme.AUTO);
    PhoneRow font =
        new PhoneRow(
            ui, "界面文字", "调整文字与卡片布局", prefs.getBoolean("large_text", false) ? "放大 ›" : "标准 ›");
    font.action(
        () ->
            host.select(
                "界面文字",
                new String[] {"标准", "放大"},
                prefs.getBoolean("large_text", false) ? 1 : 0,
                index -> {
                  prefs.edit().putBoolean("large_text", index == 1).apply();
                  host.refreshAppearance();
                }));
    addPhoneRow(ui, picture, font);

    ui.gap(body, 8);
    LinearLayout storage = phoneGroup(ui, "存储", "8d810.svg");
    ui.add(body, storage);
    addPhoneRow(ui, storage, new PhoneRow(ui, "视频缓存上限", "视频与临时文件共用，闲置 7 天清理", "500 MiB"));
    PhoneRow used = new PhoneRow(ui, "已用视频缓存", "统计本机实际占用", "统计中…");
    cacheSize = used.value;
    addPhoneRow(ui, storage, used);
    phoneAction(
        storage,
        "清理缓存",
        "图片上限 100 MiB，保留收藏与历史",
        "清理 ›",
        () ->
            host.select(
                "清理缓存",
                new String[] {"视频缓存（保留正在播放的内容）", "图片缓存"},
                -1,
                index -> {
                  if (index == 0) host.clearCache();
                  else clearPhoneImages();
                }));

    ui.gap(body, 8);
    LinearLayout about = phoneGroup(ui, "关于", "4fbec.svg");
    ui.add(body, about);
    addPhoneRow(ui, about, new PhoneRow(ui, "当前版本", "随心剧场开源版", BuildConfig.VERSION_NAME));
    phoneAction(about, "开源组件与许可", "查看本应用使用的开源项目", "查看 ›", this::licenses);
    phoneAction(
        about,
        "数据恢复说明",
        "收藏、历史与中文语音保存在本机",
        "查看 ›",
        () ->
            host.dialog(
                "资料保留与恢复",
                ui.text(
                    "升级会保留旧资料备份。清理视频缓存不会删除收藏、历史和语音模型。恢复应使用相同签名、递增版本号的恢复安装包；请保留原应用数据。", 15, false)));
    stats();
  }

  static LinearLayout phoneGroup(TheatreUi ui, String title, String asset) {
    LinearLayout group = ui.column();
    group.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(4));
    group.setBackground(ui.background(ui.PANEL, 8, ui.dark ? 0 : ui.BORDER));
    LinearLayout heading = ui.row();
    heading.setMinimumHeight(ui.dp(28));
    heading.addView(ui.icon(asset, 20));
    TextView label = ui.text(title, 14, true);
    LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(-2, -2);
    textParams.leftMargin = ui.dp(6);
    heading.addView(label, textParams);
    ui.add(group, heading);
    return group;
  }

  static void addPhoneRow(TheatreUi ui, LinearLayout group, PhoneRow row) {
    if (group.getChildCount() > 1) {
      View divider = new View(ui.context);
      divider.setBackgroundColor(ui.BORDER);
      group.addView(divider, new LinearLayout.LayoutParams(-1, Math.max(1, ui.dp(0.5f))));
    }
    ui.add(group, row);
  }

  static final class PhoneRow extends LinearLayout {
    final TheatreUi ui;
    final LinearLayout labels;
    final TextView title, description, value;

    PhoneRow(TheatreUi ui, String label, String detail, String state) {
      super(ui.context);
      this.ui = ui;
      setOrientation(HORIZONTAL);
      setGravity(Gravity.CENTER_VERTICAL);
      setMinimumHeight(ui.dp(44));
      setPadding(ui.dp(2), ui.dp(5), ui.dp(2), ui.dp(5));
      labels = ui.column();
      title = ui.text(label, 12, false);
      description = ui.text(detail, 9, false);
      description.setTextColor(ui.MUTED);
      labels.addView(title);
      LinearLayout.LayoutParams descriptionParams = new LinearLayout.LayoutParams(-1, -2);
      descriptionParams.topMargin = ui.dp(3);
      labels.addView(description, descriptionParams);
      addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
      value = ui.text(state, 10, false);
      value.setTextColor(ui.MUTED);
      value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
      value.setMaxWidth(ui.dp(108));
      LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(-2, -2);
      stateParams.leftMargin = ui.dp(8);
      addView(value, stateParams);
    }

    void action(Runnable action) {
      setFocusable(true);
      setBackground(ui.selectable(android.graphics.Color.TRANSPARENT, 3));
      setOnClickListener(v -> action.run());
    }

    Switch toggle(SharedPreferences prefs, String key, boolean fallback, Runnable changed) {
      removeView(value);
      Switch control = new Switch(ui.context);
      control.setContentDescription(title.getText());
      control.setShowText(false);
      control.setSwitchMinWidth(ui.dp(32));
      control.setTrackTintList(
          new android.content.res.ColorStateList(
              new int[][] {new int[] {android.R.attr.state_checked}, new int[] {}},
              new int[] {0xff2c81f0, 0xff45576f}));
      control.setThumbTintList(android.content.res.ColorStateList.valueOf(0xffeaf2ff));
      control.setChecked(prefs.getBoolean(key, fallback));
      control.setOnCheckedChangeListener(
          (button, checked) -> {
            prefs.edit().putBoolean(key, checked).apply();
            changed.run();
          });
      LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ui.dp(44), ui.dp(40));
      params.leftMargin = ui.dp(8);
      addView(control, params);
      action(() -> control.setChecked(!control.isChecked()));
      return control;
    }
  }

  void phoneToggle(
      LinearLayout group, String title, String description, String key, boolean fallback) {
    PhoneRow row = new PhoneRow(ui, title, description, "");
    row.toggle(prefs, key, fallback, () -> host.model.playback.applySettings());
    addPhoneRow(ui, group, row);
  }

  void phoneChoice(
      LinearLayout group,
      String title,
      String description,
      String key,
      String[] values,
      String fallback) {
    PhoneRow row = new PhoneRow(ui, title, description, prefs.getString(key, fallback) + " ›");
    row.action(
        () ->
            host.select(
                title,
                values,
                Arrays.asList(values).indexOf(prefs.getString(key, fallback)),
                index -> {
                  prefs.edit().putString(key, values[index]).apply();
                  row.value.setText(values[index] + " ›");
                  if (key.equals("theme")) host.refreshAppearance();
                  else {
                    host.model.playback.applySettings();
                    host.screen.buildControls();
                  }
                }));
    addPhoneRow(ui, group, row);
  }

  void phoneAction(
      LinearLayout group, String title, String description, String state, Runnable action) {
    PhoneRow row = new PhoneRow(ui, title, description, state);
    row.action(action);
    addPhoneRow(ui, group, row);
  }

  void clearPhoneImages() {
    Glide.get(requireContext()).clearMemory();
    host.model.repo.submit(
        host.model.repo.storage,
        () -> {
          Glide.get(host).clearDiskCache();
          return true;
        },
        new CatalogRepository.Callback<Boolean>() {
          public void result(Boolean done) {
            host.toast("图片缓存已清理");
            stats();
          }

          public void error(String message) {
            host.toast(message);
          }
        });
  }

  void focusSection(View section) {
    if (section == null) return;
    section.requestRectangleOnScreen(
        new android.graphics.Rect(0, 0, section.getWidth(), section.getHeight()), false);
    for (View child : section.getFocusables(View.FOCUS_FORWARD))
      if (child.isEnabled()) {
        child.requestFocus();
        break;
      }
  }

  void toggle(
      LinearLayout panel, String label, String description, String key, boolean defaultValue) {
    LinearLayout row = ui.row();
    row.setPadding(0, ui.dp(8), 0, ui.dp(8));
    LinearLayout text = ui.column();
    text.addView(ui.text(label, ui.tv ? 14 : 15, true));
    TextView small = ui.text(description, ui.tv ? 10 : 11, false);
    small.setTextColor(ui.MUTED);
    text.addView(small);
    row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
    Switch control = new Switch(requireContext());
    control.setChecked(prefs.getBoolean(key, defaultValue));
    control.setContentDescription(label);
    control.setButtonTintList(android.content.res.ColorStateList.valueOf(ui.BLUE));
    control.setOnCheckedChangeListener(
        (button, checked) -> {
          prefs.edit().putBoolean(key, checked).apply();
          host.model.playback.applySettings();
          if (key.equals("large_text")) host.refreshAppearance();
        });
    row.addView(control);
    panel.addView(row);
  }

  void choice(LinearLayout panel, String title, String key, String[] values, String fallback) {
    TextView row = ui.button(title + "    " + prefs.getString(key, fallback), () -> {});
    row.setOnClickListener(
        v ->
            host.select(
                title,
                values,
                Arrays.asList(values).indexOf(prefs.getString(key, fallback)),
                index -> {
                  prefs.edit().putString(key, values[index]).apply();
                  row.setText(title + "    " + values[index]);
                  if (key.equals("theme")) host.refreshAppearance();
                  else {
                    host.model.playback.applySettings();
                    host.screen.buildControls();
                  }
                }));
    panel.addView(row);
    ui.gap(panel, 6);
  }

  void stats() {
    host.model.repo.submit(
        host.model.repo.storage,
        () -> host.model.playback.cache.bytes(),
        new CatalogRepository.Callback<>() {
          public void result(Long bytes) {
            if (cacheSize != null)
              cacheSize.setText(
                  String.format(
                      Locale.CHINA, ui.tv ? "视频缓存 %.1f / 500 MiB" : "%.1f MiB", bytes / 1048576.0));
          }

          public void error(String m) {
            if (cacheSize != null) cacheSize.setText("缓存统计暂不可用");
          }
        });
  }

  void licenses() {
    host.model.repo.submit(
        host.model.repo.storage,
        () -> {
          StringBuilder result =
              new StringBuilder(
                  "Media3 / AndroidX: Apache-2.0\n"
                      + "OkHttp: Apache-2.0\n"
                      + "Glide: BSD-2-Clause / Apache-2.0\n"
                      + "AndroidSVG: Apache-2.0\n"
                      + "Chaquopy: MIT\n\n");
          for (String file : host.getAssets().list("licenses"))
            try (java.io.InputStream in = host.getAssets().open("licenses/" + file)) {
              java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
              byte[] chunk = new byte[8192];
              int n;
              while ((n = in.read(chunk)) != -1) bytes.write(chunk, 0, n);
              result.append(file).append("\n").append(bytes.toString("UTF-8")).append("\n\n");
            }
          return result.toString();
        },
        new CatalogRepository.Callback<>() {
          public void result(String value) {
            if (!isAdded()) return;
            TextView text = ui.text(value, 12, false);
            text.setTextIsSelectable(true);
            host.dialog("开源许可", ui.scroll(text));
          }

          public void error(String m) {
            host.toast(m);
          }
        });
  }

  public void onDestroyView() {
    cacheSize = null;
    root = null;
    super.onDestroyView();
  }
}
