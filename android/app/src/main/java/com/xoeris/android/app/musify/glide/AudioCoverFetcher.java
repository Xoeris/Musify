package com.xoeris.android.app.musify.glide;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.util.Log;

import androidx.annotation.NonNull;

import com.bumptech.glide.Priority;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.data.DataFetcher;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;

/**
 * DataFetcher that extracts embedded artwork from audio files using MediaMetadataRetriever
 */
public class AudioCoverFetcher implements DataFetcher<InputStream> {
    private static final String TAG = "AudioCoverFetcher";
    private final String model;

    public AudioCoverFetcher(String model) {
        this.model = model;
    }

    @Override
    public void loadData(@NonNull Priority priority, @NonNull DataCallback<? super InputStream> callback) {
        MediaMetadataRetriever retriever = null;
        try {
            retriever = new MediaMetadataRetriever();
            retriever.setDataSource(model);
            byte[] art = retriever.getEmbeddedPicture();
            if (art != null) {
                callback.onDataReady(new ByteArrayInputStream(art));
            } else {
                callback.onLoadFailed(new Exception("No embedded artwork found in: " + model));
            }
        } catch (Exception e) {
            Log.e(TAG, "Error fetching audio cover", e);
            callback.onLoadFailed(e);
        } finally {
            if (retriever != null) {
                try {
                    retriever.release();
                } catch (Exception ignored) {}
            }
        }
    }

    @Override
    public void cleanup() {
        // Nothing to clean up
    }

    @Override
    public void cancel() {
        // Cannot cancel MediaMetadataRetriever easily
    }

    @NonNull
    @Override
    public Class<InputStream> getDataClass() {
        return InputStream.class;
    }

    @NonNull
    @Override
    public DataSource getDataSource() {
        return DataSource.LOCAL;
    }
}

