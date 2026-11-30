package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;

import android.os.Parcelable;
import android.view.*;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.recyclerview.widget.*;
import java.util.*;

/** One virtualized search surface; each content type retains its own repository cursor. */
final class PagedSearchResults implements AutoCloseable {
  final HubFragment fragment;
  final TheatreUi ui;
  final TheatreModel model;
  final View container;
  final RecyclerView view;
  final TextView status;
  final GridLayoutManager layout;
  final List<Group> groups = new ArrayList<>();
  final String stateKey;
  boolean closed, posted, restored;
  final Runnable check =
      () -> {
        posted = false;
        checkNow();
      };
  final ViewTreeObserver.OnGlobalFocusChangeListener focus =
      (old, current) -> focusChanged(current);
  final RecyclerView.OnScrollListener scroll =
      new RecyclerView.OnScrollListener() {
        @Override
        public void onScrollStateChanged(RecyclerView v, int state) {
          if (state == RecyclerView.SCROLL_STATE_DRAGGING)
            for (Group group : groups) group.demand.userScrolled();
        }

        @Override
        public void onScrolled(RecyclerView v, int dx, int dy) {
          schedule();
        }
      };
  final RecyclerView.OnItemTouchListener touch =
      new RecyclerView.SimpleOnItemTouchListener() {
        float startY;

        @Override
        public boolean onInterceptTouchEvent(RecyclerView v, MotionEvent e) {
          if (e.getActionMasked() == MotionEvent.ACTION_DOWN) startY = e.getY();
          else if (e.getActionMasked() == MotionEvent.ACTION_UP
              && Math.abs(e.getY() - startY) > 24) {
            for (Group group : groups) group.demand.userScrolled();
            schedule();
          }
          return false;
        }
      };

  PagedSearchResults(HubFragment fragment, String query, String type) {
    this.fragment = fragment;
    ui = fragment.ui;
    model = fragment.model;
    stateKey = "search-results:" + type + ":" + query;
    view = new RecyclerView(ui.context);
    view.setTag("search-results-grid");
    view.setPadding(ui.dp(ui.tv ? 24 : 8), 0, ui.dp(ui.tv ? 24 : 8), ui.dp(12));
    view.setClipToPadding(false);
    view.setItemAnimator(null);
    android.widget.FrameLayout page = new android.widget.FrameLayout(ui.context);
    container = page;
    page.addView(view, new android.widget.FrameLayout.LayoutParams(-1, -1));
    status = ui.text("正在查找…", 15, false);
    status.setTag("search-status");
    status.setGravity(android.view.Gravity.CENTER);
    status.setTextColor(ui.MUTED);
    status.setPadding(ui.dp(16), ui.dp(24), ui.dp(16), ui.dp(24));
    page.addView(status, new android.widget.FrameLayout.LayoutParams(-1, -2));
    int columns = ui.tv ? 6 : HubFragment.phoneColumns(fragment.windowUnits() - 16);
    layout = new GridLayoutManager(ui.context, columns);
    view.setLayoutManager(layout);
    List<RecyclerView.Adapter<? extends RecyclerView.ViewHolder>> adapters = new ArrayList<>();
    String[] names = {"短剧", "电视剧", "电影"};
    Kind[] kinds = {Kind.SHORT, Kind.SERIES, Kind.MOVIE};
    for (int i = 0; i < names.length; i++)
      if (type.equals("全部") || type.equals(names[i])) {
        Group group = new Group(names[i], kinds[i], query, columns);
        groups.add(group);
        adapters.add(group.heading);
        adapters.add(group.cards);
      }
    view.setAdapter(
        new ConcatAdapter(
            new ConcatAdapter.Config.Builder()
                .setStableIdMode(ConcatAdapter.Config.StableIdMode.ISOLATED_STABLE_IDS)
                .build(),
            adapters));
    layout.setSpanSizeLookup(
        new GridLayoutManager.SpanSizeLookup() {
          @Override
          public int getSpanSize(int position) {
            int start = 0;
            for (Group group : groups) {
              if (group.heading.getItemCount() > 0 && position == start)
                return layout.getSpanCount();
              start += group.heading.getItemCount() + group.cards.getItemCount();
            }
            return 1;
          }
        });
    view.addOnScrollListener(scroll);
    view.addOnItemTouchListener(touch);
    view.getViewTreeObserver().addOnGlobalFocusChangeListener(focus);
    view.addOnLayoutChangeListener(
        (v, l, t, r, b, ol, ot, or, ob) -> {
          if (!ui.tv) {
            int width = r - l - view.getPaddingLeft() - view.getPaddingRight();
            int cols =
                HubFragment.phoneColumns(
                    Math.round(
                        width
                            / (ui.context.getResources().getDisplayMetrics().density * ui.scale)));
            if (layout.getSpanCount() != cols) layout.setSpanCount(cols);
            int cardWidth = width / cols - ui.dp(8);
            for (Group group : groups)
              if (cardWidth > 0 && group.cards.width != cardWidth) {
                group.cards.width = cardWidth;
                view.post(
                    () -> {
                      if (!closed) group.cards.notifyDataSetChanged();
                    });
              }
          }
          schedule();
        });
    for (Group group : groups) group.observe();
    updateStatus();
    schedule();
  }

