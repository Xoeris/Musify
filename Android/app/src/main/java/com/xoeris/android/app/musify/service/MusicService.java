package com.xoeris.android.app.musify.service;

import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Bitmap;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.optimization.GlideImageOptimizer;
import com.xoeris.android.app.musify.activity.MainActivity;
import com.xoeris.android.app.musify.fragment.SettingsFragment;

import xime.media.entity.TrackEntity;

/* MusicService restoration. */
public class MusicService extends xime.media.music.service.MusicService {
    public static final String ACTION_QUEUE_CHANGED = "com.xasm.elarion.musify.QUEUE_CHANGED";
    private GlideImageOptimizer glideOptimizer;

    @Override
    public void onCreate() {
        this.glideOptimizer = new GlideImageOptimizer(this);
        super.onCreate();
        loadSavedStates();
    }

    private void loadSavedStates() {
        boolean crossfade = SettingsFragment.isCrossfadeEnabled(this);
        int duration = SettingsFragment.getCrossfadeDuration(this);
        this.libEngine.setCrossfadeDuration(crossfade ? duration : 0);
    }

    @Override
    protected PendingIntent getSessionActivityIntent() {
        Intent intent = new Intent(this, MainActivity.class);
        return PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override protected int getSmallIconResId() { return R.drawable.ic_music_note; }
    @Override protected int getPlayIconResId() { return R.drawable.ic_play; }
    @Override protected int getPauseIconResId() { return R.drawable.ic_pause; }
    @Override protected int getNextIconResId() { return R.drawable.ic_skip_next; }
    @Override protected int getPreviousIconResId() { return R.drawable.ic_skip_previous; }

    @Override
    protected void loadArtwork(TrackEntity track, final ArtworkCallback callback) {
        String artPath = SettingsFragment.preferTrackArt(this) ? track.getTrackArt() : track.getAlbumArt();
        if (this.glideOptimizer != null && artPath != null) {
            this.glideOptimizer.loadAlbumArtWithCallback(artPath, new GlideImageOptimizer.AlbumArtCallback() {
                @Override public void onAlbumArtLoaded(Bitmap bitmap) { callback.onArtworkLoaded(bitmap); }
                @Override public void onAlbumArtLoadFailed() { callback.onArtworkLoaded(null); }
            });
        } else callback.onArtworkLoaded(null);
    }

    @Override
    public void onDestroy() {
        if (this.glideOptimizer != null) this.glideOptimizer.clearMemoryCache();
        super.onDestroy();
    }
}

