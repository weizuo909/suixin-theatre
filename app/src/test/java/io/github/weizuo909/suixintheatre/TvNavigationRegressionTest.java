package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;
import static org.junit.Assert.*;

import android.os.Looper;
import android.view.View;
import android.view.KeyEvent;
import android.widget.ListView;
import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import java.time.Duration;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/** Real fragment/focus transitions with local catalogue rows; no external source is needed. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w960dp-h540dp-mdpi")
public class TvNavigationRegressionTest {
  public static class FixtureActivity extends TheatreActivity {
    @NonNull
    @Override
    public ViewModelProvider.Factory getDefaultViewModelProviderFactory() {
      return new ViewModelProvider.Factory() {
        @NonNull
        public <T extends ViewModel> T create(@NonNull Class<T> type) {
          CatalogRepository repository = new CatalogRepository(getApplication());
          repository.closed = true;
          TheatreModel model = new TheatreModel(getApplication(), repository);
          model.search = "回归样本";
          for (Kind kind : new Kind[] {Kind.SHORT, Kind.SERIES, Kind.MOVIE}) {
            for (String query : new String[] {"", model.search}) {
              Filter filter = new Filter(kind, "", "", "", query);
              TheatreModel.Listing listing = new TheatreModel.Listing(filter);
              try {
                listing.items.add(new Content(new JSONObject()
                    .put("source_id", kind == Kind.SHORT ? "hema" : "liangzi")
                    .put("source_item_id", kind.name())
                    .put("series_id", "liangzi:" + kind.name())
                    .put("series_name", "回归样本")
                    .put("is_movie", kind == Kind.MOVIE)));
              } catch (Exception e) {
                throw new AssertionError(e);
              }
              listing.more = false;
              listing.state.setValue(listing);
              model.listings.put(filter.cacheKey(), listing);
            }
          }
          return type.cast(model);
        }
      };
    }

    @Override
    void warmVoice() {}
  }

  void layout(TheatreActivity activity) {
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    activity.root.measure(View.MeasureSpec.makeMeasureSpec(960, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY));
    activity.root.layout(0, 0, 960, 540);
    Shadows.shadowOf(Looper.getMainLooper()).idle();
  }

  void clickFocusedCardAndReturn(String module) {
    ActivityController<FixtureActivity> controller = Robolectric.buildActivity(FixtureActivity.class).setup().visible();
    try {
      FixtureActivity activity = controller.get();
      activity.ui = new TheatreUi(activity, true);
      activity.buildShell();
      activity.open(module);
      layout(activity);
      HubFragment page = (HubFragment) activity.getSupportFragmentManager()
          .findFragmentById(TheatreActivity.CONTENT_ID);
      RecyclerView grid = module.equals("查找") ? page.searchResults.view : page.grid;
      Kind kind = module.equals("电影") ? Kind.MOVIE : module.equals("电视剧") ? Kind.SERIES : Kind.SHORT;
      String identity = new ContentKey(kind, kind == Kind.SHORT ? "hema" : "liangzi", kind.name()).stable();
      View card = grid.findViewWithTag(identity);
      assertNotNull("A real result card must be laid out", card);
      assertTrue(card.requestFocus());
      assertTrue(card.performClick());
      assertTrue(activity.getSupportFragmentManager().findFragmentById(TheatreActivity.CONTENT_ID)
          instanceof DetailFragment);
      DetailFragment detail = (DetailFragment) activity.getSupportFragmentManager()
          .findFragmentById(TheatreActivity.CONTENT_ID);
      assertTrue(detail.favoriteButton.requestFocus());
      activity.playerFullscreen();
      activity.back();
      assertFalse(activity.fullscreen);
      assertTrue("Leaving the player should return to the detail action", detail.favoriteButton.hasFocus());
      activity.back();
      layout(activity);
      assertEquals(module, activity.visibleModule());
      assertEquals(identity, activity.root.findFocus().getTag());
      assertEquals(0, activity.getSupportFragmentManager().getBackStackEntryCount());
    } finally {
      controller.pause().stop().destroy();
    }
  }

  @Test public void seriesCardOpensAndBackRestoresFocus() { clickFocusedCardAndReturn("电视剧"); }
  @Test public void movieCardOpensAndBackRestoresFocus() { clickFocusedCardAndReturn("电影"); }
  @Test public void searchCardOpensAndBackRestoresFocus() { clickFocusedCardAndReturn("查找"); }

  @Test
  public void independentSelectorsCommitOnlyOnConfirmationAndBackCancels() {
    ActivityController<FixtureActivity> controller = Robolectric.buildActivity(FixtureActivity.class).setup().visible();
    try {
      FixtureActivity activity = controller.get();
      activity.ui = new TheatreUi(activity, true);
      activity.buildShell();
      activity.open("电影");
      layout(activity);
      View genre = activity.content.findViewWithTag("filter:类型:全部");
      assertNotNull(genre);
      assertTrue(genre.requestFocus());
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250));
      assertEquals("全部", activity.model.filters.get("电影")[0]);
      genre.performClick();
      ListView choices = activity.popup.getListView();
      choices.setSelection(2);
      assertEquals("全部", activity.model.filters.get("电影")[0]);
      activity.back();
      assertFalse(activity.popup.isShowing());
      assertEquals("全部", activity.model.filters.get("电影")[0]);
      genre.performClick();
      choose(activity, "动作");
      layout(activity);
      assertEquals("动作", activity.model.filters.get("电影")[0]);
      assertEquals("filter:类型:动作", activity.root.findFocus().getTag());
      View area = activity.content.findViewWithTag("filter:地区:全部");
      assertTrue(area.requestFocus());
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250));
      assertEquals("动作", activity.model.filters.get("电影")[0]);
      area.performClick();
      choose(activity, "美国");
      layout(activity);
      assertEquals("动作", activity.model.filters.get("电影")[0]);
      assertEquals("美国", activity.model.filters.get("电影")[1]);
      assertEquals("filter:地区:美国", activity.root.findFocus().getTag());
      assertTrue(activity.content.findViewWithTag("filter:年份:全部").requestFocus());
      assertEquals("动作", activity.model.filters.get("电影")[0]);
      assertEquals("美国", activity.model.filters.get("电影")[1]);
    } finally {
      controller.pause().stop().destroy();
    }
  }

  void choose(TheatreActivity activity, String value) {
    ListView choices = activity.popup.getListView();
    for (int i = 0; i < choices.getAdapter().getCount(); i++) {
      if (!value.equals(choices.getAdapter().getItem(i).toString())) continue;
      choices.performItemClick(null, i, choices.getAdapter().getItemId(i));
      return;
    }
    fail("Missing choice: " + value);
  }

  @Test public void tabArrowsMoveFocusWithoutReplacingTheCurrentPage() {
    ActivityController<FixtureActivity> controller = Robolectric.buildActivity(FixtureActivity.class).setup().visible();
    try {
      FixtureActivity activity = controller.get();
      activity.ui = new TheatreUi(activity, true);
      activity.buildShell();
      activity.open("电影");
      assertTrue(activity.nav.findViewWithTag("电影").requestFocus());
      for (int key : new int[] {KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT}) {
        assertTrue(activity.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key)));
        assertEquals("电影", activity.visibleModule());
      }
      assertTrue(activity.nav.findViewWithTag("查找").requestFocus());
      assertEquals("电影", activity.visibleModule());
      activity.nav.findFocus().performClick();
      assertEquals("查找", activity.visibleModule());
      assertEquals(0, activity.getSupportFragmentManager().getBackStackEntryCount());
    } finally {
      controller.pause().stop().destroy();
    }
  }

  @Test public void liveCategoriesNeedConfirmationAndBackClosesTheDrawerFirst() {
    ActivityController<FixtureActivity> controller = Robolectric.buildActivity(FixtureActivity.class).setup().visible();
    try {
      FixtureActivity activity = controller.get();
      activity.ui = new TheatreUi(activity, true);
      activity.buildShell();
      activity.open("TV直播");
      activity.model.channels = java.util.Arrays.asList(
          new LiveCatalog.Channel("CCTV-1 综合", "央视"),
          new LiveCatalog.Channel("湖南卫视", "卫视"));
      activity.showLiveChannels(false);
      layout(activity);
      LiveChannelDrawer drawer = activity.liveDrawer;
      assertTrue(drawer.groups.getChildAt(1).requestFocus());
      assertEquals("央视", drawer.group);
      assertEquals("CCTV-1 综合", drawer.adapter.items.get(0).name);
      drawer.groups.getChildAt(1).performClick();
      layout(activity);
      assertEquals("卫视", drawer.group);
      View channel = drawer.channels.findViewHolderForAdapterPosition(0).itemView;
      assertTrue(channel.requestFocus());
      assertEquals("湖南卫视", activity.model.focus.get("live:focus:卫视"));
      activity.back();
      assertNull(activity.liveDrawer);
      assertTrue(activity.fullscreen);
      activity.showLiveChannels(false);
      layout(activity);
      assertEquals("卫视", activity.liveDrawer.group);
      assertEquals("live-channel:卫视:湖南卫视", activity.root.findFocus().getTag());
      activity.back();
      activity.back();
      layout(activity);
      assertFalse(activity.fullscreen);
      assertEquals("首页", activity.visibleModule());
      assertEquals("home-quick:TV直播", activity.root.findFocus().getTag());
    } finally {
      controller.pause().stop().destroy();
    }
  }
}
