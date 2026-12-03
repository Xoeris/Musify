package com.xoeris.android.app.musify.manager;

import android.content.Context;
import java.util.List;
import xime.media.entity.TrackEntity;
import xime.media.Metadata;
import xime.media.music.MusicEngine;

/* MusicManager restoration. */
public class MusicManager {
    private static MusicManager instance;
    private final xime.media.music.manager.MusicManager libManager;

    private MusicManager(Context context) {
        this.libManager = xime.media.music.manager.MusicManager.getInstance(context);
    }

    public static synchronized MusicManager getInstance(Context context) {
        if (instance == null) instance = new MusicManager(context);
        return instance;
    }

    public void play(Metadata metadata) { this.libManager.play(metadata); }
    public void play(TrackEntity track) { this.libManager.play(track); }
    public void play(List<TrackEntity> tracks, int index) { this.libManager.play(tracks, index); }
    public void play(List<TrackEntity> tracks, int index, String playlistName, long playlistId) { this.libManager.play(tracks, index, playlistName, playlistId); }

    public Metadata convertToMetadata(TrackEntity track) {
        return this.libManager.convertToMetadata(track);
    }

    public void playNext() { this.libManager.playNext(); }
    public void playPrevious() { this.libManager.playPrevious(); }
    public void togglePlayback() { this.libManager.togglePlayback(); }
    public void toggleShuffle() { this.libManager.toggleShuffle(); }
    public void cycleRepeatMode() { this.libManager.cycleRepeatMode(); }

    public MusicEngine getEngine() { return this.libManager.getEngine(); }
    public xime.media.music.manager.MusicManager getLibManager() { return this.libManager; }
}