  void updateStatus() {
    if (closed) return;
    for (Group group : groups)
      if (group.heading.visible) {
        status.setVisibility(View.GONE);
        return;
      }
    boolean loading = false, error = false, more = false;
    for (Group group : groups) {
      loading |= group.listing.loading;
      error |= !group.listing.errors.isEmpty();
      more |= group.listing.more;
    }
    status.setVisibility(View.VISIBLE);
    status.setText(
        loading
            ? "正在查找…"
            : error
                ? "部分来源暂不可用，点击重试"
                : more ? "暂未找到，点击继续查找" : "没有找到符合的作品");
    status.setClickable(!loading && (error || more));
    status.setOnClickListener(
        !loading && (error || more)
            ? v -> {
              for (Group group : groups) {
                if (!group.listing.errors.isEmpty()) model.load(group.listing, true);
                else if (group.listing.more) {
                  group.demand.userScrolled();
                  model.load(group.listing, false);
                }
              }
            }
            : null);
  }

  void focusChanged(View focused) {
    if (closed || focused == null) return;
    View card = view.findContainingItemView(focused);
    if (card == null) return;
    int position = view.getChildAdapterPosition(card), start = 0;
    for (Group group : groups) {
      int cardsStart = start + group.heading.getItemCount();
      int end = cardsStart + group.cards.getItemCount();
      if (position >= cardsStart && position < end) group.demand.userScrolled();
      start = end;
    }
    schedule();
  }

  void schedule() {
    if (!closed && !posted) {
      posted = true;
      view.post(check);
    }
  }

  void checkNow() {
    if (closed || !view.isAttachedToWindow() || !view.isShown()) return;
    int first = layout.findFirstVisibleItemPosition(), last = layout.findLastVisibleItemPosition();
    int start = 0;
    for (Group group : groups) {
      int end = start + group.heading.getItemCount() + group.cards.getItemCount();
      boolean near =
          group.cards.getItemCount() == 0
              || (first >= 0
                  && last >= 0
                  && first < end
                  && last >= Math.max(start, end - layout.getSpanCount() * 2));
      TheatreModel.Listing l = group.listing;
      if (group.demand.claim(
          l.generation, l.loading, l.more, l.pageAdvanced, group.cards.getItemCount(), near))
        model.load(l, false);
      start = end;
    }
  }

  void restore() {
    if (restored) return;
    for (Group group : groups) if (group.listing.loading && group.cards.getItemCount() == 0) return;
    restored = true;
    Parcelable saved = model.scroll.remove(stateKey);
    if (saved != null) layout.onRestoreInstanceState(saved);
    String selected = model.focus.get(stateKey);
    if (selected != null)
      view.post(
          () -> {
            if (!closed) {
              View target = view.findViewWithTag(selected);
              if (target != null && fragment.host.restoreContentFocus) target.requestFocus();
            }
          });
  }

