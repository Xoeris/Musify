package com.xoeris.android.app.musify.optimization;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.widget.ImageView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.bitmap.BitmapTransitionOptions;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.RequestOptions;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/* GlideImageOptimizer restoration. */
public class GlideImageOptimizer {
    private static final String TAG = "GlideImageOptimizer";
    private final Context context;
    private ImageQuality currentQuality = ImageQuality.MEDIUM;
    private final ExecutorService preloadExecutor = Executors.newFixedThreadPool(2);

    public interface AlbumArtCallback {
        void onAlbumArtLoaded(Bitmap bitmap);
        void onAlbumArtLoadFailed();
    }

    public enum ImageQuality {
        LOW(256, DecodeFormat.PREFER_RGB_565),
        MEDIUM(512, DecodeFormat.PREFER_ARGB_8888),
        HIGH(1024, DecodeFormat.PREFER_ARGB_8888);

        public final int maxSize;
        public final DecodeFormat format;
        ImageQuality(int maxSize, DecodeFormat format) { this.maxSize = maxSize; this.format = format; }
    }

    public GlideImageOptimizer(Context context) {
        this.context = context.getApplicationContext();
    }

    public void loadAlbumArt(String path, ImageView imageView, int radius) {
        RequestOptions options = createOptions().transform(new CenterCrop(), new RoundedCorners(radius));
        Glide.with(context).asBitmap().load(path).apply(options).transition(BitmapTransitionOptions.withCrossFade()).into(imageView);
    }

    public void loadAlbumArtWithCallback(String path, AlbumArtCallback callback) {
        Glide.with(context).asBitmap().load(path).apply(createOptions()).into(new CustomTarget<Bitmap>() {
            @Override public void onResourceReady(@NonNull Bitmap resource, @Nullable Transition<? super Bitmap> transition) { callback.onAlbumArtLoaded(resource); }
            @Override public void onLoadCleared(@Nullable Drawable placeholder) { callback.onAlbumArtLoadFailed(); }
            @Override public void onLoadFailed(@Nullable Drawable errorDrawable) { callback.onAlbumArtLoadFailed(); }
        });
    }

    private RequestOptions createOptions() {
        return new RequestOptions().format(currentQuality.format).override(currentQuality.maxSize).diskCacheStrategy(DiskCacheStrategy.ALL);
    }

    public void clearMemoryCache() { Glide.get(context).clearMemory(); }
    public void cleanup() { preloadExecutor.shutdown(); }
}

