package io.github.weizuo909.suixintheatre;

import android.content.Context;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.*;
import androidx.media3.datasource.cache.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** A process-owned cache. All eviction state is guarded by the SimpleCache monitor. */
@UnstableApi
final class VideoCacheStore {
  private static VideoCacheStore singleton;

  static synchronized VideoCacheStore get(Context context) {
    if (singleton == null) singleton = new VideoCacheStore(context);
    return singleton;
  }

  final SimpleCache cache;
  final Context context;
  final BudgetEvictor evictor;
  final ExecutorService maintenance = Executors.newSingleThreadExecutor();
  private volatile String currentPrefix = "", nextPrefix = "";

  VideoCacheStore(Context context) {
    this.context = context.getApplicationContext();
    evictor = new BudgetEvictor();
    cache =
        new SimpleCache(
            new File(context.getCacheDir(), "media3"),
            evictor,
            new StandaloneDatabaseProvider(context));
  }

  void protectCurrent(String prefix) {
    synchronized (cache) {
      currentPrefix = prefix;
    }
  }

  void protectNext(String prefix) {
    synchronized (cache) {
      nextPrefix = prefix;
      evictor.nextPrefix = prefix;
    }
  }

  long bytes() {
    return cache.getCacheSpace();
  }

  private boolean protectedKey(String key) {
    return evictor.active(key)
        || (!currentPrefix.isEmpty() && key.startsWith(currentPrefix))
        || (!nextPrefix.isEmpty() && key.startsWith(nextPrefix));
  }

  void clean(boolean all, Set<String> ignoredSnapshot, CatalogRepository.Callback<Long> callback) {
    maintenance.execute(
        () -> {
          long before = bytes();
          try {
            // Always lock cache before touching eviction state; callbacks run under this same lock.
            synchronized (cache) {
              for (String key : new HashSet<>(cache.getKeys()))
                if (!protectedKey(key) && (all || evictor.expired(key))) cache.removeResource(key);
            }
            long freed = Math.max(0, before - bytes());
            new android.os.Handler(android.os.Looper.getMainLooper())
                .post(() -> callback.result(freed));
          } catch (Exception e) {
            new android.os.Handler(android.os.Looper.getMainLooper())
                .post(() -> callback.error(e.getMessage()));
          }
        });
  }

  DataSource.Factory readers() {
    return () ->
        new DataSource() {
          final FileDataSource file = new FileDataSource();
          String key;

          public void addTransferListener(TransferListener listener) {
            file.addTransferListener(listener);
          }

          public long open(DataSpec spec) throws IOException {
            key = spec.key;
            if (key != null)
              synchronized (cache) {
                evictor.acquire(key);
              }
            try {
              return file.open(spec);
            } catch (IOException e) {
              close();
              throw e;
            }
          }

          public int read(byte[] buffer, int offset, int length) throws IOException {
            return file.read(buffer, offset, length);
          }

          public android.net.Uri getUri() {
            return file.getUri();
          }

          public void close() throws IOException {
            try {
              file.close();
            } finally {
              if (key != null)
                synchronized (cache) {
                  evictor.release(key);
                  key = null;
                }
            }
          }
        };
  }

  DataSink.Factory writers() {
    return () ->
        new DataSink() {
          CacheDataSink sink;
          String key;
          long quota, used;

          public void open(DataSpec spec) throws IOException {
            close();
            used = 0;
            quota = 0;
            sink = null;
            key = spec.key;
            long wanted =
                spec.length == C.LENGTH_UNSET
                    ? 64L * 1024 * 1024
                    : Math.min(spec.length, 64L * 1024 * 1024);
            synchronized (cache) {
              quota = evictor.allocate(cache, key, wanted);
            }
            if (quota > 0) {
              sink = new CacheDataSink(cache, 5L * 1024 * 1024);
              try {
                sink.open(spec.subrange(0, quota));
              } catch (IOException e) {
                close();
              }
            }
          }

          public void write(byte[] data, int offset, int length) throws IOException {
            if (sink == null) return;
            int count = (int) Math.min(length, quota - used);
            if (count > 0) {
              try {
                sink.write(data, offset, count);
                used += count;
              } catch (IOException e) {
                close();
                return;
              }
            }
            // A full protected cache must not interrupt playback: remaining bytes bypass disk.
            if (used >= quota) close();
          }

          public void close() throws IOException {
            try {
              if (sink != null) {
                CacheDataSink closing = sink;
                sink = null;
                closing.close();
              }
            } catch (IOException ignored) {
            } // A failed disk cache must not fail the network media read.
            finally {
              if (key != null) {
                synchronized (cache) {
                  evictor.unallocate(key, quota);
                  key = null;
                }
                maintenance.execute(() -> evictor.trim(cache));
              }
            }
          }
        };
  }

  void close() {
    protectCurrent("");
    protectNext("");
  }

  static final class BudgetEvictor implements CacheEvictor {
    final long budget;
    final TreeSet<CacheSpan> spans =
        new TreeSet<>(
            (a, b) -> {
              int r = Long.compare(a.lastTouchTimestamp, b.lastTouchTimestamp);
              return r != 0 ? r : a.compareTo(b);
            });
    final Map<String, Integer> leases = new HashMap<>();
    long size, allocated;
    String nextPrefix = "";


    BudgetEvictor() {
      this.budget = PlaybackPolicy.VIDEO_BUDGET;
    }

    void acquire(String key) {
      leases.put(key, leases.getOrDefault(key, 0) + 1);
    }

    void release(String key) {
      int n = leases.getOrDefault(key, 0);
      if (n <= 1) leases.remove(key);
      else leases.put(key, n - 1);
    }

    boolean active(String key) {
      return leases.containsKey(key);
    }

    boolean pinned(String key) {
      return active(key) || (!nextPrefix.isEmpty() && key.startsWith(nextPrefix));
    }

    boolean expired(String key) {
      long recent = 0;
      for (CacheSpan s : spans)
        if (s.key.equals(key)) recent = Math.max(recent, s.lastTouchTimestamp);
      return recent < System.currentTimeMillis() - 7L * 86400000;
    }

    void trim(Cache c) {
      synchronized (c) {
        evict(c, 0);
      }
    }

    long allocate(Cache c, String key, long wanted) {
      if (key == null || wanted <= 0) return 0;
      evict(c, wanted);
      long value =
          Math.min(wanted, Math.max(0, budget - size - allocated));
      if (value > 0) {
        allocated += value;
        acquire(key);
      }
      return value;
    }

    void unallocate(String key, long value) {
      if (value > 0) {
        allocated = Math.max(0, allocated - value);
        release(key);
      }
    }

    private void evict(Cache c, long needed) {
      long allowance = Math.max(0, budget - allocated);
      for (CacheSpan span : new ArrayList<>(spans)) {
        if (pinned(span.key)) continue;
        if (size + needed <= allowance
            && span.lastTouchTimestamp >= System.currentTimeMillis() - 7L * 86400000) break;
        c.removeSpan(span);
      }
    }

    public boolean requiresCacheSpanTouches() {
      return true;
    }

    public void onCacheInitialized() {}

    public void onStartFile(Cache c, String key, long position, long length) {
      evict(c, 0);
    }

    public void onSpanAdded(Cache c, CacheSpan span) {
      spans.add(span);
      size += span.length;
      evict(c, 0);
    }

    public void onSpanRemoved(Cache c, CacheSpan span) {
      if (spans.remove(span)) size -= span.length;
    }

    public void onSpanTouched(Cache c, CacheSpan old, CacheSpan next) {
      onSpanRemoved(c, old);
      spans.add(next);
      size += next.length;
    }
  }
}
