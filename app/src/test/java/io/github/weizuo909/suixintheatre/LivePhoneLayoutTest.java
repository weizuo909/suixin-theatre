package io.github.weizuo909.suixintheatre;

import static org.junit.Assert.*;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/** Real native phone views with deterministic live metadata; no network or decoder required. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class LivePhoneLayoutTest {
  private ActivityController<Activity> lifecycle;
  private LiveFragment fragment;
  private TheatreUi ui;

  @Before
  public void create() {
    lifecycle = Robolectric.buildActivity(Activity.class).setup();
    ui = new TheatreUi(lifecycle.get(), false);
    fragment = new LiveFragment();
    fragment.ui = ui;
    fragment.root = ui.column();
    fragment.buildPhoneLayout();
    layout(ui.dp(390));
  }

  @After
  public void destroy() {
    fragment.channels.setAdapter(null);
    lifecycle.pause().stop().destroy();
  }

  @Test
  public void phoneLayoutMatchesLiveDesignGeometry() {
    assertEquals(ui.dp(56), fragment.root.getChildAt(0).getMeasuredHeight());
    assertEquals(ui.dp(372), fragment.video.getMeasuredWidth());
    assertEquals(ui.dp(172), fragment.video.getMeasuredHeight());
    assertEquals(ui.dp(68), topInRoot(fragment.video));
    assertEquals(ui.dp(242), topInRoot(fragment.phoneControls));
    assertEquals(ui.dp(40), fragment.phoneControls.getMeasuredHeight());
    assertEquals(3, fragment.phoneControls.getChildCount());
    assertEquals("声音", fragment.soundLabel.getText().toString());
    assertEquals("音轨 自动", fragment.trackLabel.getText().toString());
    assertEquals(ui.dp(316), topInRoot(fragment.groups));
    assertEquals(ui.dp(351), topInRoot(fragment.channels));
    assertEquals(7, fragment.groups.getChildCount());
    for (int i = 0; i < 7; i++) {
      TextView group = (TextView) fragment.groups.getChildAt(i);
      assertEquals(LiveFragment.PHONE_GROUPS[i], group.getText().toString());
      assertEquals(ui.dp(29), group.getMeasuredHeight());
    }
  }

  @Test
  public void videoFrameResizesWithoutReplacingItsLiveSurfaceContainer() {
    FrameLayout original = fragment.video;
    View surfaceStandIn = new View(lifecycle.get());
    original.addView(surfaceStandIn, new FrameLayout.LayoutParams(-1, -1));
    layout(ui.dp(500));
    assertSame(original, fragment.video);
    assertSame(original, surfaceStandIn.getParent());
    assertEquals(
        Math.round(fragment.video.getMeasuredWidth() * 172f / 372f),
        fragment.video.getMeasuredHeight());
    assertEquals(fragment.video.getMeasuredHeight(), surfaceStandIn.getMeasuredHeight());
  }

  @Test
  public void recycledChannelRowUsesActualIdentityNumberAndPlaybackState() {
    LiveFragment.ChannelHolder holder = fragment.createPhoneChannel();
    LiveCatalog.Channel first = channel("CCTV1", "央视", 2);
    LiveFragment.bindPhoneChannel(holder, first, 0, true, "正在缓冲");
    assertEquals("01", holder.number.getText().toString());
    assertEquals("CCTV-1 综合", holder.name.getText().toString());
    assertEquals("正在缓冲", holder.sub.getText().toString());
    assertTrue(holder.itemView.isSelected());
    LiveCatalog.Channel next = channel("真实地方频道", "地方台", 3);
    LiveFragment.bindPhoneChannel(holder, next, 11, false, "正在直播");
    assertEquals("12", holder.number.getText().toString());
    assertEquals("真实地方频道", holder.name.getText().toString());
    assertEquals("3 条线路 · 点击观看", holder.sub.getText().toString());
    assertFalse(holder.itemView.isSelected());
    RecyclerView.LayoutParams layout =
        (RecyclerView.LayoutParams) holder.itemView.getLayoutParams();
    assertEquals(ui.dp(47), layout.height);
    assertEquals(ui.dp(2), layout.bottomMargin);
  }

  @Test
  public void extraCategoriesAreDerivedFromActualChannelMetadata() {
    LiveCatalog.Channel news = channel("CCTV13", "央视", 1);
    assertTrue(LiveFragment.inPhoneGroup(news, "全部"));
    assertTrue(LiveFragment.inPhoneGroup(news, "央视"));
    assertTrue(LiveFragment.inPhoneGroup(news, "新闻"));
    assertFalse(LiveFragment.inPhoneGroup(news, "少儿"));
    assertTrue(LiveFragment.inPhoneGroup(channel("CCTV14", "央视", 1), "少儿"));
    assertTrue(LiveFragment.inPhoneGroup(channel("CCTV5", "央视", 1), "体育"));
    assertTrue(LiveFragment.inPhoneGroup(channel("本地台", "地方台", 1), "地方"));
    assertFalse(LiveFragment.inPhoneGroup(channel("CCTV1", "央视", 1), "新闻"));
  }

  @Test
  public void refreshedCatalogInstancesRetainSelectionByStationAndGroup() {
    assertTrue(LiveFragment.sameChannel(channel("CCTV1", "央视", 1), channel("CCTV-1 综合", "央视", 2)));
    assertFalse(LiveFragment.sameChannel(channel("CCTV1", "央视", 1), channel("CCTV1", "地方台", 1)));
    assertFalse(LiveFragment.sameChannel(null, channel("CCTV1", "央视", 1)));
  }

  @Test
  public void televisionKeepsSeparateChannelBrowserAndPlaybackControls() {
    LiveFragment tv = new LiveFragment();
    tv.ui = new TheatreUi(lifecycle.get(), true);
    tv.root = tv.ui.column();
    tv.buildTvLayout();
    assertEquals(LinearLayout.HORIZONTAL, tv.channelsPanel.getOrientation());
    assertEquals(LinearLayout.VERTICAL, tv.groups.getOrientation());
    assertEquals(LiveCatalog.GROUPS.length, tv.groups.getChildCount());
    assertNotNull(findText(tv.root, "播放 / 暂停"));
    assertNotNull(findText(tv.root, "全屏"));
    assertNotNull(findText(tv.root, "线路"));
    assertNotNull(findText(tv.root, "音轨"));
    assertNotNull(findText(tv.root, "频道栏"));
    tv.channels.setAdapter(null);
  }

  private void layout(int width) {
    fragment.root.measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(ui.dp(744), View.MeasureSpec.EXACTLY));
    fragment.root.layout(0, 0, width, ui.dp(744));
  }

  private int topInRoot(View view) {
    int top = 0;
    for (View next = view; next != fragment.root; next = (View) next.getParent())
      top += next.getTop();
    return top;
  }

  private static LiveCatalog.Channel channel(String name, String group, int routes) {
    LiveCatalog.Channel result = new LiveCatalog.Channel(name, group);
    for (int i = 0; i < routes; i++) result.urls.add("https://example.test/" + i + ".m3u8");
    return result;
  }

  private static TextView findText(View view, String text) {
    if (view instanceof TextView && ((TextView) view).getText().toString().equals(text))
      return (TextView) view;
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) {
        TextView found = findText(group.getChildAt(i), text);
        if (found != null) return found;
      }
    }
    return null;
  }
}
