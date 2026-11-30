package io.github.weizuo909.suixintheatre;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Registers content providers behind the client-owned catalogue contract. */
final class SourceCatalog {
  interface Source {
    String id();
    String name();
    boolean supports(CatalogModels.Kind kind);
    Page fetch(CatalogModels.Filter filter, int page) throws Exception;
    JSONObject detail(CatalogModels.ContentKey key) throws Exception;
  }

  static final class Page {
    final List<JSONObject> items;
    final boolean more;

    Page(List<JSONObject> items, boolean more) {
      this.items = items;
      this.more = more;
    }
  }

  final List<Source> sources;

  SourceCatalog(Source... sources) {
    this.sources = java.util.Collections.unmodifiableList(java.util.Arrays.asList(sources.clone()));
  }

  JSONObject detail(CatalogModels.ContentKey key) throws Exception {
    for (Source source : sources)
      if (source.id().equals(key.source) && source.supports(key.kind)) return source.detail(key);
    throw new IOException("该内容来源不可用");
  }

  static String sourceName(JSONObject item) {
    return item.optString("source_name", item.optString("source_id"));
  }

  static List<JSONObject> objects(JSONArray rows) {
    List<JSONObject> items = new ArrayList<>();
    for (int i = 0; i < rows.length(); i++) {
      JSONObject item = rows.optJSONObject(i);
      if (item != null) items.add(item);
    }
    return items;
  }

  static boolean media(String value) {
    if (value.matches("asset:///demo/[a-z0-9-]+\\.(mp4|m3u8)")) return true;
    try {
      URI uri = URI.create(value);
      return "https".equals(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null;
    } catch (IllegalArgumentException invalid) {
      return false;
    }
  }
}
