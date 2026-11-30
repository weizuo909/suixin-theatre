package io.github.weizuo909.suixintheatre;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import androidx.fragment.app.Fragment;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.caverock.androidsvg.SVG;
import java.util.*;

final class TheatreUi {
  final int BG, TV_BG, PANEL, SHELL, BLUE, FOCUS, TEXT, MUTED, BORDER, FOCUS_PANEL;
  final Context context;
  final boolean tv;
  final boolean dark;
  final float scale, textScale;

  TheatreUi(Context context, boolean tv) {
    this.context = context;
    this.tv = tv;
    TheatreTheme theme = TheatreTheme.resolve(context, tv);
    dark = theme.dark;
    BG = theme.bg;
    TV_BG = theme.tvBg;
    PANEL = theme.panel;
    SHELL = theme.shell;
    BLUE = theme.blue;
    FOCUS = theme.focus;
    TEXT = theme.text;
    MUTED = theme.muted;
    BORDER = theme.border;
    FOCUS_PANEL = theme.focusPanel;
    float width =
        context.getResources().getDisplayMetrics().widthPixels
            / context.getResources().getDisplayMetrics().density;
    scale = tv ? width / 960f : 1f;
    textScale =
        context.getSharedPreferences("preferences", 0).getBoolean("large_text", false) ? 1.18f : 1f;
  }

  int dp(float n) {
    return Math.round(n * scale * context.getResources().getDisplayMetrics().density);
  }

  float sp(float n) {
    return n * scale * textScale;
  }

  LinearLayout column() {
    LinearLayout v = new LinearLayout(context);
    v.setOrientation(LinearLayout.VERTICAL);
    return v;
  }

  LinearLayout row() {
    LinearLayout v = new LinearLayout(context);
    v.setOrientation(LinearLayout.HORIZONTAL);
    v.setGravity(Gravity.CENTER_VERTICAL);
    // Mixed-size text and icon controls must align by their boxes, not shared text baselines.
    v.setBaselineAligned(false);
    return v;
  }

