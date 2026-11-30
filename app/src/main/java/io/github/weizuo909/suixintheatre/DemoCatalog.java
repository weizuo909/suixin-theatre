package io.github.weizuo909.suixintheatre;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Reads the small, original catalogue supplied with the open-source edition. */
final class DemoCatalog implements SourceCatalog.Source {
  private static final int PAGE_SIZE = 6;
  private final Context context;

  DemoCatalog(Context context) {
    this.context = context.getApplicationContext();
  }

  @Override public String id() { return "demo"; }
  @Override public String name() { return "随心原创演示"; }
  @Override public boolean supports(CatalogModels.Kind kind) { return true; }

  @Override
  public SourceCatalog.Page fetch(CatalogModels.Filter filter, int page) throws Exception {
    if (page < 1) throw new IllegalArgumentException("页码从 1 开始");
    List<JSONObject> matched = new ArrayList<>();
    for (JSONObject item : items()) {
      if (filter.accepts(new CatalogModels.Content(item))) matched.add(item);
    }
    int from = (int) Math.min(matched.size(), (page - 1L) * PAGE_SIZE);
    int to = Math.min(matched.size(), from + PAGE_SIZE);
    return new SourceCatalog.Page(new ArrayList<>(matched.subList(from, to)), to < matched.size());
  }

  @Override
  public JSONObject detail(CatalogModels.ContentKey key) throws Exception {
    for (JSONObject item : items())
      if (key.equals(new CatalogModels.Content(item).key)) return item;
    throw new IOException("找不到这部演示作品");
  }

  private List<JSONObject> items() throws Exception {
    try (InputStream input = context.getAssets().open("demo/catalog.json");
        ByteArrayOutputStream output = new ByteArrayOutputStream()) {
      byte[] buffer = new byte[4096];
      for (int read; (read = input.read(buffer)) != -1; ) output.write(buffer, 0, read);
      List<JSONObject> items =
          SourceCatalog.objects(new JSONArray(output.toString(StandardCharsets.UTF_8.name())));
      for (JSONObject item : items) {
        item.put("source_id", id()).put("source_name", name());
        item.put("series_id", id() + ":" + item.getString("source_item_id"));
        if (item.getString("content_kind").equals("NEWS")) {
          long now = System.currentTimeMillis();
          item.put("updated_at", now).put("program_date", ProgramDates.date(now));
        }
      }
      return items;
    }
  }
}
