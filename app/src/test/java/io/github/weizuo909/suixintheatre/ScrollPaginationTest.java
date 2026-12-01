package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;
import static org.junit.Assert.*;

import android.app.Activity;
import android.app.Application;
import android.os.Looper;
import android.view.*;
import android.widget.TextView;
import androidx.recyclerview.widget.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, qualifiers = "w320dp-h480dp-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class ScrollPaginationTest {
  ActivityController<Activity> activity;
  CatalogRepository repository;
  TheatreModel model;
  TheatreModel.Listing listing;
  RecyclerView list;
  ScrollPagination paging;
  AtomicInteger calls = new AtomicInteger();

  JSONObject item(int id) throws Exception {
    return new JSONObject()
        .put("source_id", "hema")
        .put("source_item_id", Integer.toString(id))
        .put("series_id", "hema:" + id)
        .put("series_name", "真实条目" + id);
  }

  @Before
  public void setup() throws Exception {
    Application app = RuntimeEnvironment.getApplication();
    app.deleteDatabase("theatre.db");
    repository =
        new CatalogRepository(
            app,
            new SourceCatalog(
                Collections.singletonList(
                    new SourceCatalog.Source() {
                      public String id() {
                        return "hema";
                      }

                      public String name() {
                        return "星河";
                      }

                      public JSONObject detail(String id) {
                        return new JSONObject();
                      }

                      public SourceCatalog.Page fetch(String query, int page) throws Exception {
                        assertEquals(2, page);
                        calls.incrementAndGet();
                        return new SourceCatalog.Page(
                            Collections.singletonList(item(25)), false, 0);
                      }
                    })));
    model = new TheatreModel(app, repository);
    listing = new TheatreModel.Listing(new Filter(Kind.SHORT, "", "", "", ""));
    listing.cursor = new Cursor();
    listing.cursor.pages.put("hema:0", 2);
    listing.generation = 1;
    for (int i = 1; i <= 24; i++) {
      Content c = new Content(item(i));
      listing.items.add(c);
      listing.cursor.seen.add(c.key.stable());
    }
    activity = Robolectric.buildActivity(Activity.class).setup().visible();
    list = new RecyclerView(activity.get());
    list.setLayoutManager(new GridLayoutManager(activity.get(), 3));
    list.setItemAnimator(null);
    RecyclerView.Adapter<RecyclerView.ViewHolder> adapter =
        new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
          public int getItemCount() {
            return listing.items.size();
          }

          public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) {
            TextView card = new TextView(parent.getContext());
            card.setFocusable(true);
            card.setFocusableInTouchMode(true);
            card.setLayoutParams(new RecyclerView.LayoutParams(-1, 64));
            return new RecyclerView.ViewHolder(card) {};
          }

          public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            ((TextView) holder.itemView).setText(listing.items.get(position).title);
          }
        };
    list.setAdapter(adapter);
    activity.get().setContentView(list, new ViewGroup.LayoutParams(320, 192));
    listing.state.observeForever(
        state -> {
          adapter.notifyDataSetChanged();
          if (paging != null) paging.schedule();
        });
    layout();
    paging = new ScrollPagination(list, model, listing);
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    assertTrue(list.isAttachedToWindow());
    assertTrue(list.isShown());
  }

  void layout() {
    list.measure(
        View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(192, View.MeasureSpec.EXACTLY));
    list.layout(0, 0, 320, 192);
  }

  void awaitRequest() throws Exception {
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    while ((calls.get() == 0 || listing.loading) && System.nanoTime() < end) {
      layout();
      Shadows.shadowOf(Looper.getMainLooper()).idle();
      Thread.sleep(10);
    }
    assertEquals(1, calls.get());
    assertFalse(listing.loading);
    assertEquals(25, listing.items.size());
  }

  @Test
  public void scrollingNearTheLastRowRequestsOneNextPageWithoutAButton() throws Exception {
    listing.pageAdvanced = true;
    paging.schedule();
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    assertEquals(0, calls.get());
    list.scrollToPosition(23);
    layout();
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    awaitRequest();
    for (int i = 0; i < 5; i++) paging.schedule();
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    assertEquals(1, calls.get());
  }

  @Test
  public void televisionFocusOnTheLastRowTriggersPagingAndDoesNotMoveFocus() throws Exception {
    list.scrollToPosition(23);
    layout();
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    assertEquals(0, calls.get());
    View target = list.getLayoutManager().findViewByPosition(23);
    assertNotNull(target);
    listing.pageAdvanced = true;
    assertTrue(target.requestFocus());
    awaitRequest();
    assertTrue(list.hasFocus());
  }

  @Test
  public void detachedBindingCannotStartLateRequests() throws Exception {
    listing.pageAdvanced = true;
    paging.close();
    list.scrollToPosition(23);
    layout();
    paging.schedule();
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    assertEquals(0, calls.get());
    assertEquals(1, listing.generation);
  }

  @After
  public void close() {
    if (paging != null) paging.close();
    if (activity != null) activity.pause().stop().destroy();
    if (model != null) model.onCleared();
  }
}
