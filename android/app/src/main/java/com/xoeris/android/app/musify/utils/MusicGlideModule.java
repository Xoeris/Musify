package com.xoeris.android.app.musify.utils;

import android.content.Context;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;
import com.bumptech.glide.GlideBuilder;
import com.bumptech.glide.Registry;
import com.bumptech.glide.annotation.GlideModule;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.engine.cache.InternalCacheDiskCacheFactory;
import com.bumptech.glide.load.engine.cache.LruResourceCache;
import com.bumptech.glide.load.engine.cache.MemorySizeCalculator;
import com.bumptech.glide.module.AppGlideModule;
import com.bumptech.glide.request.RequestOptions;

/**
 * Custom Glide module for app-wide configuration
 */
@GlideModule
public final class MusicGlideModule extends AppGlideModule {
    
    private static final int MEMORY_CACHE_SIZE_MB = 50;
    private static final int DISK_CACHE_SIZE_MB = 250;
    
    @Override
    public void applyOptions(@NonNull Context context, @NonNull GlideBuilder builder) {
        // Configure memory manager
        MemorySizeCalculator calculator = new MemorySizeCalculator.Builder(context)
                .setMemoryCacheScreens(2)
                .setBitmapPoolScreens(3)
                .build();
        
        builder.setMemoryCache(new LruResourceCache(MEMORY_CACHE_SIZE_MB * 1024 * 1024));
        
        // Configure disk manager
        builder.setDiskCache(new InternalCacheDiskCacheFactory(
                context, "image_manager_disk_cache", DISK_CACHE_SIZE_MB * 1024 * 1024));
        
        // Set default decode format for better performance
        builder.setDefaultRequestOptions(
                new RequestOptions()
                        .format(DecodeFormat.PREFER_ARGB_8888)
                        .disallowHardwareConfig()
        );
    }
    
    @Override
    public void registerComponents(@NonNull Context context, @NonNull Glide glide, @NonNull Registry registry) {
        // Register custom component to extract artwork from audio files
        registry.prepend(String.class, java.io.InputStream.class, new com.xoeris.android.app.musify.glide.AudioCoverModelLoader.Factory());
        registry.prepend(android.net.Uri.class, java.io.InputStream.class, new com.xoeris.android.app.musify.glide.AudioCoverModelLoader.UriFactory());
    }
    
    @Override
    public boolean isManifestParsingEnabled() {
        return false;
    }
}