  TextView text(String value, float size, boolean bold) {
    TextView t = new TextView(context);
    t.setText(value);
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(size));
    t.setTextColor(
        new ColorStateList(
            new int[][] {
              new int[] {android.R.attr.state_focused, android.R.attr.state_selected},
              new int[] {android.R.attr.state_selected},
              new int[] {}
            },
            new int[] {dark ? 0xffffffff : TEXT, 0xffffffff, TEXT}));
    t.setIncludeFontPadding(false);
    TheatreTypography.apply(t, bold);
    return t;
  }

  GradientDrawable background(int color, float radius, int border) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radius));
    if (border != 0) d.setStroke(dp(1), border);
    return d;
  }

  StateListDrawable selectable(int normal) {
    return selectable(normal, 7);
  }

  StateListDrawable selectable(int normal, float radius) {
    StateListDrawable d = new StateListDrawable();
    d.addState(new int[] {android.R.attr.state_focused}, background(FOCUS_PANEL, radius, FOCUS));
    d.addState(new int[] {android.R.attr.state_pressed}, background(FOCUS_PANEL, radius, FOCUS));
    d.addState(new int[] {android.R.attr.state_selected}, background(BLUE, radius, BLUE));
    d.addState(new int[] {}, background(normal, radius, tv ? BORDER : 0));
    return d;
  }

  StateListDrawable tvNavigationSurface() {
    StateListDrawable d = new StateListDrawable();
    d.addState(new int[] {android.R.attr.state_focused}, background(FOCUS_PANEL, 7, FOCUS));
    d.addState(new int[] {android.R.attr.state_pressed}, background(FOCUS_PANEL, 7, FOCUS));
    d.addState(new int[] {}, background(android.graphics.Color.TRANSPARENT, 12, 0));
    return d;
  }

  TextView button(String title, Runnable action) {
    TextView b = text(title, tv ? 13 : 14, true);
    b.setGravity(Gravity.CENTER);
    b.setPadding(dp(12), dp(9), dp(12), dp(9));
    b.setMinHeight(dp(tv ? 32 : 42));
    b.setBackground(selectable(PANEL));
    b.setFocusable(true);
    b.setClickable(true);
    b.setContentDescription(title);
    b.setOnClickListener(v -> action.run());
    return b;
  }

  TextView textLink(String title, float size, Runnable action) {
    TextView link = text(title, size, false);
    link.setTextColor(MUTED);
    link.setGravity(Gravity.CENTER);
    link.setPadding(dp(5), 0, dp(5), 0);
    link.setMinHeight(dp(30));
    link.setFocusable(true);
    link.setClickable(true);
    link.setContentDescription(title);
    link.setBackground(selectable(android.graphics.Color.TRANSPARENT));
    link.setOnClickListener(v -> action.run());
    return link;
  }

  TextView pill(String title, Runnable action) {
    TextView button = text(title, 17, true);
    button.setGravity(Gravity.CENTER);
    button.setFocusable(true);
    button.setClickable(true);
    button.setContentDescription(title);
    button.setBackground(background(BLUE, 22, 0));
    button.setTextColor(0xffffffff);
    button.setOnClickListener(v -> action.run());
    button.setMinHeight(dp(43));
    return button;
  }

  View iconButton(String asset, String description, Runnable action) {
    FrameLayout button = new FrameLayout(context);
    button.setFocusable(true);
    button.setClickable(true);
    button.setContentDescription(description);
    button.setBackground(selectable(android.graphics.Color.TRANSPARENT));
    button.addView(icon(asset, 20), new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
    button.setOnClickListener(v -> action.run());
    button.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
    return button;
  }

  TextView primary(String title, Runnable action) {
    TextView b = button(title, action);
    StateListDrawable surface = new StateListDrawable();
    surface.addState(
        new int[] {android.R.attr.state_focused},
        background(dark ? 0xff173866 : 0xff0f4cb2, 7, FOCUS));
    surface.addState(
        new int[] {android.R.attr.state_pressed},
        background(dark ? 0xff173866 : 0xff0f4cb2, 7, FOCUS));
    surface.addState(new int[] {}, background(BLUE, 7, 0));
    b.setBackground(surface);
    b.setTextColor(0xffffffff);
    return b;
  }

  Drawable pageBackground() {
    return tv
        ? context.getDrawable(dark ? R.drawable.tv_ink_dark : R.drawable.tv_ink_light)
        : background(BG, 0, 0);
  }

  GradientDrawable chromeBackground() {
    return new GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        dark ? new int[] {0xff112947, SHELL} : new int[] {0xfff2f7fd, SHELL});
  }

  ImageView icon(String name, int size) {
    ImageView v = new ImageView(context);
    v.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
    v.setScaleType(ImageView.ScaleType.FIT_CENTER);
    v.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
    try {
      SVG svg = SVG.getFromAsset(context.getAssets(), "icons/" + name);
      v.setImageDrawable(new PictureDrawable(svg.renderToPicture()));
      if (!dark) v.setColorFilter(TEXT, android.graphics.PorterDuff.Mode.SRC_IN);
    } catch (Exception e) {
      v.setVisibility(View.INVISIBLE);
    }
    return v;
  }

  void image(Fragment fragment, ImageView view, String url, int width, int height) {
    loadImage(fragment, view, url, width, height, false);
  }

  void imageFit(Fragment fragment, ImageView view, String url, int width, int height) {
    loadImage(fragment, view, url, width, height, true);
  }

  private void loadImage(Fragment fragment, ImageView view, String url, int width, int height,
      boolean fit) {
    Glide.with(fragment).clear(view);
    view.setImageDrawable(background(dark ? 0xff1f3052 : 0xffdce8f6, 7, 0));
    if (url == null || (!url.startsWith("https://") && !url.startsWith("file:///android_asset/demo/"))) return;
    com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> request = Glide.with(fragment)
        .load(url)
        .override(Math.max(1, width), Math.max(1, height))
        .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
        .placeholder(background(dark ? 0xff1f3052 : 0xffdce8f6, 7, 0))
        .error(background(dark ? 0xff20344f : 0xffd6e3f4, 7, BORDER));
    (fit ? request.fitCenter() : request.centerCrop()).into(view);
  }

  void applyDialogTypography(View view) {
    if (view instanceof TextView) {
      TextView text = (TextView) view;
      TheatreTypography.apply(text, text.getTypeface() != null && text.getTypeface().isBold());
    }
    if (view instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++)
        applyDialogTypography(((ViewGroup) view).getChildAt(i));
  }

  void clearImages(View root) {
    if (root instanceof ImageView)
      Glide.with(context.getApplicationContext()).clear((ImageView) root);
    if (root instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) root;
      for (int i = 0; i < group.getChildCount(); i++) clearImages(group.getChildAt(i));
    }
    if (root instanceof androidx.recyclerview.widget.RecyclerView)
      ((androidx.recyclerview.widget.RecyclerView) root).setAdapter(null);
  }

  HorizontalScrollView horizontal(View content) {
    HorizontalScrollView s = new HorizontalScrollView(context);
    s.setHorizontalScrollBarEnabled(false);
    s.addView(content, new android.widget.FrameLayout.LayoutParams(-2, -2));
    s.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
    return s;
  }

  ScrollView scroll(View content) {
    ScrollView s = new ScrollView(context);
    s.setFillViewport(false);
    s.addView(content, new android.widget.FrameLayout.LayoutParams(-1, -2));
    s.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
    return s;
  }

  void add(LinearLayout parent, View child) {
    parent.addView(child, new LinearLayout.LayoutParams(-1, -2));
  }

  void gap(LinearLayout parent, int height) {
    View v = new View(context);
    parent.addView(v, new LinearLayout.LayoutParams(1, dp(height)));
  }

  LinearLayout section(String name) {
    LinearLayout p = column();
    p.setPadding(dp(12), dp(12), dp(12), dp(12));
    p.setBackground(background(PANEL, 10, tv ? BORDER : 0));
    p.addView(text(name, tv ? 16 : 17, true));
    gap(p, 8);
    return p;
  }

  String time(long ms) {
    long s = Math.max(0, ms / 1000);
    return String.format(
        Locale.CHINA,
        s >= 3600 ? "%d:%02d:%02d" : "%02d:%02d",
        s >= 3600 ? new Object[] {s / 3600, s % 3600 / 60, s % 60} : new Object[] {s / 60, s % 60});
  }
}
