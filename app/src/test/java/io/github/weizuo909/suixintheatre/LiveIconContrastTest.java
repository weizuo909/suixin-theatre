package io.github.weizuo909.suixintheatre;

import static org.junit.Assert.*;
import android.app.Activity;
import android.graphics.*;
import android.view.*;
import android.widget.ImageView;
import androidx.core.graphics.ColorUtils;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Render actual SVG icons; a declared tint is insufficient if PictureDrawable ignores it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LiveIconContrastTest {
  @Test public void everyLiveIconRendersWithContrastOnItsThemedSurface() {
    ActivityController<Activity> activity = Robolectric.buildActivity(Activity.class).setup();
    try {
      for (boolean dark : new boolean[] {false, true}) {
        activity.get().getSharedPreferences("preferences", 0).edit()
            .putString("theme", dark ? TheatreTheme.DARK : TheatreTheme.LIGHT).commit();
        LiveFragment page = new LiveFragment();
        page.ui = new TheatreUi(activity.get(), false);
        page.root = page.ui.column();
        page.buildPhoneLayout();
        checkIcons(page.root, page.ui.BG);
        checkIcons(page.createPhoneChannel().itemView, page.ui.BG);
        page.channels.setAdapter(null);
      }
    } finally {
      activity.get().getSharedPreferences("preferences", 0).edit().clear().commit();
      activity.pause().stop().destroy();
    }
  }
  private static void checkIcons(View view, int parentSurface) {
    int surface = LiveThemeContrastTest.surface(view.getBackground(), parentSurface);
    if (view instanceof ImageView) {
      assertNotNull(((ImageView) view).getDrawable());
      int width = view.getLayoutParams().width, height = view.getLayoutParams().height;
      view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
          View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
      view.layout(0, 0, width, height);
      Bitmap pixels = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
      view.draw(new Canvas(pixels));
      int opaque = 0, readable = 0;
      for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
        int pixel = pixels.getPixel(x, y);
        if (Color.alpha(pixel) >= 230) {
          opaque++;
          if (ColorUtils.calculateContrast(ColorUtils.compositeColors(pixel, surface), surface) >= 3)
            readable++;
        }
      }
      pixels.recycle();
      assertTrue("Missing icon pixels at its actual layout size", opaque > 8);
      assertTrue("Icon is too pale for surface " + Integer.toHexString(surface)
          + ": " + readable + "/" + opaque, readable >= opaque * .9);
    }
    if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++)
      checkIcons(((ViewGroup) view).getChildAt(i), surface);
  }
}
