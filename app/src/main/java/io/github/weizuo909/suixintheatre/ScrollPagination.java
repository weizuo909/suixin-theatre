package io.github.weizuo909.suixintheatre;

import android.view.*;
import androidx.recyclerview.widget.*;

/** Connects a virtualized list's viewport and remote-control focus to bounded page demand. */
final class ScrollPagination implements AutoCloseable {
  final RecyclerView list;
  final TheatreModel model;
  final TheatreModel.Listing listing;
  final AutoPagination demand = new AutoPagination();
  final RecyclerView.Adapter<?> adapter;
  boolean closed, posted;
  final Runnable check =
      () -> {
        posted = false;
        checkNow();
      };
  final RecyclerView.OnScrollListener scroll =
      new RecyclerView.OnScrollListener() {
        @Override
        public void onScrollStateChanged(RecyclerView view, int state) {
          if (state == RecyclerView.SCROLL_STATE_DRAGGING) demand.userScrolled();
        }

        @Override
        public void onScrolled(RecyclerView view, int dx, int dy) {
          schedule();
        }
      };
  final RecyclerView.AdapterDataObserver data =
      new RecyclerView.AdapterDataObserver() {
        @Override
        public void onChanged() {
          schedule();
        }

        @Override
        public void onItemRangeInserted(int position, int count) {
          schedule();
        }

        @Override
        public void onItemRangeRemoved(int position, int count) {
          schedule();
        }

        @Override
        public void onItemRangeChanged(int position, int count) {
          schedule();
        }
      };
  final View.OnLayoutChangeListener layout = (v, l, t, r, b, ol, ot, or, ob) -> schedule();
  final ViewTreeObserver.OnGlobalFocusChangeListener focus = (old, current) -> focused(current);

  void focused(View current) {
    if (current != null && list.findContainingItemView(current) != null) {
      demand.userScrolled();
      schedule();
    }
  }

  final RecyclerView.OnItemTouchListener touch =
      new RecyclerView.SimpleOnItemTouchListener() {
        float startY;

        @Override
        public boolean onInterceptTouchEvent(RecyclerView view, android.view.MotionEvent event) {
          if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN)
            startY = event.getY();
          else if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP
              && Math.abs(event.getY() - startY) > 24) {
            demand.userScrolled();
            schedule();
          }
          return false;
        }
      };

  ScrollPagination(RecyclerView list, TheatreModel model, TheatreModel.Listing listing) {
    this.list = list;
    this.model = model;
    this.listing = listing;
    adapter = list.getAdapter();
    list.addOnScrollListener(scroll);
    list.addOnLayoutChangeListener(layout);
    list.addOnItemTouchListener(touch);
    adapter.registerAdapterDataObserver(data);
    list.getViewTreeObserver().addOnGlobalFocusChangeListener(focus);
    schedule();
  }

  void schedule() {
    if (!closed && !posted) {
      posted = true;
      list.post(check);
    }
  }

  void checkNow() {
    if (closed || !list.isAttachedToWindow() || !list.isShown()) return;
    RecyclerView.LayoutManager manager = list.getLayoutManager();
    if (!(manager instanceof LinearLayoutManager)) return;
    int count = adapter.getItemCount();
    int rows =
        manager instanceof GridLayoutManager ? ((GridLayoutManager) manager).getSpanCount() : 1;
    int last = ((LinearLayoutManager) manager).findLastVisibleItemPosition();
    View focused = list.findFocus();
    View item = focused == null ? null : list.findContainingItemView(focused);
    if (item != null) last = Math.max(last, list.getChildAdapterPosition(item));
    boolean near = count == 0 || last >= Math.max(0, count - rows * 2);
    if (demand.claim(
        listing.generation, listing.loading, listing.more, listing.pageAdvanced, count, near))
      model.load(listing, false);
  }

  @Override
  public void close() {
    if (closed) return;
    closed = true;
    list.removeCallbacks(check);
    list.removeOnScrollListener(scroll);
    list.removeOnLayoutChangeListener(layout);
    list.removeOnItemTouchListener(touch);
    adapter.unregisterAdapterDataObserver(data);
    if (list.getViewTreeObserver().isAlive())
      list.getViewTreeObserver().removeOnGlobalFocusChangeListener(focus);
  }
}
