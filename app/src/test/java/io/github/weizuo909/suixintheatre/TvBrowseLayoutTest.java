package io.github.weizuo909.suixintheatre;

import static org.junit.Assert.*;

import android.view.View;
import android.view.ViewGroup;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.fragment.app.Fragment;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w960dp-h540dp-mdpi")
public class TvBrowseLayoutTest {
  @Test
  public void tvHomePosterAndActionFitInsideHero() {
    ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
    try {
      MainActivity activity = controller.get();
      activity.ui = new TheatreUi(activity, true);
      activity.buildShell();
      activity.open("电影");
      activity.open("首页");
      HubFragment page = (HubFragment) activity.getSupportFragmentManager()
          .findFragmentById(TheatreActivity.CONTENT_ID);
      FrameLayout hero = page.root.findViewWithTag("home-hero");
      TextView action = hero.findViewWithTag("home-hero-action");
      ImageView artwork = hero.findViewWithTag("home-hero-art");
      hero.measure(
          View.MeasureSpec.makeMeasureSpec(activity.ui.dp(960), View.MeasureSpec.EXACTLY),
          View.MeasureSpec.makeMeasureSpec(activity.ui.dp(222), View.MeasureSpec.EXACTLY));
      hero.layout(0, 0, activity.ui.dp(960), activity.ui.dp(222));
      assertEquals(ImageView.ScaleType.FIT_CENTER, artwork.getScaleType());
      assertTrue(action.getHeight() >= activity.ui.dp(38));
      int bottom = action.getBottom();
      for (ViewGroup parent = (ViewGroup) action.getParent(); parent != hero;
          parent = (ViewGroup) parent.getParent()) bottom += parent.getTop();
      assertTrue("TV hero action must not be clipped", bottom <= hero.getHeight());
    } finally {
      controller.pause().stop().destroy();
    }
  }

