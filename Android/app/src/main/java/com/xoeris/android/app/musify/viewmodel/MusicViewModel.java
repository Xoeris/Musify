package com.xoeris.android.app.musify.viewmodel;

import android.app.Application;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import java.util.List;
import xime.media.entity.TrackEntity;
import xime.media.Queue;
import xime.media.music.service.MusicService;

/* MusicViewModel restoration. */
public class MusicViewModel extends xime.media.music.viewmodel.MusicViewModel {
    private final MutableLiveData<Integer> currentTrackIndex = new MutableLiveData<>(-1);
    private final MutableLiveData<Integer> currentQueueIndex = new MutableLiveData<>(-1);
    private final MutableLiveData<TrackEntity> currentTrack = new MutableLiveData<>();
    private final MutableLiveData<Long> currentPlaylistId = new MutableLiveData<>(-1L);
    private final MutableLiveData<Boolean> isShuffleEnabled = new MutableLiveData<>(false);
    private final MutableLiveData<List<TrackEntity>> queueTracks = new MutableLiveData<>();
    private final MutableLiveData<Queue.RepeatMode> repeatMode = new MutableLiveData<>(Queue.RepeatMode.NONE);

    public MusicViewModel(Application application) {
        super(application, com.xoeris.android.app.musify.service.MusicService.class);
    }

    @Override
    protected void updateState() {
        super.updateState();
        if (this.serviceBound && this.musicBinder != null) {
            this.isShuffleEnabled.postValue(this.musicBinder.isShuffleEnabled());
            this.repeatMode.postValue(this.musicBinder.getRepeatMode());
            List<TrackEntity> queue = this.musicBinder.getCurrentPlaylist();
            this.queueTracks.postValue(queue);
            int index = this.musicBinder.getCurrentTrackIndex();
            this.currentTrackIndex.postValue(index);
            this.currentQueueIndex.postValue(this.musicBinder.getCurrentQueueIndex());
            this.currentPlaylistId.postValue(this.musicBinder.getCurrentPlaylistId());
            
            // Robust current track detection: binder's direct currentTrack is more reliable than queue lookup
            TrackEntity binderTrack = this.musicBinder.getCurrentTrack();
            if (binderTrack != null) {
                this.currentTrack.postValue(binderTrack);
            } else if (queue != null && index >= 0 && index < queue.size()) {
                this.currentTrack.postValue(queue.get(index));
            } else {
                this.currentTrack.postValue(null);
            }
        }
    }

    public void toggleShuffle() {
        if (this.musicBinder != null) {
            this.musicBinder.toggleShuffle();
            updateState();
        }
    }

    public void toggleRepeat() {
        if (this.musicBinder != null) {
            this.musicBinder.toggleRepeatMode();
            updateState();
        }
    }

    public void playPause() {
        if (this.musicBinder != null) {
            if (this.musicBinder.isPlaying()) this.musicBinder.pause();
            else this.musicBinder.play();
            updateState();
        }
    }

    public void playTracks(List<TrackEntity> tracks, int startIndex, String playlistName, long playlistId) {
        if (this.musicBinder != null) {
            this.musicBinder.playTracks(tracks, startIndex, playlistName, playlistId);
            updateState();
        }
    }

    public void shuffleAll(List<TrackEntity> tracks) {
        if (this.musicBinder != null) {
            // Per-context: switch to Library context first, then enable shuffle for that context
            this.musicBinder.playTracks(tracks, 0, "Library", -1L);
            if (!this.musicBinder.isShuffleEnabled()) this.musicBinder.toggleShuffle();
            updateState();
        }
    }

    public void shuffleAll(List<TrackEntity> tracks, String playlistName, long playlistId) {
        if (this.musicBinder != null) {
            this.musicBinder.playTracks(tracks, 0, playlistName, playlistId);
            if (!this.musicBinder.isShuffleEnabled()) this.musicBinder.toggleShuffle();
            updateState();
        }
    }

    public long getCurrentPlaylistIdValue() {
        if (this.musicBinder != null) return this.musicBinder.getCurrentPlaylistId();
        return -1L;
    }

    public LiveData<Long> getCurrentPlaylistId() { return this.currentPlaylistId; }
    public LiveData<Boolean> getIsShuffleEnabled() { return this.isShuffleEnabled; }
    public LiveData<Queue.RepeatMode> getRepeatMode() { return this.repeatMode; }
    public LiveData<List<TrackEntity>> getQueueTracks() { return this.queueTracks; }
    public LiveData<Integer> getCurrentTrackIndex() { return this.currentTrackIndex; }
    public LiveData<Integer> getCurrentQueueIndex() { return this.currentQueueIndex; }
    public LiveData<TrackEntity> getCurrentTrack() { return this.currentTrack; }

    public void loadCurrentQueue() { updateState(); }
    public void refreshCurrentTrack() { updateState(); }
    public void refreshState() { updateState(); }
    
    public void clearQueue() {
        if (this.musicBinder != null) {
            // Implementation logic usually handled by service/sphere
        }
    }

    public void shuffleQueue() {
        if (this.musicBinder != null) {
            this.musicBinder.toggleShuffle();
            updateState();
        }
    }

    public void playTrackAtPosition(int position) {
        if (this.musicBinder != null) {
            this.musicBinder.getService().musicSphere.getQueue().jumpTo(position);
            updateState();
        }
    }

    public void removeTrackFromQueue(int position) {
        if (this.musicBinder != null) {
            this.musicBinder.removeTrack(position);
            updateState();
        }
    }

    public void moveTrackInQueue(int from, int to) {
        if (this.musicBinder != null) {
            this.musicBinder.moveTrack(from, to);
            updateState();
        }
    }

    public void moveTrackToNext(int position) {
        // Feature stub
    }

    public MusicService.MusicBinder getMusicBinder() {
        return this.musicBinder;
    }
}

