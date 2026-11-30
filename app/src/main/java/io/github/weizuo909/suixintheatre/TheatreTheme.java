package io.github.weizuo909.suixintheatre;

import android.content.Context;
import android.content.res.Configuration;

/** Shared phone and television colors, with a user override for system appearance. */
final class TheatreTheme {
  static final String AUTO = "跟随系统", DARK = "深色", LIGHT = "浅色";
  final boolean dark;
  final int bg, tvBg, panel, shell, blue, focus, text, muted, border, focusPanel;

  private TheatreTheme(boolean dark) {
    this.dark = dark;
    bg = dark ? 0xff07121e : 0xfff3f7fc;
    tvBg = dark ? 0xff0b1729 : 0xffeaf2fc;
    panel = dark ? 0xff152237 : 0xffffffff;
    shell = dark ? 0xff0e1828 : 0xffe3ecf8;
    blue = dark ? 0xff1d6be8 : 0xff125ed6;
    focus = dark ? 0xff438dff : 0xff1268ed;
    text = dark ? 0xfff6f9ff : 0xff172b47;
    muted = dark ? 0xffabbad0 : 0xff536783;
    border = dark ? 0xff3d5985 : 0xffa9bfdc;
    focusPanel = dark ? 0xff173866 : 0xffd5e6ff;
  }

  static TheatreTheme resolve(Context context, boolean tv) {
    String choice =
        context.getSharedPreferences("preferences", 0)
            .getString("theme", AUTO);
    boolean systemDark =
        (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
    return new TheatreTheme(DARK.equals(choice) || !LIGHT.equals(choice) && systemDark);
  }
}
