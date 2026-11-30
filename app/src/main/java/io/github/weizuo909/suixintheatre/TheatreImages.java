package io.github.weizuo909.suixintheatre;

import android.content.Context;
import com.bumptech.glide.*;
import com.bumptech.glide.annotation.GlideModule;
import com.bumptech.glide.integration.okhttp3.OkHttpUrlLoader;
import com.bumptech.glide.load.engine.cache.InternalCacheDiskCacheFactory;
import com.bumptech.glide.load.model.GlideUrl;
import com.bumptech.glide.module.AppGlideModule;
import java.io.InputStream;

@GlideModule
public final class TheatreImages extends AppGlideModule {
  @Override
  public void applyOptions(Context context, GlideBuilder builder) {
    builder.setDiskCache(
        new InternalCacheDiskCacheFactory(context, "artwork", PlaybackPolicy.IMAGE_BUDGET));
  }

  @Override
  public void registerComponents(Context context, Glide glide, Registry registry) {
    registry.replace(
        GlideUrl.class, InputStream.class, new OkHttpUrlLoader.Factory(NetworkClients.IMAGES));
  }

  @Override
  public boolean isManifestParsingEnabled() {
    return false;
  }
}
