package com.xoeris.android.app.musify.optimization;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaPlayer;
import android.util.Log;

import xime.media.entity.TrackEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Smart preload manager that intelligently preloads tracks using MediaPlayer
 */
public class SmartPreloadManager {
    
    private static final String TAG = "SmartPreloadManager";
    private static final String PREFS_NAME = "smart_preload_prefs";
    
    // Preload configuration
    private static final int MAX_PRELOAD_TRACKS = 2;
    
    private final Context context;
    private final SharedPreferences prefs;
    private final ExecutorService preloadExecutor;
    private final ConcurrentHashMap<String, PreloadTask> activePreloads;
    private final Map<String, Integer> trackPlayCounts;
    private final Map<String, Long> trackSkipTimes;
    
    // We use a pool of MediaPlayers for preloading
    private final List<MediaPlayer> preloadPlayers = new ArrayList<>();
    
    // State
    private boolean isPreloadingEnabled = true;
    private boolean isOnWifi = true;
    private boolean isLowMemoryDevice = false;
    private List<TrackEntity> currentPlaylist = new ArrayList<>();
    private int currentTrackIndex = -1;
    
    public SmartPreloadManager(Context context) {
        this.context = context;
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.preloadExecutor = Executors.newFixedThreadPool(2);
        this.activePreloads = new ConcurrentHashMap<>();
        this.trackPlayCounts = new HashMap<>();
        this.trackSkipTimes = new HashMap<>();
        
        initializePreloadPlayers();
        loadUserPreferences();
        loadPlaybackStatistics();
    }
    
    private void initializePreloadPlayers() {
        for (int i = 0; i < MAX_PRELOAD_TRACKS; i++) {
            preloadPlayers.add(new MediaPlayer());
        }
    }
    
    public void updatePlaylist(List<TrackEntity> playlist, int currentIndex) {
        this.currentPlaylist = new ArrayList<>(playlist);
        this.currentTrackIndex = currentIndex;
        
        cancelAllPreloads();
        
        if (isPreloadingEnabled && !playlist.isEmpty()) {
            preloadExecutor.execute(this::performIntelligentPreloading);
        }
    }
    
    private void performIntelligentPreloading() {
        if (currentPlaylist.isEmpty() || currentTrackIndex < 0) {
            return;
        }
        
        List<TrackEntity> tracksToPreload = selectTracksForPreloading();
        
        int playerIndex = 0;
        for (TrackEntity trackEntity : tracksToPreload) {
            if (playerIndex >= preloadPlayers.size()) break;
            preloadTrack(trackEntity, preloadPlayers.get(playerIndex++));
        }
    }
    
    private List<TrackEntity> selectTracksForPreloading() {
        List<TrackEntity> candidates = new ArrayList<>();
        if (currentTrackIndex + 1 < currentPlaylist.size()) {
            candidates.add(currentPlaylist.get(currentTrackIndex + 1));
        }
        if (candidates.size() < MAX_PRELOAD_TRACKS && currentTrackIndex + 2 < currentPlaylist.size()) {
            candidates.add(currentPlaylist.get(currentTrackIndex + 2));
        }
        return candidates;
    }
    
    private void preloadTrack(TrackEntity trackEntity, MediaPlayer mp) {
        if (trackEntity == null || activePreloads.containsKey(trackEntity.getPath())) {
            return;
        }
        
        Log.d(TAG, "Starting preload for: " + trackEntity.getTitle());
        
        PreloadTask task = new PreloadTask(trackEntity);
        activePreloads.put(trackEntity.getPath(), task);
        
        Future<?> future = preloadExecutor.submit(() -> {
            try {
                mp.reset();
                mp.setDataSource(context, android.net.Uri.parse(trackEntity.getPath()));
                mp.prepareAsync();
                mp.setOnPreparedListener(mediaPlayer -> {
                    task.setCompleted(true);
                    Log.d(TAG, "Preload completed for: " + trackEntity.getTitle());
                });
            } catch (Exception e) {
                Log.e(TAG, "Error preloading trackEntity: " + trackEntity.getTitle(), e);
                task.setCompleted(false);
            }
        });
        
        task.setFuture(future);
    }
    
    public void recordTrackPlay(TrackEntity trackEntity) {
        if (trackEntity == null) return;
        String trackPath = trackEntity.getPath();
        int currentCount = trackPlayCounts.getOrDefault(trackPath, 0);
        trackPlayCounts.put(trackPath, currentCount + 1);
        if (currentCount % 5 == 0) savePlaybackStatistics();
    }
    
    public void recordTrackSkip(TrackEntity trackEntity, long skipTime) {
        if (trackEntity == null) return;
        trackSkipTimes.put(trackEntity.getPath(), skipTime);
    }
    
    public void updateConditions(boolean isOnWifi, boolean isLowMemoryDevice) {
        this.isOnWifi = isOnWifi;
        this.isLowMemoryDevice = isLowMemoryDevice;
    }
    
    public void cancelAllPreloads() {
        for (PreloadTask task : activePreloads.values()) {
            if (task.getFuture() != null) task.getFuture().cancel(true);
        }
        activePreloads.clear();
        for (MediaPlayer mp : preloadPlayers) {
            try { mp.reset(); } catch (Exception e) {}
        }
    }
    
    public void cancelPreload(String trackPath) {
        PreloadTask task = activePreloads.remove(trackPath);
        if (task != null && task.getFuture() != null) {
            task.getFuture().cancel(true);
        }
    }
    
    public boolean isTrackPreloaded(TrackEntity trackEntity) {
        if (trackEntity == null) return false;
        PreloadTask task = activePreloads.get(trackEntity.getPath());
        return task != null && task.isCompleted();
    }
    
    public void setPreloadingEnabled(boolean enabled) {
        this.isPreloadingEnabled = enabled;
        if (!enabled) cancelAllPreloads();
        prefs.edit().putBoolean("preloading_enabled", enabled).apply();
    }
    
    private void loadUserPreferences() {
        isPreloadingEnabled = prefs.getBoolean("preloading_enabled", true);
    }
    
    private void loadPlaybackStatistics() {
        Map<String, ?> allPrefs = prefs.getAll();
        for (Map.Entry<String, ?> entry : allPrefs.entrySet()) {
            if (entry.getKey().startsWith("play_count_")) {
                String trackPath = entry.getKey().substring("play_count_".length());
                if (entry.getValue() instanceof Integer) {
                    trackPlayCounts.put(trackPath, (Integer) entry.getValue());
                }
            }
        }
    }
    
    private void savePlaybackStatistics() {
        SharedPreferences.Editor editor = prefs.edit();
        for (Map.Entry<String, Integer> entry : trackPlayCounts.entrySet()) {
            editor.putInt("play_count_" + entry.getKey(), entry.getValue());
        }
        editor.apply();
    }
    
    public void shutdown() {
        cancelAllPreloads();
        preloadExecutor.shutdown();
        for (MediaPlayer mp : preloadPlayers) {
            mp.release();
        }
        savePlaybackStatistics();
    }
    
    private static class PreloadTask {
        private final TrackEntity trackEntity;
        private Future<?> future;
        private boolean completed = false;
        
        public PreloadTask(TrackEntity trackEntity) { this.trackEntity = trackEntity; }
        public TrackEntity getTrack() { return trackEntity; }
        public Future<?> getFuture() { return future; }
        public void setFuture(Future<?> future) { this.future = future; }
        public boolean isCompleted() { return completed; }
        public void setCompleted(boolean completed) { this.completed = completed; }
    }
}

