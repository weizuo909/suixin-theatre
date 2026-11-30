package io.github.weizuo909.suixintheatre;

import android.content.Context;
import androidx.media3.common.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.*;
import androidx.media3.datasource.cache.*;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider;
import androidx.media3.exoplayer.source.*;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@UnstableApi
final class MediaSources implements MediaSource.Factory {
  static final class Entry {
    final String identity, url;
    final Map<String, String> headers;
    final boolean live;

    Entry(String identity, String url, Map<String, String> headers, boolean live) {
      this.identity = identity;
      this.url = url;
      this.headers = headers;
      this.live = live;
    }
  }

  final Context context;
  final VideoCacheStore cache;
  final Map<String, Entry> entries = new ConcurrentHashMap<>();
  final Map<String, java.util.concurrent.atomic.AtomicLong> hits = new ConcurrentHashMap<>();

  long cachedBytes(String identity) {
    java.util.concurrent.atomic.AtomicLong value = hits.get(identity);
    return value == null ? 0 : value.get();
  }

  MediaSources(Context context, VideoCacheStore cache) {
    this.context = context;
    this.cache = cache;
  }

  MediaItem register(Entry e) {
    entries.put(e.identity, e);
    MediaItem.Builder builder = new MediaItem.Builder().setMediaId(e.identity).setUri(e.url);
    if (e.live)
      builder.setLiveConfiguration(
          new MediaItem.LiveConfiguration.Builder()
              .setTargetOffsetMs(PlaybackPolicy.LIVE_TARGET_OFFSET_MS)
              .setMinPlaybackSpeed(.97f)
              .setMaxPlaybackSpeed(1.03f)
              .build());
    return builder.build();
  }

  void forget(String id) {
    entries.remove(id);
    hits.remove(id);
  }

  @Override
  public MediaSource createMediaSource(MediaItem item) {
    Entry e = entries.get(item.mediaId);
    if (e == null) throw new IllegalStateException("Unknown media identity");
    OkHttpDataSource.Factory http =
        new OkHttpDataSource.Factory(NetworkClients.MEDIA).setDefaultRequestProperties(e.headers);
    DataSource.Factory upstream = new DefaultDataSource.Factory(context, http);
    DataSource.Factory factory =
        e.live || e.url.startsWith("asset:///")
            ? upstream
            : new CacheDataSource.Factory()
                .setCache(cache.cache)
                .setCacheReadDataSourceFactory(cache.readers())
                .setCacheWriteDataSinkFactory(cache.writers())
                .setUpstreamDataSourceFactory(upstream)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                .setCacheKeyFactory(spec -> e.identity + "|" + spec.uri.toString())
                .setEventListener(
                    new CacheDataSource.EventListener() {
                      public void onCachedBytesRead(long cacheSize, long bytes) {
                        hits.computeIfAbsent(
                                e.identity, k -> new java.util.concurrent.atomic.AtomicLong())
                            .addAndGet(bytes);
                      }

                      public void onCacheIgnored(int reason) {}
                    });
    DefaultMediaSourceFactory result = new DefaultMediaSourceFactory(factory);
    if (drm != null) result.setDrmSessionManagerProvider(drm);
    if (errors != null) result.setLoadErrorHandlingPolicy(errors);
    return result.createMediaSource(item);
  }

  @Override
  public int[] getSupportedTypes() {
    return new int[] {C.CONTENT_TYPE_HLS, C.CONTENT_TYPE_OTHER};
  }

  DrmSessionManagerProvider drm;
  LoadErrorHandlingPolicy errors;

  @Override
  public MediaSource.Factory setDrmSessionManagerProvider(DrmSessionManagerProvider p) {
    drm = p;
    return this;
  }

  @Override
  public MediaSource.Factory setLoadErrorHandlingPolicy(LoadErrorHandlingPolicy p) {
    errors = p;
    return this;
  }
}
