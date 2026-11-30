package io.github.weizuo909.suixintheatre;

import android.content.*;
import androidx.room.Room;
import java.io.*;
import java.util.*;
import org.json.*;

final class LocalStore {
  final AppDatabase db;
  final SharedPreferences legacy;
  private final File backup;

  LocalStore(Context context) {
    legacy = context.getSharedPreferences("library", 0);
    backup = new File(context.getFilesDir(), "library-before-1.8.json");
    db =
        Room.databaseBuilder(context.getApplicationContext(), AppDatabase.class, "theatre.db")
            .build();
  }

  void migrate() throws Exception {
    boolean reconcile = legacy.getBoolean("pending_1_8_reconcile", false);
    if (db.data().find("migration", "1.7") != null && !reconcile) return;
    JSONObject snapshot =
        new JSONObject()
            .put("favorites", new JSONObject(legacy.getString("favorites", "{}")))
            .put("history", new JSONObject(legacy.getString("history", "{}")));
    if (!backup.exists()) {
      File tmp = new File(backup.getPath() + ".tmp");
      try (FileOutputStream out = new FileOutputStream(tmp)) {
        out.write(snapshot.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        out.getFD().sync();
      }
      if (!tmp.renameTo(backup)) throw new IOException("无法备份旧资料");
    }
    List<AppDatabase.Record> rows = new ArrayList<>();
    for (String bucket : Arrays.asList("favorites", "history")) {
      JSONObject data = snapshot.getJSONObject(bucket);
      Iterator<String> keys = data.keys();
      while (keys.hasNext()) {
        String key = keys.next();
        JSONObject item = data.optJSONObject(key);
        if (item == null) continue;
        AppDatabase.Record r = new AppDatabase.Record();
        r.bucket = bucket;
        r.identity = key;
        r.json = item.toString();
        r.episode = item.optInt("episode");
        r.episodeId = item.optString("episode_id");
        r.position = item.optLong("position");
        r.updated = item.optLong("saved_at");
        rows.add(r);
      }
    }
    db.runInTransaction(
        () -> {
          for (AppDatabase.Record r : rows) {
            AppDatabase.Record existing = db.data().find(r.bucket, r.identity);
            if (existing == null || (reconcile && r.updated > existing.updated)) db.data().put(r);
          }
          AppDatabase.Record done = new AppDatabase.Record();
          done.bucket = "migration";
          done.identity = "1.7";
          db.data().put(done);
        });
    if (reconcile && !legacy.edit().putBoolean("pending_1_8_reconcile", false).commit())
      throw new IOException("资料合并状态暂未保存");
  }

  List<CatalogModels.Content> list(String bucket) throws Exception {
    List<CatalogModels.Content> result = new ArrayList<>();
    for (AppDatabase.Record r : db.data().list(bucket)) {
      JSONObject j =
          new JSONObject(r.json)
              .put("episode", r.episode)
              .put("position", r.position)
              .put("episode_id", r.episodeId)
              .put("saved_at", r.updated);
      result.add(new CatalogModels.Content(j));
    }
    return result;
  }

  boolean favorite(CatalogModels.Content c) {
    return db.data().find("favorites", c.legacyId()) != null;
  }

  void toggle(CatalogModels.Content c) {
    if (favorite(c)) {
      db.data().delete("favorites", c.legacyId());
      try {
        JSONObject old = new JSONObject(legacy.getString("favorites", "{}"));
        old.remove(c.legacyId());
        legacy.edit().putString("favorites", old.toString()).apply();
      } catch (Exception ignored) {
      }
    } else put("favorites", c, 0, "", 0);
  }

  void put(String bucket, CatalogModels.Content c, int index, String episodeId, long position) {
    AppDatabase.Record r = new AppDatabase.Record();
    r.bucket = bucket;
    r.identity = c.legacyId();
    r.json = c.raw.toString();
    r.episode = index;
    r.episodeId = episodeId;
    r.position = Math.max(0, position);
    r.updated = System.currentTimeMillis();
    db.data().put(r);
    try {
      JSONObject old = new JSONObject(legacy.getString(bucket, "{}"));
      JSONObject item = legacySnapshot(c, index, episodeId, r.position, r.updated);
      old.put(c.legacyId(), item);
      legacy.edit().putString(bucket, old.toString()).apply();
    } catch (Exception ignored) {
    }
  }

  static JSONObject legacySnapshot(
      CatalogModels.Content c, int index, String episodeId, long position, long updated)
      throws Exception {
    JSONObject item =
        Library.compact(c.raw)
            .put("episode", index)
            .put("episode_id", episodeId)
            .put("position", position)
            .put("saved_at", updated);
    for (String field :
        new String[] {
          "duration_ms", "series_year", "series_area", "series_genres", "program_date", "updated_at"
        }) if (c.raw.has(field)) item.put(field, c.raw.get(field));
    return item;
  }

  void saveLegacy(CatalogModels.Content c, int index, String episodeId, long position)
      throws Exception {
    JSONObject old = new JSONObject(legacy.getString("history", "{}"));
    old.put(
        c.legacyId(),
        legacySnapshot(c, index, episodeId, Math.max(0, position), System.currentTimeMillis()));
    if (!legacy
        .edit()
        .putString("history", old.toString())
        .putBoolean("pending_1_8_reconcile", true)
        .commit()) throw new IOException("观看位置暂未保存");
  }

  void remove(String bucket, String identity) throws Exception {
    if (!bucket.equals("history") && !bucket.equals("favorites"))
      throw new IllegalArgumentException();
    db.data().delete(bucket, identity);
    JSONObject old = new JSONObject(legacy.getString(bucket, "{}"));
    old.remove(identity);
    legacy.edit().putString(bucket, old.toString()).apply();
  }

  void clear(String bucket) {
    if (!bucket.equals("history") && !bucket.equals("favorites"))
      throw new IllegalArgumentException();
    db.data().clear(bucket);
    legacy.edit().putString(bucket, "{}").apply();
  }

  void cache(String key, JSONArray data) {
    AppDatabase.CachedPage p = new AppDatabase.CachedPage();
    p.identity = key;
    p.json = data.toString();
    p.updated = System.currentTimeMillis();
    db.data().cache(p);
    db.data().trimCatalog(p.updated - 30L * 86400000);
  }

  void close() {
    db.close();
  }
}
