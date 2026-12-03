package com.xoeris.android.app.musify.glide;

import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.load.Options;
import com.bumptech.glide.load.model.ModelLoader;
import com.bumptech.glide.load.model.ModelLoaderFactory;
import com.bumptech.glide.load.model.MultiModelLoaderFactory;
import com.bumptech.glide.signature.ObjectKey;

import java.io.File;
import java.io.InputStream;

/**
 * ModelLoader that matches audio files to the AudioCoverFetcher
 */
public class AudioCoverModelLoader<T> implements ModelLoader<T, InputStream> {

    private final ModelConverter<T> converter;

    public AudioCoverModelLoader(ModelConverter<T> converter) {
        this.converter = converter;
    }

    @Nullable
    @Override
    public LoadData<InputStream> buildLoadData(@NonNull T model, int width, int height, @NonNull Options options) {
        String path = converter.convert(model);
        if (path == null) return null;
        return new LoadData<>(new ObjectKey(path), new AudioCoverFetcher(path));
    }

    @Override
    public boolean handles(@NonNull T model) {
        String path = converter.convert(model);
        if (path == null) return false;
        
        // Skip content URIs, they are handled by MediaStore loaders
        if (path.startsWith("content://")) return false;
        
        File file = new File(path);
        if (!file.exists()) return false;
        
        String lowerModel = path.toLowerCase();
        return lowerModel.endsWith(".mp3") || 
               lowerModel.endsWith(".flac") || 
               lowerModel.endsWith(".m4a") || 
               lowerModel.endsWith(".wav") || 
               lowerModel.endsWith(".ogg") ||
               lowerModel.endsWith(".aac");
    }

    public interface ModelConverter<T> {
        String convert(T model);
    }

    public static class Factory implements ModelLoaderFactory<String, InputStream> {
        @NonNull
        @Override
        public ModelLoader<String, InputStream> build(@NonNull MultiModelLoaderFactory multiFactory) {
            return new AudioCoverModelLoader<>(model -> model);
        }

        @Override
        public void teardown() {}
    }

    public static class UriFactory implements ModelLoaderFactory<Uri, InputStream> {
        @NonNull
        @Override
        public ModelLoader<Uri, InputStream> build(@NonNull MultiModelLoaderFactory multiFactory) {
            return new AudioCoverModelLoader<>(model -> {
                if (model.getScheme() == null || model.getScheme().equals("file")) {
                    return model.getPath();
                }
                return null;
            });
        }

        @Override
        public void teardown() {}
    }
}

