package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;

import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.annotation.*;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.*;
import java.util.*;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class HubFragment extends Fragment {
  TheatreActivity host;
  TheatreModel model;
  TheatreUi ui;
  LinearLayout root;
  String module;
  TheatreModel.Listing currentListing;
  RecyclerView grid;
  ContentAdapter adapter;
  TextView feedback, more;
  String[] filters;
  LinearLayout preview;
  RequestScope detailRequest;
  String previewId = "", viewStateKey = "";
  final Map<RecyclerView, String> sectionStates = new IdentityHashMap<>();
  final List<TheatreModel.Listing> observed = new ArrayList<>();
  final Handler handler = new Handler(Looper.getMainLooper());
  final List<ScrollPagination> pagination = new ArrayList<>();
  PagedSearchResults searchResults;

  void closePagination() {
    for (ScrollPagination binding : pagination) binding.close();
    pagination.clear();
    if (searchResults != null) {
      searchResults.close();
      searchResults = null;
    }
  }

  public static HubFragment create(String module) {
    HubFragment f = new HubFragment();
    Bundle b = new Bundle();
    b.putString("module", module);
    f.setArguments(b);
    return f;
  }

  @Nullable
  @Override
  public View onCreateView(@NonNull LayoutInflater i, @Nullable ViewGroup p, @Nullable Bundle b) {
    host = (TheatreActivity) requireActivity();
    model = host.model;
    ui = host.ui;
    module = requireArguments().getString("module", "首页");
    root = ui.column();
    root.setBackground(ui.pageBackground());
    return root;
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
    switch (module) {
      case "首页":
        home();
        break;
      case "我的":
        my();
        break;
      case "查找":
        search();
        break;
      case "收藏":
      case "历史":
        library();
        break;
      case "新闻播报":
        news();
        break;
      default:
        browse();
    }
  }

  void heading(String title) {
    if (!ui.tv && module.equals("查找")) {
      FrameLayout header = new FrameLayout(requireContext());
      header.setTag("page-heading");
      TextView centered = ui.text(title, 24, true);
      centered.setGravity(Gravity.CENTER);
      header.addView(centered, new FrameLayout.LayoutParams(-1, -1));
      View back = ui.iconButton("76f89.svg", "返回", host::back);
      FrameLayout.LayoutParams backAt =
          new FrameLayout.LayoutParams(
              ui.dp(44), ui.dp(44), Gravity.LEFT | Gravity.CENTER_VERTICAL);
      backAt.leftMargin = ui.dp(3);
      header.addView(back, backAt);
      root.addView(header, new LinearLayout.LayoutParams(-1, ui.dp(65)));
      return;
    }
    LinearLayout row = ui.row();
    row.setTag("page-heading");
    row.setPadding(ui.dp(ui.tv ? 28 : 16), 0, ui.dp(8), 0);
    if (!ui.tv && !Arrays.asList("首页", "短剧", "电视剧", "电影", "我的").contains(module))
      row.addView(ui.textLink("‹", 24, host::back));
    TextView label = ui.text(title, ui.tv ? 25 : 20, true);
    label.setTag("page-heading-title");
    label.setSingleLine();
    label.setEllipsize(android.text.TextUtils.TruncateAt.END);
    label.setGravity(Gravity.CENTER_VERTICAL);
    row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
    if (!module.equals("收藏") && !module.equals("历史"))
      row.addView(ui.textLink("刷新", 12, this::refreshCurrent));
    if (!module.equals("查找"))
      row.addView(ui.iconButton(ui.tv ? "d6caf.svg" : "39dff.svg", "查找", () -> host.open("查找")));
    row.setMinimumHeight(ui.dp(ui.tv ? 58 : 44));
    root.addView(row, new LinearLayout.LayoutParams(-1, ui.tv ? ui.dp(58) : -2));
  }

  void refreshCurrent() {
    host.sourceOrientation.retry();
    if (observed.isEmpty()) model.refreshLibrary();
    else
      for (TheatreModel.Listing listing : new LinkedHashSet<>(observed)) model.load(listing, true);
  }

  static int phoneColumns(int availableDp) {
    // At 390/400dp the three cards each keep at least 100dp including their gutter.
    return Math.max(1, Math.min(6, availableDp / 108));
  }

  static boolean sidePreview(boolean tv, Kind kind, int availableDp, int smallestWidthDp) {
    if (tv) return kind != Kind.SHORT;
    // A rotated phone is wide but still needs one uninterrupted catalogue grid.
    return smallestWidthDp >= 600 && availableDp >= 700;
  }

  int windowUnits() {
    return Math.round(
        getResources().getDisplayMetrics().widthPixels
            / (getResources().getDisplayMetrics().density * ui.scale));
  }

  void place(FrameLayout parent, View child, int left, int top, int width, int height) {
    FrameLayout.LayoutParams p =
        new FrameLayout.LayoutParams(width < 0 ? width : ui.dp(width), ui.dp(height));
    p.leftMargin = ui.dp(left);
    p.topMargin = ui.dp(top);
    if (width < 0) p.rightMargin = ui.dp(Math.min(left, 21));
    parent.addView(child, p);
  }

  void home() {
    ScrollView scroll = new ScrollView(requireContext());
    LinearLayout body = ui.column();
    scroll.addView(body);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
    FrameLayout hero = new FrameLayout(requireContext());
    ImageView art = new ImageView(requireContext());
    art.setTag("home-hero-art");
    if (ui.tv) {
      hero.setBackground(ui.background(ui.dark ? 0xda10243b : 0xf2ffffff, 12, ui.BORDER));
      FrameLayout poster = new FrameLayout(requireContext());
      poster.setPadding(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(2));
      poster.setBackground(ui.background(ui.PANEL, 8, ui.BORDER));
      art.setScaleType(ImageView.ScaleType.FIT_CENTER);
      poster.addView(art, new FrameLayout.LayoutParams(-1, -1));
      FrameLayout.LayoutParams posterAt =
          new FrameLayout.LayoutParams(ui.dp(168), ui.dp(198), Gravity.RIGHT | Gravity.CENTER_VERTICAL);
      posterAt.rightMargin = ui.dp(24);
      hero.addView(poster, posterAt);
    } else {
      art.setScaleType(ImageView.ScaleType.CENTER_CROP);
      hero.addView(art, new FrameLayout.LayoutParams(-1, -1));
      View shade = new View(requireContext());
      shade.setBackground(
          new android.graphics.drawable.GradientDrawable(
              android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
              new int[] {ui.BG, 0xcc07121e, 0x3007121e}));
      hero.addView(shade, new FrameLayout.LayoutParams(-1, -1));
    }
    TextView title = ui.text("今晚值得看", ui.tv ? 32 : 24, true);
    title.setSingleLine();
    title.setEllipsize(android.text.TextUtils.TruncateAt.END);
    title.setTag("home-hero-title");
    TextView intro = ui.text("正在加载推荐作品", ui.tv ? 13 : 12, false);
    intro.setTextColor(ui.tv ? ui.MUTED : ui.TEXT);
    intro.setMaxLines(2);
    intro.setEllipsize(android.text.TextUtils.TruncateAt.END);
    TextView action = ui.tv ? ui.primary("查看详情  ›", () -> {}) : ui.pill("查看详情  ›", () -> {});
    action.setEnabled(false);
    action.setTag("home-hero-action");
    if (ui.tv) {
      LinearLayout copy = ui.column();
      copy.setPadding(ui.dp(30), ui.dp(24), ui.dp(16), ui.dp(14));
      copy.addView(title);
      ui.gap(copy, 10);
      copy.addView(intro);
      ui.gap(copy, 16);
      LinearLayout actions = ui.row();
      actions.addView(action, new LinearLayout.LayoutParams(ui.dp(132), ui.dp(38)));
      actions.addView(ui.textLink("刷新推荐", 12, this::refreshCurrent));
      copy.addView(actions, new LinearLayout.LayoutParams(-1, ui.dp(38)));
      hero.addView(copy, new FrameLayout.LayoutParams(ui.dp(670), -1));
    } else {
      place(hero, ui.text("随心剧场", 20, true), 14, 10, 180, 28);
      TextView brand = ui.text("好故事，随时相伴", 10, false);
      brand.setTextColor(ui.MUTED);
      place(hero, brand, 14, 38, 180, 16);
      View search = ui.iconButton("39dff.svg", "查找作品", () -> host.open("查找"));
      FrameLayout.LayoutParams searchAt =
          new FrameLayout.LayoutParams(ui.dp(44), ui.dp(44), Gravity.TOP | Gravity.RIGHT);
      searchAt.topMargin = ui.dp(8);
      searchAt.rightMargin = ui.dp(10);
      hero.addView(search, searchAt);
      TextView refresh = ui.textLink("刷新", 12, this::refreshCurrent);
      refresh.setContentDescription("刷新推荐");
      FrameLayout.LayoutParams refreshAt =
          new FrameLayout.LayoutParams(ui.dp(44), ui.dp(36), Gravity.TOP | Gravity.RIGHT);
      refreshAt.topMargin = ui.dp(12);
      refreshAt.rightMargin = ui.dp(56);
      hero.addView(refresh, refreshAt);
      action.setTextSize(ui.sp(13));
      action.setMinHeight(ui.dp(34));
      place(hero, title, 14, 65, -1, 38);
      place(hero, intro, 14, 105, -1, 36);
      place(hero, action, 14, 152, 108, 34);
    }
    hero.setTag("home-hero");
    body.addView(hero, new LinearLayout.LayoutParams(-1, ui.dp(ui.tv ? 222 : 198)));
    {
      LinearLayout quick = ui.row();
      quick.setTag("home-quick-row");
      quick.setPadding(ui.dp(ui.tv ? 28 : 12), ui.dp(8), ui.dp(ui.tv ? 28 : 12), 0);
      String[] names = {"TV直播", "新闻播报"};
      String[] descriptions = {"精彩直播", "聚焦热点"};
      int[] colors = {ui.BLUE, 0xff332b91};
      for (int index = 0; index < names.length; index++) {
        String name = names[index];
        LinearLayout tile = ui.row();
        tile.setTag("home-quick:" + name);
        tile.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
        tile.setBackground(ui.selectable(ui.tv ? ui.PANEL : colors[index], 10));
        tile.setFocusable(true);
        tile.setClickable(true);
        tile.setContentDescription(name);
        tile.setOnClickListener(v -> host.open(name));
        if (ui.tv) {
          ImageView icon = ui.icon(index == 0 ? "a8245.svg" : "e1c89.svg", 24);
          icon.setColorFilter(ui.BLUE);
          tile.addView(icon);
        }
        TextView shortcutTitle = ui.text(ui.tv && index == 0 ? "电视直播" : name, 15, true);
        shortcutTitle.setPadding(ui.tv ? ui.dp(10) : 0, 0, 0, 0);
        shortcutTitle.setTextColor(ui.tv ? ui.TEXT : 0xffffffff);
        tile.addView(shortcutTitle, new LinearLayout.LayoutParams(0, -2, 1));
        TextView sub = ui.text(ui.tv ? (index == 0 ? "央视 · 卫视 · 地方 · 体育  ›" : "新闻热点 · 节目回看  ›") : descriptions[index], 10, false);
        sub.setTextColor(ui.tv ? ui.MUTED : 0xffd3e4ff);
        tile.addView(sub);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, ui.dp(ui.tv ? 56 : 48), 1);
        if (index == 0) size.rightMargin = ui.dp(8);
        quick.addView(tile, size);
      }
      body.addView(quick);
    }
    LinearLayout sections = ui.column();
    sections.setPadding(ui.dp(ui.tv ? 28 : 16), 0, ui.dp(ui.tv ? 28 : 16), ui.dp(20));
    body.addView(sections);
    RecyclerView continuing =
        section(sections, "继续观看", true, true, ui.tv ? 5 : 2, () -> host.open("历史"));
    ContentAdapter historyAdapter = (ContentAdapter) continuing.getAdapter();
    model.history.observe(
        getViewLifecycleOwner(),
        items ->
            historyAdapter.submitList(
                new ArrayList<>(items.subList(0, Math.min(ui.tv ? 5 : 2, items.size())))));
    observeSection(sections, Kind.SHORT, "短剧精选", ui.tv ? 6 : 3, "短剧", "");
    observeSection(sections, Kind.SERIES, "电视剧推荐", ui.tv ? 6 : 3, "电视剧", "");
    TheatreModel.Listing heroData =
        model.listing(new CatalogModels.Filter(Kind.MOVIE, "", "", "", ""));
    observed.add(heroData);
    heroData.state.observe(
        getViewLifecycleOwner(),
        l -> {
          if (!l.items.isEmpty()) {
            Content c = l.items.get(0);
            title.setText(c.title);
            intro.setText(c.intro.isEmpty() ? String.join(" · ", c.genres) : c.intro);
            if (ui.tv) ui.imageFit(this, art, c.cover.isEmpty() ? c.backdrop : c.cover,
                ui.dp(168), ui.dp(198));
            else ui.image(this, art, c.backdrop,
                getResources().getDisplayMetrics().widthPixels, ui.dp(198));
            action.setEnabled(true);
            action.setOnClickListener(v -> host.showDetail(c));
          } else if (!l.loading) {
            intro.setText("推荐暂不可用，可从分类继续查找");
          }
        });
    restoreScroll(scroll, module);
    String returning = model.focus.remove("home:return");
    if (ui.tv && returning != null) scroll.post(() -> {
      View target = scroll.findViewWithTag("home-quick:" + returning);
      if (isAdded() && target != null) target.requestFocus();
    });
    model.refreshLibrary();
  }

  RecyclerView section(
      LinearLayout parent,
      String title,
      boolean landscape,
      boolean progress,
      int columns,
      Runnable moreAction) {
    LinearLayout titleRow = ui.row();
    TextView label = ui.text(title, ui.tv ? 15 : 17, true);
    titleRow.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
    TextView all = ui.textLink(module.equals("首页") ? "更多 ›" : "全部 ›", ui.tv ? 11 : 12, moreAction);
    all.setTag("more:" + title);
    titleRow.addView(all);
    ui.gap(parent, ui.tv ? 14 : 8);
    parent.addView(titleRow, new LinearLayout.LayoutParams(-1, ui.dp(ui.tv ? 32 : 30)));
    RecyclerView recycler = new RecyclerView(requireContext());
    recycler.setNestedScrollingEnabled(false);
    recycler.setLayoutManager(
        new LinearLayoutManager(requireContext(), RecyclerView.HORIZONTAL, false));
    String sectionKey =
        "section:"
            + module
            + ":"
            + title
            + (module.equals("查找") ? ":" + model.searchType + ":" + model.search : "");
    sectionStates.put(recycler, sectionKey);
    int width =
        ui.tv
            ? (windowUnits() - 64) / columns - 8
            : (windowUnits() - 32 - (columns - 1) * 10) / columns;
    ContentAdapter a =
        new ContentAdapter(
            this,
            ui,
            ui.dp(width),
            landscape,
            progress,
            new ContentAdapter.Selection() {
              public void click(Content c) {
                model.focus.put(sectionKey, c.key.stable());
                if (progress) host.resume(c);
                else host.showDetail(c);
              }

              public void focus(Content c) {
                model.focus.put(sectionKey, c.key.stable());
              }
            });
    if (!ui.tv && module.equals("首页"))
      a.phoneStyle = progress ? ContentAdapter.PhoneStyle.CONTINUE : ContentAdapter.PhoneStyle.HOME;
    if (!ui.tv && module.equals("我的"))
      a.phoneStyle =
          progress ? ContentAdapter.PhoneStyle.MY_CONTINUE : ContentAdapter.PhoneStyle.HOME;
    if (!ui.tv && module.equals("查找")) a.phoneStyle = ContentAdapter.PhoneStyle.SEARCH;
    recycler.setAdapter(a);
    recycler.setItemAnimator(null);
    a.registerAdapterDataObserver(
        new RecyclerView.AdapterDataObserver() {
          boolean restored;

          void restore() {
            if (restored || a.getItemCount() == 0) return;
            restored = true;
            Parcelable saved = model.scroll.get(sectionKey);
            if (saved != null) recycler.getLayoutManager().onRestoreInstanceState(saved);
            String selected = model.focus.get(sectionKey);
            if (selected != null)
              recycler.post(
                  () -> {
                    View card = recycler.findViewWithTag(selected);
                    if (card != null && host.restoreContentFocus) card.requestFocus();
                  });
          }

          public void onChanged() {
            restore();
          }

          public void onItemRangeInserted(int start, int count) {
            restore();
          }
        });
    recycler.addOnLayoutChangeListener(
        (v, l, t, r, b, ol, ot, or, ob) -> {
          int actual =
              ui.tv
                  ? (r - l) / columns - ui.dp(8)
                  : ((r - l) - ui.dp(10) * (columns - 1)) / columns;
          if (actual > 0 && a.width != actual) {
            a.width = actual;
            recycler.post(a::notifyDataSetChanged);
          }
        });
    parent.addView(recycler, new LinearLayout.LayoutParams(-1, -2));
    return recycler;
  }

  void observeSection(
      LinearLayout body, Kind kind, String title, int count, String target, String query) {
    RecyclerView recycler =
        section(
            body,
            title,
            ui.tv,
            false,
            count,
            () -> {
              if (query.isEmpty()) host.open(target);
              else {
                model.searchType = target;
                if (module.equals("查找")) rebuild();
                else host.open("查找");
              }
            });
    TextView status = ui.text("正在加载…", 12, false);
    status.setTextColor(ui.MUTED);
    body.addView(status);
    TheatreModel.Listing list = model.listing(new CatalogModels.Filter(kind, "", "", "", query));
    observed.add(list);
    list.state.observe(
        getViewLifecycleOwner(),
        l -> {
          List<Content> visible = new ArrayList<>();
          for (Content c : l.items)
            if (host.acceptOrientation(c, "全部方向") && visible.size() < count) visible.add(c);
          ((ContentAdapter) recycler.getAdapter()).submitList(visible);
          String direction = host.orientationState(l.items, "全部方向");
          status.setText(stateText(l) + (direction.isEmpty() ? "" : " · " + direction));
          status.setVisibility(
              l.loading
                      || l.items.isEmpty()
                      || !l.errors.isEmpty()
                      || l.offline
                      || !direction.isEmpty()
                  ? View.VISIBLE
                  : View.GONE);
        });
  }

  String stateText(TheatreModel.Listing l) {
    if (l.loading) return "加载中…";
    if (l.offline) return "网络暂不可用，显示本机已有内容";
    List<String> reasons = new ArrayList<>();
    for (Map.Entry<String, String> entry : l.errors.entrySet())
      reasons.add(entry.getKey() + "：" + entry.getValue());
    if (!reasons.isEmpty())
      return (l.items.isEmpty() ? "暂时无法读取内容" : "部分来源暂不可用") + " · " + String.join("；", reasons);
    if (l.items.isEmpty()) return l.more ? "暂未找到匹配内容" : "暂无匹配内容";
    return "";
  }

  void browse() {
    if (!ui.tv) heading(module);
    Kind kind = module.equals("短剧") ? Kind.SHORT : module.equals("电影") ? Kind.MOVIE : Kind.SERIES;
    filters =
        model.filters.computeIfAbsent(module, k -> new String[] {"全部", "全部", "全部", "全部", "全部方向"});
    LinearLayout filterRows = ui.column();
    filterRows.setPadding(ui.dp(ui.tv ? 28 : 16), 0, ui.dp(12), ui.dp(8));
    root.addView(filterRows);
    filterRows.setTag("catalogue-filters");
    String[] genres =
        kind == Kind.SHORT
            ? new String[] {"全部", "都市", "甜宠", "爱情", "悬疑", "家庭", "古装"}
            : kind == Kind.MOVIE
                ? new String[] {
                  "全部", "动作", "喜剧", "爱情", "科幻", "悬疑", "惊悚", "犯罪", "剧情", "纪录", "动画", "恐怖", "战争"
                }
                : new String[] {"全部", "古装", "爱情", "悬疑", "动作", "惊悚", "犯罪", "都市", "家庭", "历史"};
    LinearLayout line = ui.row();
    line.setTag("catalogue-filter-row");
    filterRows.setPadding(ui.dp(ui.tv ? 28 : 12), ui.dp(2), ui.dp(ui.tv ? 28 : 12), ui.dp(8));
    filterRows.addView(line, new LinearLayout.LayoutParams(-1, -2));
    if (ui.tv && kind == Kind.SHORT) {
      dropdown(line, "来源", new String[] {"全部", "拾光", "星河"}, 3);
      dropdown(line, "题材", genres, 0);
      dropdown(line, "方向", new String[] {"全部方向", "竖屏", "横屏"}, 4);
    } else if (kind == Kind.SHORT) {
      dropdown(line, "来源", new String[] {"全部", "拾光", "星河"}, 3);
      dropdown(line, "题材", genres, 0);
      dropdown(line, "方向", new String[] {"全部方向", "竖屏", "横屏"}, 4);
    } else {
      dropdown(line, "类型", genres, 0);
      dropdown(
          line,
          "地区",
          new String[] {
            "全部", "中国大陆", "中国香港", "中国台湾", "美国", "英国", "法国", "德国", "日本", "韩国", "泰国", "印度", "其他地区"
          },
          1);
      dropdown(line, "年份", new String[] {"全部", "2026", "2025", "更早"}, 2);
    }
    if (ui.tv) {
      TextView refresh = ui.textLink("刷新", 11, this::refreshCurrent);
      refresh.setTag("catalogue-refresh");
      line.addView(refresh, new LinearLayout.LayoutParams(ui.dp(40), ui.dp(38)));
    }
    LinearLayout content = ui.row();
    content.setGravity(Gravity.TOP);
    content.setPadding(ui.dp(ui.tv ? 24 : 8), 0, ui.dp(ui.tv ? 24 : 8), 0);
    root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout list = ui.column();
    content.addView(list, new LinearLayout.LayoutParams(0, -1, 1));
    boolean side =
        sidePreview(
            ui.tv,
            kind,
            windowUnits(),
            getResources().getConfiguration().smallestScreenWidthDp);
    int cols =
        ui.tv ? (kind == Kind.SERIES ? 5 : 6) : phoneColumns(windowUnits() - 16 - (side ? 290 : 0));
    int sideWidth = ui.tv ? (kind == Kind.MOVIE ? 264 : 316) : 280;
    int width = (windowUnits() - (ui.tv ? 48 : 16) - (side ? sideWidth + 10 : 0)) / cols - 8;
    viewStateKey = module + ":" + Arrays.toString(filters);
    grid = new RecyclerView(requireContext());
    grid.setLayoutManager(new GridLayoutManager(requireContext(), cols));
    grid.setItemAnimator(null);
    adapter =
        new ContentAdapter(
            this,
            ui,
            ui.dp(Math.max(76, width)),
            false,
            false,
            new ContentAdapter.Selection() {
              public void click(Content c) {
                model.focus.put(viewStateKey, c.key.stable());
                host.showDetail(c);
              }

              public void focus(Content c) {
                model.focus.put(viewStateKey, c.key.stable());
                if (side) preview(c);
              }
            });
    grid.setTag("catalogue-grid");
    grid.setAdapter(adapter);
    RecyclerView catalogueGrid = grid;
    ContentAdapter catalogueAdapter = adapter;
    if (!ui.tv)
      catalogueGrid.addOnLayoutChangeListener(
          (v, l, t, r, b, ol, ot, or, ob) -> {
            int available =
                Math.round(
                    (r - l) / (ui.context.getResources().getDisplayMetrics().density * ui.scale));
            int count = phoneColumns(available);
            GridLayoutManager layout = (GridLayoutManager) catalogueGrid.getLayoutManager();
            if (layout.getSpanCount() != count) layout.setSpanCount(count);
            int cardWidth = (r - l) / count - ui.dp(8);
            if (cardWidth > 0 && catalogueAdapter.width != cardWidth) {
              catalogueAdapter.width = cardWidth;
              catalogueGrid.post(catalogueAdapter::notifyDataSetChanged);
            }
          });
    list.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
    feedback = ui.text("", ui.tv ? 11 : 12, false);
    feedback.setTextColor(ui.MUTED);
    feedback.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
    list.addView(feedback);
    TextView clearFilters =
        ui.button(
            "清除筛选",
            () -> {
              Arrays.fill(filters, "全部");
              filters[4] = "全部方向";
              rebuild();
            });
    clearFilters.setTag("catalogue-clear-filters");
    clearFilters.setVisibility(View.GONE);
    list.addView(clearFilters);
    more =
        ui.button(
            "重试",
            () -> {
              if (currentListing != null) model.load(currentListing, !currentListing.more);
            });
    more.setTag("catalogue-retry");
    more.setVisibility(View.GONE);
    list.addView(more);
    if (side) {
      preview = ui.column();
      preview.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
      preview.setBackground(ui.background(ui.PANEL, 9, ui.BORDER));
      ScrollView detailScroll = ui.scroll(preview);
      content.addView(detailScroll, new LinearLayout.LayoutParams(ui.dp(sideWidth), -1));
    }
    currentListing =
        model.listing(new CatalogModels.Filter(kind, filters[0], filters[1], filters[2], ""));
    observed.add(currentListing);
    ScrollPagination automatic = new ScrollPagination(grid, model, currentListing);
    pagination.add(automatic);
    currentListing.state.observe(
        getViewLifecycleOwner(),
        l -> {
          List<Content> shown = new ArrayList<>(), eligible = new ArrayList<>();
          for (Content c : l.items) {
            if (filters[3].equals("拾光") && !c.key.source.equals("hongguo")
                || filters[3].equals("星河") && !c.key.source.equals("hema")) continue;
            eligible.add(c);
            if (!host.acceptOrientation(c, filters[4])) continue;
            shown.add(c);
          }
          adapter.submitList(
              shown,
              () -> {
                restoreGrid();
                automatic.schedule();
              });
          boolean filtered = false;
          for (String selected : filters) if (!selected.startsWith("全部")) filtered = true;
          clearFilters.setVisibility(
              !l.loading && shown.isEmpty() && filtered ? View.VISIBLE : View.GONE);
          String direction = host.orientationState(eligible, filters[4]);
          String status = stateText(l);
          if (!direction.isEmpty())
            status = status.isEmpty() ? direction : status + " · " + direction;
          feedback.setText(status);
          feedback.setVisibility(status.isEmpty() ? View.GONE : View.VISIBLE);
          more.setVisibility(!l.loading && !l.errors.isEmpty() ? View.VISIBLE : View.GONE);
          automatic.schedule();
          if (side && !shown.isEmpty() && previewId.isEmpty()) preview(shown.get(0));
        });
  }

  void restoreGrid() {
    if (grid == null) return;
    Parcelable state = model.scroll.remove(viewStateKey);
    if (state != null) grid.getLayoutManager().onRestoreInstanceState(state);
    String key = model.focus.get(viewStateKey);
    if (key != null)
      grid.post(
          () -> {
            View v = grid.findViewWithTag(key);
            if (v != null && !grid.hasFocus() && host.restoreContentFocus) v.requestFocus();
          });
  }

  void preview(Content card) {
    if (preview == null || previewId.equals(card.key.stable())) return;
    previewId = card.key.stable();
    if (detailRequest != null) detailRequest.cancel();
    showPreview(card, false);
    handler.removeCallbacksAndMessages(null);
    handler.postDelayed(
        () ->
            detailRequest =
                model.repo.detail(
                    card,
                    new CatalogRepository.Callback<>() {
                      public void result(Content c) {
                        if (isAdded() && previewId.equals(c.key.stable())) showPreview(c, true);
                      }

                      public void error(String m) {
                        if (isAdded()) host.toast(m);
                      }
                    }),
        400);
  }

  void showPreview(Content c, boolean loaded) {
    ui.clearImages(preview);
    preview.removeAllViews();
    int imageHeight = ui.tv ? 170 : 160;
    FrameLayout hero = new FrameLayout(requireContext());
    ImageView image = new ImageView(requireContext());
    image.setScaleType(ImageView.ScaleType.CENTER_CROP);
    hero.addView(image, new FrameLayout.LayoutParams(-1, -1));
    if (ui.tv) {
      View shade = new View(requireContext());
      shade.setBackground(
          new android.graphics.drawable.GradientDrawable(
              android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
              new int[] {0x00091424, 0xd9091424}));
      hero.addView(shade, new FrameLayout.LayoutParams(-1, -1));
      TextView overlay = ui.text(c.title, 18, true);
      overlay.setTextColor(0xffffffff);
      overlay.setMaxLines(2);
      overlay.setPadding(ui.dp(10), 0, ui.dp(10), ui.dp(8));
      hero.addView(overlay, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    }
    preview.addView(hero, new LinearLayout.LayoutParams(-1, ui.dp(imageHeight)));
    ui.image(this, image, c.backdrop, ui.dp(280), ui.dp(imageHeight));
    ui.gap(preview, ui.tv ? 8 : 10);
    if (!ui.tv) {
      TextView title = ui.text(c.title, 20, true);
      title.setSingleLine();
      title.setEllipsize(android.text.TextUtils.TruncateAt.END);
      preview.addView(title);
    }
    TextView meta =
        ui.text(
            String.join(" · ", c.genres) + " · " + c.year + " · " + c.area + "\n" + c.summary,
            12,
            false);
    meta.setTextColor(ui.MUTED);
    meta.setMaxLines(2);
    meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
    preview.addView(meta);
    ui.gap(preview, 8);
    TextView intro = ui.text(c.intro, 12, false);
    intro.setMaxLines(ui.tv ? 2 : 4);
    intro.setEllipsize(android.text.TextUtils.TruncateAt.END);
    preview.addView(intro);
    ui.gap(preview, 12);
    preview.addView(
        ui.primary(
            loaded
                ? (c.key.kind == Kind.NEWS
                    ? "播放本期节目"
                    : c.key.kind == Kind.MOVIE ? "播放正片" : "从第 1 集播放")
                : "查看详情",
            () -> {
              if (loaded && !c.episodes.isEmpty()) host.play(c, 0, 0);
              else host.showDetail(c);
            }));
    preview.getChildAt(preview.getChildCount() - 1).setTag("preview-primary-action");
    if (loaded) {
      ui.gap(preview, 8);
      TextView detailAction = ui.button("查看详情与选集", () -> host.showDetail(c));
      detailAction.setTag("preview-detail-action");
      preview.addView(detailAction);
    }
  }

  interface Choice {
    void choose(String value);
  }

  void dropdown(LinearLayout row, String label, String[] values, int index) {
    String value = filters[index];
    TextView control =
        ui.textLink(
            (value.startsWith("全部") ? label : value) + "  ▾",
            ui.tv ? 14 : 12,
            () -> {
              Kind kind =
                  module.equals("短剧") ? Kind.SHORT : module.equals("电影") ? Kind.MOVIE : Kind.SERIES;
              List<Content> known = new ArrayList<>();
              for (TheatreModel.Listing listing : model.listings.values())
                if (listing.filter.kind == kind) known.addAll(listing.items);
              String[] choices =
                  index == 0
                      ? CatalogFacets.genres(kind, known, filters[index])
                      : index == 1 && !module.equals("短剧")
                          ? CatalogFacets.areas(kind, known, filters[index])
                          : index == 2 ? CatalogFacets.years(kind, known, filters[index]) : values;
              host.select(
                  label,
                  choices,
                  Math.max(0, Arrays.asList(choices).indexOf(filters[index])),
                  selected -> {
                    if (filters[index].equals(choices[selected])) return;
                    View previous = root.findViewWithTag("filter:" + label + ":" + filters[index]);
                    filters[index] = choices[selected];
                    if (ui.tv && previous != null) {
                      previous.setTag("filter:" + label + ":" + filters[index]);
                      previous.requestFocus();
                    }
                    rebuild();
                  });
            });
    control.setTag("filter:" + label + ":" + value);
    control.setContentDescription(label + "筛选：" + value);
    control.setTextColor(ui.TEXT);
    control.setSingleLine();
    control.setEllipsize(android.text.TextUtils.TruncateAt.END);
    control.setMinHeight(ui.dp(ui.tv ? 38 : 44));
    control.setPadding(ui.dp(ui.tv ? 12 : 8), ui.dp(6), ui.dp(ui.tv ? 12 : 8), ui.dp(6));
    control.setBackground(ui.selectable(ui.PANEL, 9));
    LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, -2, 1);
    if (row.getChildCount() > 0) size.leftMargin = ui.dp(ui.tv ? 10 : 6);
    row.addView(control, size);
  }

  void chipRow(LinearLayout parent, String label, String[] values, String selected, Choice choice) {
    LinearLayout row = ui.row();
    chips(row, label, values, selected, choice);
    parent.addView(ui.horizontal(row));
  }

  void chips(LinearLayout row, String label, String[] values, String selected, Choice choice) {
    boolean movie = !ui.tv && module.equals("电影");
    if ((ui.tv || movie) && !label.isEmpty()) {
      TextView t = ui.text(label + "  ", ui.tv ? 11 : 14, false);
      t.setTextColor(ui.MUTED);
      row.addView(t);
    }
    for (String value : values) {
      TextView chip = ui.button(value, () -> choice.choose(value));
      chip.setTag("filter:" + label + ":" + value);
      chip.setTextSize(ui.sp(ui.tv ? 10 : 15));
      chip.setMinHeight(ui.dp(ui.tv ? 28 : 44));
      chip.setPadding(ui.dp(ui.tv ? 10 : 14), 0, ui.dp(ui.tv ? 10 : 14), 0);
      TheatreTypography.apply(chip, value.equals(selected));
      if (!ui.tv) chip.setBackground(ui.selectable(ui.PANEL, 17));
      chip.setSelected(value.equals(selected));
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, ui.dp(ui.tv ? 28 : 44));
      lp.setMargins(0, 0, ui.dp(ui.tv ? 4 : 8), ui.dp(ui.tv ? 0 : 9));
      if (movie) {
        chip.setTextSize(ui.sp(14));
        chip.setPadding(ui.dp(9), 0, ui.dp(9), 0);
        chip.setMinHeight(ui.dp(28));
        lp.height = ui.dp(28);
        lp.bottomMargin = ui.dp(6);
        lp.rightMargin = ui.dp(6);
      }
      if (!ui.tv && module.equals("查找"))
        lp.width = ui.dp(Math.max(60, (windowUnits() - 32 - 18) / 4));
      row.addView(chip, lp);
    }
  }

  void my() {
    heading("我的");
    LinearLayout columns = ui.row();
    columns.setGravity(Gravity.TOP);
    columns.setPadding(ui.dp(ui.tv ? 24 : 0), 0, ui.dp(ui.tv ? 24 : 0), 0);
    root.addView(columns, new LinearLayout.LayoutParams(-1, 0, 1));
    if (ui.tv) {
      LinearLayout side = ui.section("本机资料");
      side.addView(ui.button("继续观看", () -> host.open("历史")));
      side.addView(ui.button("我的收藏", () -> host.open("收藏")));
      side.addView(ui.button("观看记录", () -> host.open("历史")));
      side.addView(ui.button("缓存管理", host::clearCache));
      side.addView(ui.button("设置", () -> host.open("设置")));
      columns.addView(side, new LinearLayout.LayoutParams(ui.dp(140), -1));
    }
    LinearLayout body = ui.column();
    body.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(20));
    ScrollView scroll = ui.scroll(body);
    columns.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1));
    if (ui.tv) {
      LinearLayout profile = ui.section("我的观看空间");
      profile.addView(ui.text("无需登录 · 收藏与观看进度保存在本机", 13, false));
      body.addView(profile);
    } else {
      FrameLayout profile = new FrameLayout(requireContext());
      profile.setTag("my-profile");
      profile.setBackground(ui.background(ui.PANEL, 14, 0));
      TextView avatar = ui.text("随", 22, true);
      avatar.setGravity(Gravity.CENTER);
      avatar.setBackground(ui.background(ui.BLUE, 24, 0));
      place(profile, avatar, 12, 12, 44, 44);
      place(profile, ui.text("我的观看空间", 16, true), 68, 12, -1, 24);
      TextView local = ui.text("无需登录 · 资料保存在本机", 11, false);
      local.setTextColor(ui.MUTED);
      place(profile, local, 68, 38, -1, 20);
      body.addView(profile, new LinearLayout.LayoutParams(-1, ui.dp(72)));
    }
    ui.gap(body, 10);
    TextView error = ui.text("", 12, false);
    body.addView(error);
    model.libraryError.observe(getViewLifecycleOwner(), error::setText);
    RecyclerView continuing =
        section(body, "继续观看", !ui.tv, true, ui.tv ? 5 : 2, () -> host.open("历史"));
    TextView historyEmpty = ui.text("", 12, false);
    body.addView(historyEmpty);
    model.history.observe(
        getViewLifecycleOwner(),
        items -> {
          ((ContentAdapter) continuing.getAdapter())
              .submitList(new ArrayList<>(items.subList(0, Math.min(ui.tv ? 5 : 2, items.size()))));
          historyEmpty.setText(items.isEmpty() ? "还没有观看记录，从首页发现好故事" : "");
        });
    LinearLayout shortcuts = ui.row();
    ui.gap(body, 16);
    body.addView(shortcuts);
    TextView fav = ui.button("我的收藏", () -> host.open("收藏")),
        history = ui.button("观看记录", () -> host.open("历史"));
    for (TextView shortcut : new TextView[] {fav, history}) {
      shortcut.setGravity(Gravity.CENTER_VERTICAL);
      shortcut.setPadding(ui.dp(14), 0, ui.dp(14), 0);
      shortcut.setTextSize(ui.sp(16));
      shortcut.setBackground(ui.selectable(ui.PANEL, 10));
    }
    LinearLayout.LayoutParams firstShortcut = new LinearLayout.LayoutParams(0, ui.dp(67), 1);
    firstShortcut.rightMargin = ui.dp(10);
    shortcuts.addView(fav, firstShortcut);
    shortcuts.addView(history, new LinearLayout.LayoutParams(0, ui.dp(67), 1));
    model.favorites.observe(
        getViewLifecycleOwner(), v -> fav.setText("我的收藏\n" + v.size() + " 个内容"));
    model.history.observe(
        getViewLifecycleOwner(), v -> history.setText("观看记录\n" + v.size() + " 条记录"));
    if (!ui.tv) {
      LinearLayout actions = ui.row();
      ui.gap(body, 8);
      body.addView(actions);
      TextView cache = ui.button("缓存管理\n释放本机存储", host::clearCache),
          settings = ui.button("设置\n播放与画面", () -> host.open("设置"));
      for (TextView shortcut : new TextView[] {cache, settings}) {
        shortcut.setGravity(Gravity.CENTER_VERTICAL);
        shortcut.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        shortcut.setTextSize(ui.sp(16));
        shortcut.setBackground(ui.selectable(ui.PANEL, 10));
      }
      LinearLayout.LayoutParams cacheSize = new LinearLayout.LayoutParams(0, ui.dp(67), 1);
      cacheSize.rightMargin = ui.dp(10);
      actions.addView(cache, cacheSize);
      actions.addView(settings, new LinearLayout.LayoutParams(0, ui.dp(67), 1));
    }
    RecyclerView favorites =
        section(body, "最近收藏", ui.tv, false, ui.tv ? 3 : 3, () -> host.open("收藏"));
    TextView favoriteEmpty = ui.text("", 12, false);
    body.addView(favoriteEmpty);
    model.favorites.observe(
        getViewLifecycleOwner(),
        items -> {
          ((ContentAdapter) favorites.getAdapter())
              .submitList(new ArrayList<>(items.subList(0, Math.min(3, items.size()))));
          favoriteEmpty.setText(items.isEmpty() ? "在作品详情中收藏，即可在这里找到" : "");
        });
    if (ui.tv) {
      LinearLayout stats = ui.section("本机概览");
      TextView counts = ui.text("", 14, true);
      stats.addView(counts);
      Runnable update =
          () ->
              counts.setText(
                  "收藏  "
                      + model.favorites.getValue().size()
                      + "\n\n观看记录  "
                      + model.history.getValue().size());
      model.history.observe(getViewLifecycleOwner(), v -> update.run());
      model.favorites.observe(getViewLifecycleOwner(), v -> update.run());
      ui.gap(stats, 20);
      TextView bytes = ui.text("正在统计缓存…", 12, false);
      stats.addView(bytes);
      model.repo.submit(
          model.repo.storage,
          () -> model.playback.cache.bytes(),
          new CatalogRepository.Callback<>() {
            public void result(Long n) {
              if (isAdded())
                bytes.setText(String.format(Locale.CHINA, "视频缓存\n%.1f / 500 MiB", n / 1048576.0));
            }

            public void error(String m) {
              if (isAdded()) bytes.setText("缓存统计暂不可用");
            }
          });
      ui.gap(stats, 14);
      stats.addView(ui.button("管理缓存", host::clearCache));
      columns.addView(stats, new LinearLayout.LayoutParams(ui.dp(132), -1));
    }
    restoreScroll(scroll, module);
    model.refreshLibrary();
  }

  void library() {
    heading(module.equals("收藏") ? "我的收藏" : "观看记录");
    viewStateKey = module;
    grid = new RecyclerView(requireContext());
    int cols = ui.tv ? 6 : phoneColumns(windowUnits());
    grid.setLayoutManager(new GridLayoutManager(requireContext(), cols));
    adapter =
        new ContentAdapter(
            this,
            ui,
            ui.dp(windowUnits() / cols - 10),
            false,
            module.equals("历史"),
            new ContentAdapter.Selection() {
              public void click(Content c) {
                model.focus.put(viewStateKey, c.key.stable());
                if (module.equals("收藏")) host.showDetail(c);
                else host.resume(c);
              }

              public void focus(Content c) {
                model.focus.put(viewStateKey, c.key.stable());
              }

              public boolean removable() {
                return true;
              }

              public void remove(Content c) {
                host.removeLibrary(module.equals("收藏") ? "favorites" : "history", c);
              }
            });
    grid.setAdapter(adapter);
    root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
    TextView empty = ui.text("", 15, false);
    empty.setGravity(Gravity.CENTER);
    root.addView(empty);
    (module.equals("收藏") ? model.favorites : model.history)
        .observe(
            getViewLifecycleOwner(),
            items -> {
              adapter.submitList(new ArrayList<>(items), this::restoreGrid);
              empty.setText(items.isEmpty() ? "还没有记录，去首页发现好故事" : "共 " + items.size() + " 条");
            });
    root.addView(ui.button("返回首页", () -> host.open("首页")));
    root.addView(
        ui.button(
            "清除" + module, () -> host.clearLibrary(module.equals("收藏") ? "favorites" : "history")));
    model.refreshLibrary();
  }

  void search() {
    heading("查找");
    LinearLayout row = ui.row();
    row.setPadding(ui.dp(ui.tv ? 32 : 16), 0, ui.dp(16), ui.dp(8));
    root.addView(row);
    EditText input = new EditText(requireContext());
    TheatreTypography.apply(input, false);
    input.setSingleLine();
    input.setTextColor(ui.TEXT);
    input.setHintTextColor(ui.MUTED);
    input.setTextSize(ui.sp(15));
    input.setHint("搜索作品名称");
    input.setText(model.search);
    input.setBackground(ui.background(ui.PANEL, 22, ui.BORDER));
    input.setPadding(ui.dp(15), ui.dp(8), ui.dp(15), ui.dp(8));
    input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
    row.addView(input, new LinearLayout.LayoutParams(0, ui.dp(44), 1));
    if (ui.tv) row.addView(ui.primary("遥控器语音", () -> host.voice(input)));
    else {
      LinearLayout voice = ui.row();
      voice.setGravity(Gravity.CENTER);
      voice.setBackground(ui.selectable(ui.BLUE, 23));
      voice.setFocusable(true);
      voice.setClickable(true);
      voice.setContentDescription("点击开始语音");
      voice.setOnClickListener(v -> host.voice(input));
      ImageView microphone = ui.icon("f85ad.svg", 20);
      microphone.setColorFilter(0xffffffff, android.graphics.PorterDuff.Mode.SRC_IN);
      voice.addView(microphone);
      TextView label = ui.text("语音", 12, true);
      label.setPadding(ui.dp(4), 0, 0, 0);
      voice.addView(label);
      LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(ui.dp(78), ui.dp(44));
      size.leftMargin = ui.dp(6);
      row.addView(voice, size);
    }
    // Search every type and show category headings only when that category has results.
    model.searchType = "全部";
    LinearLayout results = ui.column();
    root.addView(results, new LinearLayout.LayoutParams(-1, 0, 1));
    Runnable query =
        () -> {
          String q = input.getText().toString().trim();
          if (q.length() > 100) {
            host.toast("作品名称最多 100 字");
            return;
          }
          if (searchResults != null) {
            searchResults.close();
            searchResults = null;
          }
          model.search = q;
          for (TheatreModel.Listing listing : new ArrayList<>(observed))
            model.release(listing, getViewLifecycleOwner());
          observed.clear();
          ui.clearImages(results);
          results.removeAllViews();
          if (q.isEmpty()) {
            TextView empty = ui.text("输入片名，查找喜欢的故事", 15, false);
            empty.setGravity(Gravity.CENTER);
            results.addView(empty, new LinearLayout.LayoutParams(-1, ui.dp(80)));
            return;
          }
          searchResults = new PagedSearchResults(this, q, "全部");
          results.addView(searchResults.container, new LinearLayout.LayoutParams(-1, -1));
        };
    input.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {
            handler.removeCallbacks(query);
            handler.postDelayed(query, 500);
          }

          public void afterTextChanged(Editable e) {}
        });
    input.setOnEditorActionListener(
        (v, action, event) -> {
          handler.removeCallbacks(query);
          query.run();
          ((android.view.inputmethod.InputMethodManager)
                  requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE))
              .hideSoftInputFromWindow(input.getWindowToken(), 0);
          return true;
        });
    query.run();
  }

  void news() {
    heading("新闻播报");
    filters = model.filters.computeIfAbsent(module, k -> new String[] {"全部", ""});
    if (filters.length < 2) {
      filters = new String[] {filters[0], ""};
      model.filters.put(module, filters);
    }
    ImageView newsHero = new ImageView(requireContext());
    newsHero.setScaleType(ImageView.ScaleType.CENTER_CROP);
    TextView newsHeadline = ui.text("正在读取新闻节目", 17, true);
    FrameLayout newsBanner = new FrameLayout(requireContext());
    newsBanner.setTag("news-banner");
    newsBanner.setBackground(ui.background(ui.PANEL, 8, 0));
    newsBanner.setClipToOutline(true);
    if (!ui.tv) {
      newsBanner.addView(newsHero, new FrameLayout.LayoutParams(-1, -1));
      newsHeadline.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
      newsHeadline.setMaxLines(2);
      newsHeadline.setBackgroundColor(0xb0152237);
      newsBanner.addView(newsHeadline, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
      LinearLayout.LayoutParams bannerSize = new LinearLayout.LayoutParams(-1, ui.dp(156));
      bannerSize.setMargins(ui.dp(9), ui.dp(8), ui.dp(9), ui.dp(7));
      root.addView(newsBanner, bannerSize);
    }
    String[] names = {"全部", "今日要闻", "国内", "国际", "财经", "社会", "深度报道"};
    LinearLayout tools = ui.row();
    tools.setPadding(ui.dp(ui.tv ? 24 : 12), 0, ui.dp(12), ui.dp(8));
    TextView date =
        ui.button(
            filters[1].isEmpty() ? "近七天公开节目" : filters[1],
            () -> {
              String[] dates = new String[8];
              dates[0] = "近七天";
              Calendar day = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
              java.text.SimpleDateFormat format =
                  new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
              format.setTimeZone(day.getTimeZone());
              for (int i = 1; i < 8; i++) {
                dates[i] = format.format(day.getTime());
                day.add(Calendar.DATE, -1);
              }
              host.select(
                  "选择节目日期",
                  dates,
                  filters[1].isEmpty() ? 0 : Arrays.asList(dates).indexOf(filters[1]),
                  index -> {
                    filters[1] = index == 0 ? "" : dates[index];
                    rebuild();
                  });
            });
    date.setTag("filter:新闻日期");
    tools.addView(date, new LinearLayout.LayoutParams(0, -2, 1));
    tools.addView(ui.primary("新闻频道直播 ›", host::openNewsLive));
    root.addView(tools);
    if (!ui.tv) {
      LinearLayout categories = ui.row();
      chips(
          categories,
          "",
          names,
          filters[0],
          v -> {
            filters[0] = v;
            rebuild();
          });
      root.addView(ui.horizontal(categories));
    }
    LinearLayout panels = ui.row();
    panels.setGravity(Gravity.TOP);
    panels.setPadding(ui.dp(ui.tv ? 24 : 8), 0, ui.dp(ui.tv ? 24 : 8), 0);
    root.addView(panels, new LinearLayout.LayoutParams(-1, 0, 1));
    if (ui.tv) {
      LinearLayout categories = ui.section("新闻栏目");
      for (String name : names) {
        TextView option =
            ui.button(
                name,
                () -> {
                  filters[0] = name;
                  rebuild();
                });
        option.setTag("filter:新闻栏目:" + name);
        option.setSelected(filters[0].equals(name));
        categories.addView(option);
        ui.gap(categories, 5);
      }
      panels.addView(ui.scroll(categories), new LinearLayout.LayoutParams(ui.dp(121), -1));
    }
    LinearLayout list = ui.column();
    list.setPadding(ui.dp(ui.tv ? 12 : 0), 0, ui.dp(ui.tv ? 12 : 0), 0);
    panels.addView(list, new LinearLayout.LayoutParams(0, -1, 1));
    if (ui.tv) {
      preview = ui.column();
      preview.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));
      preview.setBackground(ui.background(ui.PANEL, 10, ui.BORDER));
      panels.addView(ui.scroll(preview), new LinearLayout.LayoutParams(ui.dp(291), -1));
    }
    viewStateKey = module + ":" + Arrays.toString(filters);
    feedback = ui.text("", 12, false);
    feedback.setTextColor(ui.MUTED);
    list.addView(feedback);
    grid = new RecyclerView(requireContext());
    grid.setLayoutManager(new LinearLayoutManager(requireContext()));
    grid.setItemAnimator(null);
    grid.setTag("news-grid");
    NewsAdapter newsAdapter = new NewsAdapter();
    grid.setAdapter(newsAdapter);
    list.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
    more = ui.button("重试", () -> model.load(currentListing, !currentListing.more));
    more.setTag("news-retry");
    more.setVisibility(View.GONE);
    list.addView(more);
    if (!ui.tv) {
      // Keep the virtualized list usable when the actual content window is short (rotation,
      // split-screen or large system insets). Only the optional lead artwork is collapsed.
      LinearLayout newsRoot = root;
      TextView newsFeedback = feedback;
      TextView newsMore = more;
      Runnable fitNewsWindow =
          () -> {
            int height = newsRoot.getHeight();
            if (height <= 0) return;
            int fixed = 0;
            for (int i = 0; i < newsRoot.getChildCount(); i++) {
              View child = newsRoot.getChildAt(i);
              if (child == newsBanner || child == panels || child.getVisibility() == View.GONE)
                continue;
              fixed += child.getMeasuredHeight();
              ViewGroup.LayoutParams childSize = child.getLayoutParams();
              if (childSize instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) childSize;
                fixed += margins.topMargin + margins.bottomMargin;
              }
            }
            // Reserve two 59dp programme rows, the real pagination action and up to three status
            // lines.
            int required =
                fixed
                    + ui.dp(171 + 118)
                    + newsMore.getMeasuredHeight()
                    + Math.max(newsFeedback.getLineHeight() * 3, ui.dp(36));
            boolean compact = height < required;
            int visibility = compact ? View.GONE : View.VISIBLE;
            if (newsBanner.getVisibility() != visibility) newsBanner.setVisibility(visibility);
            newsFeedback.setMaxLines(compact ? 1 : 3);
            newsFeedback.setEllipsize(android.text.TextUtils.TruncateAt.END);
          };
      newsFeedback.setOnClickListener(
          v -> host.dialog("新闻目录状态", ui.text(newsFeedback.getText().toString(), 14, false)));
      newsRoot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> fitNewsWindow.run());
      newsRoot.post(fitNewsWindow);
    }
    currentListing =
        model.listing(new CatalogModels.Filter(Kind.NEWS, filters[0], "", "", "", filters[1]));
    observed.add(currentListing);
    ScrollPagination automatic = new ScrollPagination(grid, model, currentListing);
    pagination.add(automatic);
    currentListing.state.observe(
        getViewLifecycleOwner(),
        l -> {
          String status = stateText(l);
          feedback.setText(status);
          feedback.setVisibility(status.isEmpty() ? View.GONE : View.VISIBLE);
          newsAdapter.submitList(
              new ArrayList<>(l.items),
              () -> {
                restoreGrid();
                automatic.schedule();
              });
          if (!ui.tv && !l.items.isEmpty()) {
            Content lead = l.items.get(0);
            newsHeadline.setText(lead.title);
            ui.image(this, newsHero, lead.cover, ui.dp(windowUnits() - 18), ui.dp(156));
            newsBanner.setContentDescription("播放新闻：" + lead.title);
            newsBanner.setOnClickListener(v -> host.resume(lead));
          } else if (!ui.tv) {
            newsHeadline.setText(l.loading ? "正在读取新闻节目" : "新闻节目暂不可用，可重试");
            newsBanner.setOnClickListener(null);
          }
          more.setVisibility(!l.loading && !l.errors.isEmpty() ? View.VISIBLE : View.GONE);
          automatic.schedule();
          if (ui.tv && !l.items.isEmpty()) {
            String selected = model.focus.get(viewStateKey);
            Content item = l.items.get(0);
            for (Content candidate : l.items)
              if (candidate.key.stable().equals(selected)) {
                item = candidate;
                break;
              }
            showPreview(item, true);
          }
          if (ui.tv && l.items.isEmpty()) {
            ui.clearImages(preview);
            preview.removeAllViews();
            preview.addView(ui.text(l.loading ? "正在读取节目资料" : "选择其他栏目或日期查看节目", 16, false));
          }
        });
  }

  final class NewsAdapter extends androidx.recyclerview.widget.ListAdapter<Content, NewsHolder> {
    NewsAdapter() {
      super(ContentAdapter.DIFF);
    }

    @NonNull
    public NewsHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
      LinearLayout row = ui.row();
      row.setPadding(ui.dp(ui.tv ? 6 : 8), ui.dp(ui.tv ? 8 : 4), ui.dp(6), ui.dp(ui.tv ? 8 : 3));
      row.setBackground(ui.selectable(ui.PANEL));
      row.setFocusable(true);
      row.setClickable(true);
      RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(-1, -2);
      params.setMargins(0, 0, 0, ui.dp(5));
      row.setLayoutParams(params);
      ImageView cover = new ImageView(requireContext());
      cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
      row.addView(
          cover, new LinearLayout.LayoutParams(ui.dp(ui.tv ? 110 : 98), ui.dp(ui.tv ? 62 : 49)));
      LinearLayout copy = ui.column();
      copy.setPadding(ui.dp(10), 0, ui.dp(5), 0);
      TextView title = ui.text("", 13, true);
      title.setMaxLines(ui.tv ? 2 : 1);
      title.setEllipsize(android.text.TextUtils.TruncateAt.END);
      copy.addView(title);
      TextView sub = ui.text("", 11, false);
      sub.setTextColor(ui.MUTED);
      sub.setMaxLines(2);
      copy.addView(sub);
      row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
      return new NewsHolder(row, cover, title, sub);
    }

    public void onBindViewHolder(@NonNull NewsHolder holder, int position) {
      Content c = getItem(position);
      holder.itemView.setTag(c.key.stable());
      holder.itemView.setContentDescription(c.title);
      holder.title.setText(c.title);
      holder.sub.setText(c.date + " · " + c.summary);
      ui.image(
          HubFragment.this, holder.cover, c.cover, ui.dp(ui.tv ? 110 : 98), ui.dp(ui.tv ? 62 : 49));
      holder.itemView.setOnClickListener(
          v -> {
            model.focus.put(viewStateKey, c.key.stable());
            host.resume(c);
          });
      holder.itemView.setOnFocusChangeListener(
          (v, focus) -> {
            if (focus) {
              model.focus.put(viewStateKey, c.key.stable());
              if (ui.tv) showPreview(c, true);
            }
          });
    }

    @Override
    public void onViewRecycled(@NonNull NewsHolder holder) {
      ui.clearImages(holder.cover);
      holder.itemView.setOnFocusChangeListener(null);
      super.onViewRecycled(holder);
    }
  }

  static final class NewsHolder extends RecyclerView.ViewHolder {
    final ImageView cover;
    final TextView title, sub;

    NewsHolder(View row, ImageView cover, TextView title, TextView sub) {
      super(row);
      this.cover = cover;
      this.title = title;
      this.sub = sub;
    }
  }

  void restoreScroll(ScrollView scroll, String key) {
    String pos = model.focus.get("scroll:" + key);
    if (pos != null) scroll.post(() -> scroll.scrollTo(0, Integer.parseInt(pos)));
    scroll.setOnScrollChangeListener(
        (v, x, y, oldX, oldY) -> model.focus.put("scroll:" + key, Integer.toString(y)));
  }

  void rebuild() {
    if (root == null || !isAdded()) return;
    LinearLayout page = root;
    View focused = root.findFocus();
    String controlFocus =
        focused != null && focused.getTag() instanceof String ? (String) focused.getTag() : null;
    saveView();
    closePagination();
    sectionStates.clear();
    handler.removeCallbacksAndMessages(null);
    if (detailRequest != null) {
      detailRequest.cancel();
      detailRequest = null;
    }
    for (TheatreModel.Listing l : observed) {
      l.state.removeObservers(getViewLifecycleOwner());
      model.release(l, getViewLifecycleOwner());
    }
    observed.clear();
    if (ui.tv) {
      // Keep focus inside this page while its focused filter is being replaced.
      page.setFocusableInTouchMode(true);
      page.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
      page.requestFocus();
    }
    ui.clearImages(root);
    root.removeAllViews();
    grid = null;
    adapter = null;
    preview = null;
    previewId = "";
    currentListing = null;
    if (root != page || !isAdded()) return;
    page.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
    onViewCreated(page, null);
    if (ui.tv && controlFocus != null && controlFocus.startsWith("filter:")) {
      View recreated = root;
      recreated.post(
          () -> {
            if (root == recreated) {
              View target = root.findViewWithTag(controlFocus);
              if (target != null) {
                target.requestFocus();
                target.requestRectangleOnScreen(
                    new android.graphics.Rect(0, 0, target.getWidth(), target.getHeight()), false);
              }
            }
          });
    }
  }

  void saveView() {
    if (grid != null && grid.getLayoutManager() != null)
      model.scroll.put(viewStateKey, grid.getLayoutManager().onSaveInstanceState());
    for (Map.Entry<RecyclerView, String> entry : sectionStates.entrySet())
      if (entry.getKey().getLayoutManager() != null)
        model.scroll.put(entry.getValue(), entry.getKey().getLayoutManager().onSaveInstanceState());
  }

  @Override
  public void onDestroyView() {
    saveView();
    closePagination();
    sectionStates.clear();
    handler.removeCallbacksAndMessages(null);
    if (detailRequest != null) detailRequest.cancel();
    for (TheatreModel.Listing l : observed) model.release(l, getViewLifecycleOwner());
    observed.clear();
    ui.clearImages(root);
    root = null;
    grid = null;
    preview = null;
    super.onDestroyView();
  }
}