  @Test
  public void remoteNavigationSkipsLiveAndHomeShortcutReturnsWithoutFocusTrap() {
    ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup().visible();
    try {
      MainActivity activity = controller.get();
      activity.ui = new TheatreUi(activity, true);
      activity.buildShell();
      activity.open("电影");
      activity.open("首页");
      View homeTab = activity.nav.findViewWithTag("首页");
      assertTrue(homeTab.requestFocus());
      assertSame("Remote tab should hold focus", homeTab, activity.nav.findFocus());
      assertTrue(activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)));
      assertEquals("首页", activity.visibleModule());
      activity.nav.findFocus().performClick();
      assertEquals("短剧", activity.visibleModule());
      assertTrue(activity.nav.findViewWithTag("电影").requestFocus());
      assertEquals("短剧", activity.visibleModule());
      activity.nav.findFocus().performClick();
      assertEquals("电影", activity.visibleModule());
      activity.model.channels = Collections.emptyList();
      activity.model.channelsState.setValue(Collections.emptyList());
      assertTrue(activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)));
      assertEquals("电影", activity.visibleModule());
      activity.nav.findFocus().performClick();
      assertEquals("我的", activity.visibleModule());
      assertNull(activity.nav.findViewWithTag("TV直播"));
      assertNull(activity.nav.findViewWithTag("新闻播报"));
      activity.open("首页");
      View entry = activity.content.findViewWithTag("home-quick:TV直播");
      assertTrue(entry.requestFocus());
      assertEquals("首页", activity.visibleModule());
      entry.performClick();
      assertEquals("TV直播", activity.visibleModule());
      assertTrue(activity.fullscreen);
      activity.screen.top.setVisibility(View.GONE);
      activity.screen.controls.setVisibility(View.GONE);
      assertEquals("Return home must remain visible when other controls hide", View.VISIBLE, activity.screen.homeExit.getVisibility());
      android.view.MotionEvent hover = android.view.MotionEvent.obtain(0, 0, android.view.MotionEvent.ACTION_HOVER_MOVE, 200, 100, 0);
      hover.setSource(android.view.InputDevice.SOURCE_MOUSE);
      activity.screen.dispatchGenericMotionEvent(hover);
      hover.recycle();
      assertEquals(View.VISIBLE, activity.screen.controls.getVisibility());
      assertEquals("频道", activity.screen.selection.getText().toString());
      assertEquals(View.VISIBLE, activity.screen.liveSearch.getVisibility());
      activity.showLiveChannels(false);
      assertNotNull(activity.liveDrawer);
      android.view.MotionEvent blank = android.view.MotionEvent.obtain(0, 0,
          android.view.MotionEvent.ACTION_DOWN, 10, 10, 0);
      assertTrue("Empty drawer space must consume pointer input", activity.liveDrawer.onTouchEvent(blank));
      blank.recycle();
      assertNotNull(activity.liveDrawer.findViewWithTag("live-channel-search"));
      assertEquals(LiveCatalog.GROUPS.length, activity.liveDrawer.groups.getChildCount());
      assertTrue(activity.liveDrawer.groups.getChildAt(1).requestFocus());
      assertEquals("央视", activity.liveDrawer.group);
      activity.liveDrawer.groups.getChildAt(1).performClick();
      assertEquals("卫视", activity.liveDrawer.group);
      activity.model.channels = Arrays.asList(
          new LiveCatalog.Channel("CCTV-1 综合", "央视"),
          new LiveCatalog.Channel("上海新闻", "地方台"));
      activity.liveDrawer.search.setText("上海");
      assertEquals("Channel search should span all categories", 1,
          activity.liveDrawer.adapter.getItemCount());
      activity.back();
      assertNull(activity.liveDrawer);
      assertTrue("Closing channel list keeps video fullscreen", activity.fullscreen);
      activity.back();
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
      assertEquals("首页", activity.visibleModule());
      assertFalse(activity.fullscreen);
      assertFalse(activity.model.playback.live);
      assertEquals(View.GONE, activity.full.getVisibility());
      assertTrue(activity.content.findViewWithTag("home-quick:TV直播").hasFocus());
      for (int repeat = 0; repeat < 2; repeat++) {
        activity.content.findViewWithTag("home-quick:TV直播").performClick();
        assertEquals(View.VISIBLE, activity.screen.homeExit.getVisibility());
        activity.showLiveChannels(false);
        activity.screen.homeExit.performClick();
        assertNull(activity.liveDrawer);
        assertFalse(activity.fullscreen);
        assertEquals("首页", activity.visibleModule());
      }
      activity.nav.findViewWithTag("电影").performClick();
      assertEquals("电影", activity.visibleModule());
      activity.nav.findViewWithTag("查找").performClick();
      assertEquals("查找", activity.visibleModule());
      activity.open("首页");
      activity.content.findViewWithTag("home-quick:新闻播报").performClick();
      assertEquals("新闻播报", activity.visibleModule());
      activity.playerFullscreen();
      activity.back();
      assertFalse(activity.fullscreen);
      assertEquals("News video returns to news list first", "新闻播报", activity.visibleModule());
      activity.back();
      assertEquals("首页", activity.visibleModule());
    } finally {
      controller.pause().stop().destroy();
    }
  }

  @Test
  public void fullscreenChannelSearchFindsStationsAcrossCategories() {
    LiveCatalog.Channel cctv = new LiveCatalog.Channel("CCTV-1 综合", "央视");
    LiveCatalog.Channel local = new LiveCatalog.Channel("上海新闻", "地方台");
    assertTrue(LiveChannelDrawer.matches(cctv, "央视", ""));
    assertFalse(LiveChannelDrawer.matches(local, "央视", ""));
    assertTrue(LiveChannelDrawer.matches(local, "央视", "上海"));
    assertFalse(LiveChannelDrawer.matches(cctv, "央视", "上海"));
  }

  @Test
  public void remoteConfirmsPageAndIndependentGenreSelector() {
    ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
    try {
      MainActivity activity = controller.get();
      activity.ui = new TheatreUi(activity, true);
      activity.buildShell();
      activity.open("电视剧");
      LinearLayout seriesTab = (LinearLayout) activity.nav.findViewWithTag("电视剧");
      assertEquals(View.VISIBLE, seriesTab.getChildAt(1).getVisibility());
      assertEquals(activity.ui.BLUE, ((TextView) seriesTab.getChildAt(0)).getCurrentTextColor());
      View movieTab = activity.nav.findViewWithTag("电影");
      assertTrue(movieTab.requestFocus());
      assertEquals("电视剧", activity.visibleModule());
      movieTab.performClick();
      assertEquals("电影", activity.visibleModule());
      activity.open("电视剧");
      Fragment fragment = activity.getSupportFragmentManager().findFragmentById(TheatreActivity.CONTENT_ID);
      ViewGroup page = (ViewGroup) fragment.requireView();
      assertNull("TV catalogue must not repeat its title", page.findViewWithTag("page-heading"));
      assertNotNull(page.findViewWithTag("catalogue-refresh"));
      View genre = page.findViewWithTag("filter:类型:全部");
      assertNotNull(genre);
      assertTrue(genre.requestFocus());
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
      assertEquals("全部", activity.model.filters.get("电视剧")[0]);
      genre.performClick();
      android.widget.ListView choices = activity.popup.getListView();
      int selected = -1;
      for (int i = 0; i < choices.getAdapter().getCount(); i++)
        if ("古装".equals(choices.getAdapter().getItem(i).toString())) selected = i;
      assertTrue(selected >= 0);
      choices.performItemClick(null, selected, choices.getAdapter().getItemId(selected));
      assertEquals("古装", activity.model.filters.get("电视剧")[0]);
    } finally {
      controller.pause().stop().destroy();
    }
  }
}
