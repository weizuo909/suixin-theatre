package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;

import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.annotation.*;
import androidx.fragment.app.Fragment;
import java.util.List;
import org.json.JSONObject;

public final class DetailFragment extends Fragment {
  TheatreActivity host;
  TheatreUi ui;
  LinearLayout root;
  Content content;
  RequestScope task, favoriteTask, resumeTask;
  AppDatabase.Record resume;
  boolean favorite;
  int group;
  ScrollView scroll;
  TextView favoriteButton;
  int scrollY;
  String focusedTag;

  static boolean landscapePhone(boolean tv, int widthPixels, int heightPixels) {
    return !tv && widthPixels > heightPixels;
  }

  public static DetailFragment create(Content c) {
    DetailFragment f = new DetailFragment();
    Bundle b = new Bundle();
    JSONObject card = new JSONObject();
    String[] fields = {
      "content_kind",
      "orientation",
      "source_name",
      "series_id",
      "source_id",
      "source_item_id",
      "series_name",
      "series_cover",
      "series_backdrop",
      "series_intro",
      "series_year",
      "series_area",
      "series_genres",
      "tags",
      "episode_summary",
      "is_movie",
      "movie_options",
      "series_options",
      "updated_at",
      "program_date"
    };
    try {
      for (String key : fields) if (c.raw.has(key)) card.put(key, c.raw.get(key));
      if (c.key.kind == Kind.NEWS) {
        card.put("vid_list", c.raw.optJSONArray("vid_list"));
        card.put("episode_names", c.raw.optJSONArray("episode_names"));
      }
    } catch (Exception ignored) {
    }
    b.putString("content", card.toString());
    f.setArguments(b);
    return f;
  }

  @Nullable
  public View onCreateView(
      @NonNull LayoutInflater i, @Nullable ViewGroup p, @Nullable Bundle state) {
    host = (TheatreActivity) requireActivity();
    ui = host.ui;
    root = ui.column();
    return root;
  }

  @Override
  public void onViewCreated(@NonNull View view, @Nullable Bundle saved) {
    try {
      content = new Content(new JSONObject(requireArguments().getString("content")));
    } catch (Exception e) {
      host.toast("作品资料无法恢复");
      host.back();
      return;
    }
    if (saved != null) {
      group = saved.getInt("group");
      scrollY = saved.getInt("scrollY");
      focusedTag = saved.getString("focus");
      String selected = saved.getString("selectedVersion", saved.getString("movieVersion"));
      if (selected != null)
        for (Content version : ContentDeduplication.options(content))
          if (version.key.stable().equals(selected)) {
            content = ContentDeduplication.select(content, version);
            break;
          }
    }
    if (host.model.detail != null && host.model.detail.key.equals(content.key))
      content = content.key.kind == Kind.MOVIE || content.key.kind == Kind.SERIES
          ? ContentDeduplication.select(content, host.model.detail)
          : host.model.detail;
    render(!content.episodes.isEmpty());
    load();
  }

  void load() {
    if (task != null) task.cancel();
    task =
        host.model.repo.detail(
            content,
            new CatalogRepository.Callback<>() {
              public void result(Content c) {
                content = c;
                host.model.detail = c;
                render(true);
              }

              public void error(String m) {
                render(false);
                root.addView(ui.text(m, 14, false));
                root.addView(ui.button("重新加载", DetailFragment.this::load));
              }
            });
    favoriteTask =
        host.model.repo.favorite(
            content,
            new CatalogRepository.Callback<>() {
              public void result(Boolean f) {
                favorite = f;
                if (favoriteButton != null) favoriteButton.setText(favorite ? "已收藏" : "收藏");
              }

              public void error(String m) {
                host.toast(m);
              }
            });
    resumeTask =
        host.model.repo.resume(
            content,
            new CatalogRepository.Callback<>() {
              public void result(AppDatabase.Record r) {
                resume = r;
                render(!content.episodes.isEmpty());
              }

              public void error(String m) {
                host.toast(m);
              }
            });
  }

