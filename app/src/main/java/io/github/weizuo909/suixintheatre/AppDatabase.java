package io.github.weizuo909.suixintheatre;

import androidx.annotation.NonNull;
import androidx.room.*;
import java.util.List;

@Database(entities={AppDatabase.Record.class,AppDatabase.CachedPage.class},version=1,exportSchema=true)
abstract class AppDatabase extends RoomDatabase {
    @Entity(tableName="library",primaryKeys={"bucket","identity"})
    public static class Record {
        @NonNull public String bucket="",identity="";
        public String json="",episodeId=""; public int episode; public long position,updated;
    }
    @Entity(tableName="catalog")
    public static class CachedPage {
        @PrimaryKey @NonNull public String identity="";
        public String json="";public long updated;
    }
    @Dao interface Data {
        @Query("SELECT * FROM library WHERE bucket=:bucket ORDER BY updated DESC") List<Record> list(String bucket);
        @Query("SELECT * FROM library WHERE bucket=:bucket AND identity=:key LIMIT 1") Record find(String bucket,String key);
        @Insert(onConflict=OnConflictStrategy.REPLACE) void put(Record row);
        @Query("DELETE FROM library WHERE bucket=:bucket AND identity=:key") void delete(String bucket,String key);
        @Query("DELETE FROM library WHERE bucket=:bucket") void clear(String bucket);
        @Insert(onConflict=OnConflictStrategy.REPLACE) void cache(CachedPage row);
        @Query("SELECT * FROM catalog WHERE identity=:key LIMIT 1") CachedPage cache(String key);
        @Query("SELECT * FROM catalog ORDER BY updated DESC LIMIT 100") List<CachedPage> cached();
        @Query("DELETE FROM catalog WHERE updated < :before") void trimCatalog(long before);
    }
    abstract Data data();
}
