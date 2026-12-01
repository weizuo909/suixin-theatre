package io.github.weizuo909.suixintheatre;

import static org.junit.Assert.*;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.core.graphics.ColorUtils;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/** Checks actual native foreground/background pairs, including overlapping interaction states. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w390dp-h844dp-notnight")
public class LiveThemeContrastTest {
  ActivityController<Activity> lifecycle;
  LiveFragment page;

  @Before public void create() { lifecycle = Robolectric.buildActivity(Activity.class).setup(); }
  @After public void close() {
    if (page != null) page.channels.setAdapter(null);
    lifecycle.get().getSharedPreferences("preferences", 0).edit().clear().commit();
    lifecycle.pause().stop().destroy();
  }

  void build(boolean dark) {
    if (page != null) page.channels.setAdapter(null);
    lifecycle.get().getSharedPreferences("preferences", 0).edit()
        .putString("theme", dark ? TheatreTheme.DARK : TheatreTheme.LIGHT).commit();
    page = new LiveFragment();
    page.ui = new TheatreUi(lifecycle.get(), false);
    page.root = page.ui.column();
    page.buildPhoneLayout();
    lifecycle.get().setContentView(page.root);
  }

  @Test public void headerBadgeHintAndControlsHaveReadableInkInBothThemes() {
    for (boolean dark : new boolean[] {false, true}) {
      build(dark);
      assertTreeContrast(page.root.getChildAt(0), page.ui.BG);
      assertTreeContrast(page.phoneControls, page.ui.BG);
      TextView hint = find(page.root, "没有声音？检查音轨或换线路");
      assertNotNull(hint);
      contrast(hint, page.ui.BG);
      for (int i = 0; i < page.phoneControls.getChildCount(); i++) {
        View control = page.phoneControls.getChildAt(i);
        control.setPressed(true);
        assertTreeContrast(control, page.ui.BG);
        control.setPressed(false);
        control.setFocusableInTouchMode(true);
        assertTrue(control.requestFocus());
        assertTreeContrast(control, page.ui.BG);
        control.clearFocus();
        control.setEnabled(false);
        assertTreeContrast(control, page.ui.BG);
      }
    }
  }

  @Test public void categoryInkMatchesNormalSelectedPressedFocusedAndDisabledSurfaces() {
    for (boolean dark : new boolean[] {false, true}) {
      build(dark);
      TextView chip = (TextView) page.groups.getChildAt(0);
      for (boolean selected : new boolean[] {false, true}) {
        chip.setSelected(selected);
        for (boolean pressed : new boolean[] {false, true}) {
          chip.setPressed(pressed);
          assertTreeContrast(chip, page.ui.BG);
          chip.setFocusableInTouchMode(true);
          assertTrue(chip.requestFocus());
          assertTreeContrast(chip, page.ui.BG);
          chip.clearFocus();
        }
        chip.setPressed(false);
        chip.setEnabled(false);
        assertTreeContrast(chip, page.ui.BG);
        chip.setEnabled(true);
      }
    }
  }

  @Test public void recycledChannelMetadataStaysReadableInEveryState() {
    for (boolean dark : new boolean[] {false, true}) {
      build(dark);
      LiveFragment.ChannelHolder row = page.createPhoneChannel();
      LiveCatalog.Channel channel = new LiveCatalog.Channel("CCTV13", "央视");
      channel.urls.add("https://example.test/live.m3u8");
      for (boolean selected : new boolean[] {false, true, false}) {
        LiveFragment.bindPhoneChannel(row, channel, 12, selected, "正在缓冲");
        assertTreeContrast(row.itemView, page.ui.BG);
        row.itemView.setPressed(true);
        assertTreeContrast(row.itemView, page.ui.BG);
        row.itemView.setPressed(false);
        row.itemView.setFocusableInTouchMode(true);
        assertTrue(row.itemView.requestFocus());
        assertTreeContrast(row.itemView, page.ui.BG);
        row.itemView.clearFocus();
      }
    }
  }

  @Test public void televisionSelectionAndFocusKeepBothNameAndRouteCountReadable() {
    for (boolean dark : new boolean[] {false, true}) {
      build(dark);
      LiveFragment tv = new LiveFragment();
      tv.ui = new TheatreUi(lifecycle.get(), true);
      tv.root = tv.ui.column();
      tv.buildTvLayout();
      LiveFragment.ChannelHolder row = tv.adapter.onCreateViewHolder(tv.channels, 0);
      row.name.setText("CCTV-13 新闻");
      row.sub.setText("2 条线路");
      for (boolean selected : new boolean[] {false, true}) {
        row.itemView.setSelected(selected);
        assertTreeContrast(row.itemView, tv.ui.TV_BG);
        row.itemView.setPressed(true);
        assertTreeContrast(row.itemView, tv.ui.TV_BG);
        row.itemView.setPressed(false);
        row.itemView.setFocusableInTouchMode(true);
        assertTrue(row.itemView.requestFocus());
        assertTreeContrast(row.itemView, tv.ui.TV_BG);
        row.itemView.clearFocus();
      }
      TextView chip = (TextView) tv.groups.getChildAt(0);
      for (int[] state : new int[][] {{android.R.attr.state_enabled},
          {android.R.attr.state_enabled, android.R.attr.state_selected},
          {android.R.attr.state_enabled, android.R.attr.state_selected, android.R.attr.state_pressed},
          {android.R.attr.state_enabled, android.R.attr.state_selected, android.R.attr.state_focused}}) {
        chip.getBackground().setState(state);
        assertTrue(ColorUtils.calculateContrast(chip.getTextColors().getColorForState(state, 0),
            surface(chip.getBackground(), tv.ui.TV_BG)) >= 4.5);
      }
      tv.channels.setAdapter(null);
    }
  }

  @Test public void playerOverlayRemainsWhiteAndReadableEvenOverWhiteVideo() {
    for (boolean dark : new boolean[] {false, true}) {
      build(dark);
      page.current.setText("CCTV-13 新闻");
      page.status.setText("正在连接频道 · 线路 1 · 缓冲 0.0 秒");
      TextView full = (TextView) page.video.findViewWithTag("live:fullscreen");
      for (TextView text : new TextView[] {page.current, page.status, full}) {
        assertEquals(Color.WHITE, text.getCurrentTextColor());
        assertTreeContrast(text, Color.WHITE);
        text.setPressed(true);
        assertTreeContrast(text, Color.WHITE);
      }
    }
  }

  static void assertTreeContrast(View view, int parent) {
    int surface = surface(view.getBackground(), parent);
    if (view instanceof TextView) contrast((TextView) view, surface);
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) assertTreeContrast(group.getChildAt(i), surface);
    }
  }
  static int surface(Drawable drawable, int parent) {
    if (drawable == null) return parent;
    Drawable current = drawable.getCurrent();
    if (current instanceof android.graphics.drawable.InsetDrawable)
      return surface(((android.graphics.drawable.InsetDrawable) current).getDrawable(), parent);
    int color;
    if (current instanceof ColorDrawable) color = ((ColorDrawable) current).getColor();
    else if (current instanceof GradientDrawable) {
      assertNotNull(((GradientDrawable) current).getColor());
      color = ((GradientDrawable) current).getColor().getDefaultColor();
    } else throw new AssertionError("Unsupported surface: " + current.getClass());
    return ColorUtils.compositeColors(color, parent);
  }
  static void contrast(TextView text, int surface) {
    double ratio = ColorUtils.calculateContrast(text.getCurrentTextColor(), surface);
    assertTrue("Unreadable '" + text.getText() + "': " + ratio + " fg="
        + Integer.toHexString(text.getCurrentTextColor()) + " bg=" + Integer.toHexString(surface), ratio >= 4.5);
  }
  static TextView find(View view, String value) {
    if (view instanceof TextView && value.contentEquals(((TextView) view).getText())) return (TextView) view;
    if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
      TextView result = find(((ViewGroup) view).getChildAt(i), value);
      if (result != null) return result;
    }
    return null;
  }
}
