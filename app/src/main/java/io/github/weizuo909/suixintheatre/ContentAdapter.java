package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;

import android.view.*;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.*;
import com.bumptech.glide.Glide;
import java.util.*;

final class ContentAdapter
    extends androidx.recyclerview.widget.ListAdapter<Content, ContentAdapter.Holder> {
  interface Selection {
    void click(Content c);

    void focus(Content c);

    default boolean removable() {
      return false;
    }

    default void remove(Content c) {}
  }

  final Fragment fragment;
  final TheatreUi ui;
  final Selection selection;
  final boolean landscape, progress;
  int width;

  enum PhoneStyle {
    BROWSE,
    HOME,
    CONTINUE,
    MY_CONTINUE,
    SEARCH
  }

  PhoneStyle phoneStyle = PhoneStyle.BROWSE;

  int artHeight(int type) {
    if (!ui.tv && phoneStyle == PhoneStyle.MY_CONTINUE) return Math.round(width * 84f / 174f);
    if (!ui.tv && phoneStyle == PhoneStyle.SEARCH) return Math.round(width * 151f / 120f);
    if (!ui.tv && phoneStyle == PhoneStyle.HOME) return Math.round(width * 111f / 113f);
    if (!ui.tv && phoneStyle == PhoneStyle.CONTINUE) return Math.round(width * 56f / 174f);
    return Math.round(width * ratio(type));
  }

  static final DiffUtil.ItemCallback<Content> DIFF =
      new DiffUtil.ItemCallback<>() {
        public boolean areItemsTheSame(@NonNull Content a, @NonNull Content b) {
          return a.key.equals(b.key);
        }

        public boolean areContentsTheSame(@NonNull Content a, @NonNull Content b) {
          return a.raw.toString().equals(b.raw.toString());
        }
      };

  ContentAdapter(
      Fragment f, TheatreUi ui, int width, boolean landscape, boolean progress, Selection s) {
    super(DIFF);
    fragment = f;
    this.ui = ui;
    this.width = width;
    this.landscape = landscape;
    this.progress = progress;
    selection = s;
    setHasStableIds(true);
  }

  @Override
  public long getItemId(int at) {
    long hash = 0xcbf29ce484222325L;
    for (char c : getItem(at).key.stable().toCharArray()) {
      hash ^= c;
      hash *= 0x100000001b3L;
    }
    return hash;
  }

  static class Holder extends RecyclerView.ViewHolder {
    ImageView image;
    TextView title, meta, remove;
    ProgressBar progress;

    Holder(View v, ImageView i, TextView t, TextView m, ProgressBar p, TextView r) {
      super(v);
      image = i;
      title = t;
      meta = m;
      progress = p;
      remove = r;
    }
  }

  @Override
  public int getItemViewType(int position) {
    return getItem(position).key.kind.ordinal();
  }

  float ratio(int type) {
    return landscape
        ? (ui.tv ? (progress ? .39f : .44f) : .52f)
        : type == Kind.MOVIE.ordinal()
            ? (ui.tv ? 1.38f : .95f)
            : type == Kind.SERIES.ordinal()
                ? (ui.tv ? 1.5f : 246f / 180f)
                : (ui.tv ? 1.32f : 1.25f);
  }

  @NonNull
  public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
    if (!ui.tv) {
      RecyclerView.LayoutManager layout =
          parent instanceof RecyclerView ? ((RecyclerView) parent).getLayoutManager() : null;
      boolean vertical =
          layout instanceof LinearLayoutManager
              && ((LinearLayoutManager) layout).getOrientation() == RecyclerView.VERTICAL;
      return phoneHolder(type, vertical);
    }
    LinearLayout card = ui.column();
    card.setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(5));
    card.setBackground(ui.selectable(ui.PANEL));
    card.setFocusable(true);
    card.setClickable(true);
    RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(width, -2);
    lp.setMargins(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(6));
    card.setLayoutParams(lp);
    ImageView art = new ImageView(ui.context);
    art.setScaleType(ImageView.ScaleType.CENTER_CROP);
    art.setBackground(ui.background(0xff1f3052, 6, 0));
    art.setClipToOutline(true);
    FrameLayout poster = new FrameLayout(ui.context);
    poster.addView(art, new FrameLayout.LayoutParams(-1, -1));
    TextView title = ui.text("", ui.tv ? 12 : 14, true);
    title.setTextColor(0xffffffff);
    title.setMaxLines(2);
    title.setEllipsize(android.text.TextUtils.TruncateAt.END);
    title.setPadding(ui.dp(6), ui.dp(18), ui.dp(6), ui.dp(5));
    title.setBackground(
        new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {0x0007121e, 0xdd07121e}));
    poster.addView(title, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    card.addView(poster, new LinearLayout.LayoutParams(-1, (int) (width * ratio(type))));
    TextView meta = ui.text("", ui.tv ? 10 : 11, false);
    meta.setTextColor(ui.MUTED);
    meta.setMaxLines(2);
    meta.setPadding(ui.dp(4), 0, ui.dp(3), 0);
    card.addView(meta);
    ProgressBar bar = new ProgressBar(ui.context, null, android.R.attr.progressBarStyleHorizontal);
    bar.setMax(1000);
    bar.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.BLUE));
    card.addView(bar, new LinearLayout.LayoutParams(-1, ui.dp(3)));
    bar.setVisibility(progress ? View.VISIBLE : View.GONE);
    TextView remove = ui.button("删除记录", () -> {});
    remove.setTextSize(ui.sp(ui.tv ? 10 : 12));
    remove.setVisibility(selection.removable() ? View.VISIBLE : View.GONE);
    card.addView(remove, new LinearLayout.LayoutParams(-1, -2));
    return new Holder(card, art, title, meta, bar, remove);
  }

  Holder phoneHolder(int type, boolean vertical) {
    LinearLayout card = ui.column();
    card.setBackground(ui.selectable(ui.PANEL, 10));
    card.setClipToOutline(true);
    card.setFocusable(true);
    card.setClickable(true);
    RecyclerView.LayoutParams size = new RecyclerView.LayoutParams(width, -2);
    if (phoneStyle == PhoneStyle.BROWSE) size.setMargins(ui.dp(4), 0, ui.dp(4), ui.dp(8));
    else
      size.setMargins(0, 0, ui.dp(10), phoneStyle == PhoneStyle.SEARCH && vertical ? ui.dp(8) : 0);
    card.setLayoutParams(size);
    FrameLayout imageBox = new FrameLayout(ui.context);
    ImageView art = new ImageView(ui.context);
    art.setScaleType(ImageView.ScaleType.CENTER_CROP);
    imageBox.addView(art, new FrameLayout.LayoutParams(-1, -1));
    TextView title = ui.text("", 12, true);
    title.setTextColor(0xffffffff);
    title.setSingleLine();
    title.setEllipsize(android.text.TextUtils.TruncateAt.END);
    title.setPadding(ui.dp(8), 0, ui.dp(8), 0);
    title.setGravity(Gravity.CENTER_VERTICAL);
    title.setBackground(
        new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {0x0007121e, 0xdd07121e}));
    imageBox.addView(title, new FrameLayout.LayoutParams(-1, ui.dp(34), Gravity.BOTTOM));
    card.addView(imageBox, new LinearLayout.LayoutParams(-1, artHeight(type)));
    TextView meta =
        ui.text("", phoneStyle == PhoneStyle.CONTINUE ? 11 : 10, phoneStyle == PhoneStyle.CONTINUE);
    meta.setSingleLine();
    meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
    meta.setTextColor(ui.MUTED);
    meta.setPadding(ui.dp(8), 0, ui.dp(8), 0);
    meta.setGravity(Gravity.CENTER_VERTICAL);
    int metadata =
        phoneStyle == PhoneStyle.MY_CONTINUE ? 20 : phoneStyle == PhoneStyle.CONTINUE ? 28 : 24;
    card.addView(
        meta,
        new LinearLayout.LayoutParams(
            -1, Math.max(ui.dp(metadata), meta.getLineHeight() + ui.dp(6))));
    if (phoneStyle == PhoneStyle.SEARCH) meta.setVisibility(View.GONE);
    ProgressBar bar = new ProgressBar(ui.context, null, android.R.attr.progressBarStyleHorizontal);
    bar.setMax(1000);
    bar.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.BLUE));
    bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff2a3b54));
    card.addView(bar, new LinearLayout.LayoutParams(-1, ui.dp(3)));
    bar.setVisibility(progress ? View.INVISIBLE : View.GONE);
    TextView remove = ui.textLink("删除记录", 12, () -> {});
    remove.setVisibility(selection.removable() ? View.VISIBLE : View.GONE);
    card.addView(remove, new LinearLayout.LayoutParams(-1, ui.dp(30)));
    return new Holder(card, art, title, meta, bar, remove);
  }

  public void onBindViewHolder(@NonNull Holder h, int position) {
    Content c = getItem(position);
    h.title.setText(c.title);
    String info = c.summary;
    if (info.isEmpty()) {
      int n = c.raw.optInt("accessible_episode_cnt", c.raw.optInt("episode_cnt"));
      String countLabel = "hongguo".equals(c.key.source) ? "官网列出 " : "当前可播 ";
      info = n > 0 ? countLabel + n + " 集" : String.join(" · ", c.genres);
    }
    h.meta.setText(info);
    h.itemView.setContentDescription(c.title + "，" + info);
    h.itemView.setTag(c.key.stable());
    h.remove.setContentDescription("删除记录：" + c.title);
    h.remove.setOnClickListener(v -> selection.remove(c));
    h.itemView.setOnClickListener(v -> selection.click(c));
    h.itemView.setOnFocusChangeListener(
        (v, focus) -> {
          if (focus) selection.focus(c);
        });
    ViewGroup.LayoutParams cardSize = h.itemView.getLayoutParams();
    cardSize.width = width;
    h.itemView.setLayoutParams(cardSize);
    int height = artHeight(c.key.kind.ordinal());
    View imageContainer = (View) h.image.getParent();
    ViewGroup.LayoutParams imageSize = imageContainer.getLayoutParams();
    imageSize.height = height;
    imageContainer.setLayoutParams(imageSize);
    ui.image(fragment, h.image, c.cover, width, height);
    long duration = c.raw.optLong("duration_ms"), positionMs = c.raw.optLong("position");
    h.progress.setVisibility(progress ? (duration > 0 ? View.VISIBLE : View.INVISIBLE) : View.GONE);
    h.progress.setProgress(duration > 0 ? (int) Math.min(1000, positionMs * 1000 / duration) : 0);
  }

  @Override
  public void onViewRecycled(@NonNull Holder h) {
    Glide.with(fragment).clear(h.image);
    h.itemView.setOnFocusChangeListener(null);
    super.onViewRecycled(h);
  }
}