  @Override
  public void close() {
    if (closed) return;
    closed = true;
    model.scroll.put(stateKey, layout.onSaveInstanceState());
    view.removeCallbacks(check);
    view.removeOnScrollListener(scroll);
    view.removeOnItemTouchListener(touch);
    if (view.getViewTreeObserver().isAlive())
      view.getViewTreeObserver().removeOnGlobalFocusChangeListener(focus);
    ui.clearImages(view);
  }

  final class Group {
    final String name;
    final TheatreModel.Listing listing;
    final AutoPagination demand = new AutoPagination();
    final ContentAdapter cards;
    final Heading heading;

    Group(String name, Kind kind, String query, int columns) {
      this.name = name;
      listing = model.listing(new Filter(kind, "", "", "", query));
      fragment.observed.add(listing);
      cards =
          new ContentAdapter(
              fragment,
              ui,
              ui.dp((fragment.windowUnits() - 32) / columns - 8),
              false,
              false,
              new ContentAdapter.Selection() {
                public void click(Content content) {
                  model.focus.put(stateKey, content.key.stable());
                  fragment.host.showDetail(content);
                }

                public void focus(Content content) {
                  model.focus.put(stateKey, content.key.stable());
                  schedule();
                }
              });
      if (!ui.tv) cards.phoneStyle = ContentAdapter.PhoneStyle.SEARCH;
      heading = new Heading(this);
    }

    void observe() {
      listing.state.observe(
          fragment.getViewLifecycleOwner(),
          state -> {
            if (closed) return;
            List<Content> visible = new ArrayList<>();
            for (Content content : state.items)
              if (fragment.host.acceptOrientation(content, "全部方向")) visible.add(content);
            boolean hasItems = !visible.isEmpty();
            if (heading.visible != hasItems) {
              heading.visible = hasItems;
              if (hasItems) heading.notifyItemInserted(0);
              else heading.notifyItemRemoved(0);
            } else if (hasItems) heading.notifyItemChanged(0);
            cards.submitList(
                visible,
                () -> {
                  if (!closed) {
                    restore();
                    schedule();
                  }
                });
            updateStatus();
            schedule();
          });
    }
  }

  final class Heading extends RecyclerView.Adapter<HeadingHolder> {
    final Group group;
    boolean visible;

    Heading(Group group) {
      this.group = group;
      setHasStableIds(true);
    }

    public long getItemId(int position) {
      return 0;
    }

    public int getItemCount() {
      return visible ? 1 : 0;
    }

    public HeadingHolder onCreateViewHolder(ViewGroup parent, int type) {
      LinearLayout row = ui.column();
      row.setPadding(ui.dp(5), ui.dp(10), ui.dp(5), ui.dp(6));
      row.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
      TextView title = ui.text(group.name, ui.tv ? 17 : 16, true), status = ui.text("", 11, false);
      status.setTextColor(ui.MUTED);
      row.addView(title);
      row.addView(status);
      TextView retry =
          ui.textLink(
              "重试",
              12,
              () -> {
                group.demand.userScrolled();
                model.load(group.listing, !group.listing.more);
              });
      retry.setTag("retry-search:" + group.name);
      row.addView(retry);
      return new HeadingHolder(row, title, status, retry);
    }

    public void onBindViewHolder(HeadingHolder holder, int position) {
      holder.title.setText(group.name);
      String state = fragment.stateText(group.listing);
      holder.status.setText(state);
      holder.status.setVisibility(state.isEmpty() ? View.GONE : View.VISIBLE);
      holder.retry.setVisibility(
          !group.listing.loading && !group.listing.errors.isEmpty() ? View.VISIBLE : View.GONE);
    }
  }

  static final class HeadingHolder extends RecyclerView.ViewHolder {
    final TextView title, status, retry;

    HeadingHolder(View view, TextView title, TextView status, TextView retry) {
      super(view);
      this.title = title;
      this.status = status;
      this.retry = retry;
    }
  }
}
