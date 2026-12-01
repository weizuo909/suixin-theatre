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
final class DemoCatalog {
  private final Context context;

  DemoCatalog(Context context) {
    this.context = context.getApplicationContext();
  }

  static final String ID = "demo";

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
        item.put("source_id", ID).put("source_name", "随心原创演示");
        item.put("series_id", ID + ":" + item.getString("source_item_id"));
        if (item.getString("content_kind").equals("NEWS")) {
          long now = System.currentTimeMillis();
          item.put("updated_at", now).put("program_date", ProgramDates.date(now));
        }
      }
      return items;
    }
  }
}