  void render(boolean ready) {
    if (root == null) return;
    boolean widePhone =
        landscapePhone(
            ui.tv,
            getResources().getDisplayMetrics().widthPixels,
            getResources().getDisplayMetrics().heightPixels);
    rememberView();
    ui.clearImages(root);
    root.removeAllViews();
    LinearLayout header = ui.row();
    header.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10));
    header.addView(ui.button("‹ 返回", host::back));
    TextView title = ui.text("作品详情", 20, true);
    header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
    root.addView(header);
    LinearLayout body = ui.column();
    body.setPadding(ui.dp(ui.tv ? 32 : 16), 0, ui.dp(ui.tv ? 32 : 16), ui.dp(20));
    scroll = ui.scroll(body);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout summary = ui.tv || widePhone ? ui.row() : ui.column();
    summary.setGravity(Gravity.TOP);
    ImageView cover = new ImageView(requireContext());
    cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
    int coverWidth = ui.tv ? 240 : widePhone ? 176 : 390;
    int coverHeight = ui.tv ? 290 : widePhone ? 220 : 230;
    summary.addView(
        cover,
        new LinearLayout.LayoutParams(ui.tv || widePhone ? ui.dp(coverWidth) : -1, ui.dp(coverHeight)));
    ui.image(
        this,
        cover,
        ui.tv || widePhone ? content.cover : content.backdrop,
        ui.dp(coverWidth),
        ui.dp(coverHeight));
    LinearLayout text = ui.column();
    text.setPadding(ui.dp(ui.tv ? 24 : widePhone ? 16 : 0), ui.dp(widePhone ? 0 : 12), 0, ui.dp(12));
    summary.addView(text, new LinearLayout.LayoutParams(ui.tv || widePhone ? 0 : -1, -2, ui.tv || widePhone ? 1 : 0));
    text.addView(ui.text(content.title, ui.tv ? 28 : 26, true));
    ui.gap(text, 8);
    TextView meta =
        ui.text(
            String.join(" · ", content.genres)
                + "\n"
                + content.year
                + " · "
                + content.area
                + "\n"
                + content.summary,
            14,
            false);
    meta.setTextColor(ui.MUTED);
    text.addView(meta);
    ui.gap(text, 12);
    TextView intro = ui.text(content.intro.isEmpty() ? "来源暂未提供简介" : content.intro, 14, false);
    if (!widePhone) {
      text.addView(intro);
      ui.gap(text, 14);
    }
    LinearLayout actions = ui.row();
    TextView start =
        ui.primary(
            ready ? "从头播放" : "正在加载…",
            () -> {
              if (!content.episodes.isEmpty()) host.play(content, 0, 0);
            });
    start.setEnabled(ready && !content.episodes.isEmpty());
    actions.addView(start);
    if (resume != null) {
      TextView keep =
          ui.button(
              "继续观看",
              () ->
                  host.play(
                      content,
                      content.episodeIndex(resume.episodeId, resume.episode),
                      resume.position));
      actions.addView(keep);
    }
    favoriteButton =
        ui.button(
            favorite ? "已收藏" : "收藏",
            () -> {
              favoriteButton.setEnabled(false);
              favoriteTask =
                  host.model.repo.toggle(
                      content,
                      new CatalogRepository.Callback<>() {
                        public void result(Boolean f) {
                          favorite = f;
                          host.model.refreshLibrary();
                          if (favoriteButton != null) {
                            favoriteButton.setText(favorite ? "已收藏" : "收藏");
                            favoriteButton.setEnabled(true);
                          }
                        }

                        public void error(String m) {
                          if (favoriteButton != null) favoriteButton.setEnabled(true);
                          host.toast(m);
                        }
                      });
            });
    favoriteButton.setTag("favorite");
    actions.addView(favoriteButton);
    text.addView(ui.horizontal(actions));
    ui.gap(text, 8);
    text.addView(
        ui.button(
            "查找其他来源版本",
            () -> {
              host.model.search = content.title;
              host.open("查找");
            }));
    if ("hongguo".equals(content.key.source) && content.key.id.matches("[0-9]{1,24}")) {
      text.addView(ui.text("拾光按官网提供的播放范围展示，部分剧集为试看。", 12, false));
      text.addView(ui.button("打开来源网页", () -> {
        android.net.Uri uri = android.net.Uri.parse(WebCatalog.ORIGIN + "/detail")
            .buildUpon().appendQueryParameter("series_id", content.key.id).build();
        try {
          startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, uri));
        } catch (android.content.ActivityNotFoundException unavailable) {
          host.toast("这台设备没有可打开网页的应用");
        }
      }));
    }
    if (widePhone) {
      ui.gap(text, 12);
      text.addView(intro);
    }
    body.addView(summary);
    ui.gap(body, 14);
    if (content.key.kind == Kind.MOVIE || content.key.kind == Kind.SERIES) {
      List<Content> versions = ContentDeduplication.options(content);
      if (versions.size() > 1) {
        body.addView(ui.text((content.key.kind == Kind.SERIES ? "语言 / 版本 · " : "版本 · ")
            + versions.size() + " 个来源记录", 20, true));
        ui.gap(body, 8);
        for (Content version : versions) {
          TextView option = ui.button(ContentDeduplication.label(version), () -> selectContentVersion(version));
          option.setTag("content-version:" + version.key.stable());
          option.setSelected(version.key.equals(content.key));
          body.addView(option);
          ui.gap(body, 6);
        }
        ui.gap(body, 8);
      }
    }
    body.addView(ui.text("选集 · 实际可播 " + content.episodes.size(), 20, true));
    ui.gap(body, 8);
    LinearLayout groups = ui.row();
    int total = content.episodes.size();
    for (int i = 0; i < total; i += 20) {
      int selected = i / 20;
      TextView b =
          ui.button(
              (i + 1) + "－" + Math.min(total, i + 20),
              () -> {
                group = selected;
                render(ready);
              });
      b.setTag("group:" + selected);
      b.setSelected(group == selected);
      groups.addView(b);
    }
    body.addView(ui.horizontal(groups));
    ui.gap(body, 8);
    GridLayout episodes = new GridLayout(requireContext());
    int columns = ui.tv ? 8 : 4;
    episodes.setColumnCount(columns);
    for (int i = group * 20; i < Math.min(total, group * 20 + 20); i++) {
      final int at = i;
      TextView b = ui.button(content.episodes.get(i).name, () -> host.play(content, at, 0));
      b.setTag(content.episodes.get(i).id);
      b.setSelected(resume != null && content.episodeIndex(resume.episodeId, resume.episode) == i);
      GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
      lp.width = 0;
      lp.height = ui.dp(ui.tv ? 42 : 48);
      lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
      lp.setMargins(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
      episodes.addView(b, lp);
    }
    body.addView(episodes);
    scroll.post(
        () -> {
          if (scroll != null) {
            scroll.scrollTo(0, scrollY);
            View focus = focusedTag == null ? null : root.findViewWithTag(focusedTag);
            if (focus != null) focus.requestFocus();
          }
        });
  }

  void selectContentVersion(Content version) {
    if (version.key.equals(content.key)) return;
    if (task != null) task.cancel();
    if (favoriteTask != null) favoriteTask.cancel();
    if (resumeTask != null) resumeTask.cancel();
    content = ContentDeduplication.select(content, version);
    host.model.detail = content;
    group = 0;
    favorite = false;
    resume = null;
    render(!content.episodes.isEmpty());
    load();
  }

  void rememberView() {
    if (scroll != null) scrollY = scroll.getScrollY();
    if (root != null) {
      View view = root.findFocus();
      if (view != null && view.getTag() instanceof String) focusedTag = (String) view.getTag();
    }
  }

  @Override
  public void onSaveInstanceState(@NonNull Bundle out) {
    rememberView();
    out.putInt("group", group);
    out.putInt("scrollY", scrollY);
    out.putString("focus", focusedTag);
    if (content != null && (content.key.kind == Kind.MOVIE || content.key.kind == Kind.SERIES))
      out.putString("selectedVersion", content.key.stable());
    super.onSaveInstanceState(out);
  }

  @Override
  public void onDestroyView() {
    rememberView();
    ui.clearImages(root);
    scroll = null;
    favoriteButton = null;
    if (task != null) task.cancel();
    if (favoriteTask != null) favoriteTask.cancel();
    if (resumeTask != null) resumeTask.cancel();
    root = null;
    super.onDestroyView();
  }
}
