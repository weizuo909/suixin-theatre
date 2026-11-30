package io.github.weizuo909.suixintheatre;

import android.content.Context;
import android.graphics.Typeface;
import android.widget.TextView;

/** Design typography is bundled so OEM theme fonts cannot replace the layout's metrics. */
final class TheatreTypography {
  private static Typeface regular;
  private static Typeface bold;

  static synchronized Typeface face(Context context, boolean strong) {
    if (regular == null) {
      regular = Typeface.createFromAsset(context.getAssets(), "fonts/NotoSansSC-Regular.otf");
      bold = Typeface.createFromAsset(context.getAssets(), "fonts/NotoSansSC-Bold.otf");
    }
    return strong ? bold : regular;
  }

  static void apply(TextView view, boolean strong) {
    view.setTypeface(face(view.getContext(), strong));
    view.setIncludeFontPadding(false);
  }
}
