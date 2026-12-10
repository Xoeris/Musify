package com.xoeris.android.app.musify.viewmodel;

import android.app.Application;
import android.util.Log;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import xime.media.dao.DeletedPlaylistDao;
import xime.media.dao.PlaylistDao;
import xime.media.database.MusicDatabase;
import xime.media.entity.DeletedPlaylistEntity;
import xime.media.entity.PlaylistEntity;
import xime.media.entity.PlaylistTrackEntity;
import xime.media.entity.PlaylistWithArt;
import xime.media.entity.TrackEntity;

import com.xoeris.android.app.musify.cloud.PlaylistCloudSync;

/* PlaylistViewModel restoration. */
public class PlaylistViewModel extends AndroidViewModel {
    private final LiveData<List<PlaylistEntity>> allPlaylists;
    private final LiveData<List<PlaylistWithArt>> allPlaylistsWithArt;
    private long currentPlaylistId = -1;
    private LiveData<List<TrackEntity>> currentPlaylistTracks;
    private final MusicDatabase database;
    private final DeletedPlaylistDao deletedPlaylistDao;
    private final MutableLiveData<String> errorMessage = new MutableLiveData<>();
    private final ExecutorService executor;
    private final MutableLiveData<Boolean> isLoading = new MutableLiveData<>(false);
    private final PlaylistDao playlistDao;

    public PlaylistViewModel(Application application) {
        super(application);
        this.database = MusicDatabase.getDatabase(application);
        this.playlistDao = this.database.playlistDao();
        this.deletedPlaylistDao = this.database.deletedPlaylistDao();
        this.executor = MusicDatabase.databaseWriteExecutor;
        this.allPlaylists = this.playlistDao.getAllPlaylists();
        this.allPlaylistsWithArt = this.playlistDao.getAllPlaylistsWithArt();
    }

    public void createPlaylist(String name) {
        if (name == null || name.trim().isEmpty()) {
            errorMessage.setValue("Playlist name cannot be empty");
            return;
        }
        executor.execute(() -> {
            try {
                PlaylistEntity p = new PlaylistEntity(name.trim(), "");
                playlistDao.insertPlaylist(p);
                scheduleCloudBackup();
            } catch (Exception e) {
                errorMessage.postValue("Failed to create: " + e.getMessage());
            }
        });
    }

    public void insertPlaylist(PlaylistEntity p) {
        executor.execute(() -> {
            try { playlistDao.insertPlaylist(p); scheduleCloudBackup(); }
            catch (Exception e) { errorMessage.postValue("Failed to insert: " + e.getMessage()); }
        });
    }

    public void createPlaylistFromTracks(String name, String desc, List<TrackEntity> tracks) {
        if (name == null || name.trim().isEmpty()) {
            errorMessage.setValue("Playlist name cannot be empty");
            return;
        }
        isLoading.setValue(true);
        executor.execute(() -> {
            try {
                PlaylistEntity p = new PlaylistEntity(name.trim(), desc != null ? desc.trim() : "");
                p.setCreatedAt(System.currentTimeMillis());
                p.setTrackCount(tracks != null ? tracks.size() : 0);
                long id = playlistDao.insertPlaylist(p);
                
                if (tracks != null) {
                    List<PlaylistTrackEntity> ptList = new ArrayList<>();
                    for (int i = 0; i < tracks.size(); i++) {
                        PlaylistTrackEntity pt = new PlaylistTrackEntity(id, tracks.get(i).getId(), i);
                        pt.setAddedAt(System.currentTimeMillis());
                        ptList.add(pt);
                    }
                    playlistDao.insertPlaylistTracks(ptList);
                    scheduleCloudBackup();
                }
            } catch (Exception e) {
                errorMessage.postValue("Failed to create: " + e.getMessage());
            } finally {
                isLoading.postValue(false);
            }
        });
    }

    public void updatePlaylist(PlaylistEntity p) {
        executor.execute(() -> {
            try {
                p.setUpdatedAt(System.currentTimeMillis());
                playlistDao.updatePlaylist(p);
                scheduleCloudBackup();
            } catch (Exception e) { errorMessage.postValue("Failed to update: " + e.getMessage()); }
        });
    }

    public void deletePlaylist(PlaylistEntity p) {
        executor.execute(() -> {
            try {
                playlistDao.deletePlaylist(p);
                scheduleCloudBackup();
                // Clear per-context shuffle/repeat so deleted ids don't leave stale prefs
                try {
                    xime.media.MediaPrefs prefs = new xime.media.MediaPrefs(getApplication());
                    prefs.clearContext(xime.media.MediaPrefs.contextKeyForPlaylist(p.getId()));
                } catch (Exception ignored) {}
            }
            catch (Exception e) { errorMessage.postValue("Failed to delete: " + e.getMessage()); }
        });
    }

    public void addTrackToPlaylist(long pId, long tId) {
        executor.execute(() -> {
            try {
                int next = playlistDao.getMaxPositionInPlaylist(pId) + 1;
                PlaylistTrackEntity pt = new PlaylistTrackEntity(pId, tId, next);
                pt.setAddedAt(System.currentTimeMillis());
                playlistDao.insertPlaylistTrack(pt);
                updatePlaylistMetadata(pId);
                scheduleCloudBackup();
            } catch (Exception e) { errorMessage.postValue("Failed to add track: " + e.getMessage()); }
        });
    }

    public void syncPlaylistTracks(long pId, List<Long> tIds) {
        executor.execute(() -> {
            try {
                playlistDao.clearPlaylist(pId);
                if (tIds != null && !tIds.isEmpty()) {
                    List<PlaylistTrackEntity> ptList = new ArrayList<>();
                    for (int i = 0; i < tIds.size(); i++) {
                        PlaylistTrackEntity pt = new PlaylistTrackEntity(pId, tIds.get(i), i);
                        pt.setAddedAt(System.currentTimeMillis());
                        ptList.add(pt);
                    }
                    playlistDao.insertPlaylistTracks(ptList);
                }
                updatePlaylistMetadata(pId);
                scheduleCloudBackup();
            } catch (Exception e) { errorMessage.postValue("Failed to sync: " + e.getMessage()); }
        });
    }

    public void removeTrackFromPlaylist(long pId, long tId) {
        executor.execute(() -> {
            try {
                playlistDao.removeTrackFromPlaylist(pId, tId);
                playlistDao.updatePositionsAfterRemoval(pId, tId);
                updatePlaylistMetadata(pId);
                scheduleCloudBackup();
            } catch (Exception e) { errorMessage.postValue("Failed to remove: " + e.getMessage()); }
        });
    }

    private void updatePlaylistMetadata(long pId) {
        try {
            PlaylistEntity p = playlistDao.getPlaylistByIdSync(pId);
            if (p != null) {
                p.setTrackCount(playlistDao.getPlaylistTrackCountSync(pId));
                p.setUpdatedAt(System.currentTimeMillis());
                playlistDao.updatePlaylist(p);
            }
        } catch (Exception ignored) {}
    }

    public LiveData<List<PlaylistEntity>> getAllPlaylists() { return allPlaylists; }
    public LiveData<List<PlaylistWithArt>> getAllPlaylistsWithArt() { return allPlaylistsWithArt; }
    public LiveData<Boolean> getIsLoading() { return isLoading; }
    public LiveData<String> getErrorMessage() { return errorMessage; }

    public LiveData<List<TrackEntity>> getPlaylistTracks(long pId) {
        if (currentPlaylistTracks == null || currentPlaylistId != pId) {
            currentPlaylistId = pId;
            currentPlaylistTracks = playlistDao.getTracksInPlaylist(pId);
        }
        return currentPlaylistTracks;
    }

    public LiveData<PlaylistEntity> getPlaylistById(long pId) { return playlistDao.getPlaylistById(pId); }
    public LiveData<List<TrackEntity>> getTracksInPlaylist(long pId) { return getPlaylistTracks(pId); }
    public void loadPlaylistTracks(long pId) { getPlaylistTracks(pId); }

    public LiveData<List<DeletedPlaylistEntity>> getAllDeletedPlaylists() { return deletedPlaylistDao.getAllDeletedPlaylists(); }
    public void restorePlaylistFromTrash(DeletedPlaylistEntity d) {
        executor.execute(() -> {
            try {
                PlaylistEntity p = new PlaylistEntity(d.getName(), "");
                p.setCreatedAt(d.getCreatedAt());
                playlistDao.insertPlaylist(p);
                deletedPlaylistDao.permanentlyDeletePlaylist(d);
                scheduleCloudBackup();
            } catch (Exception e) { errorMessage.postValue("Failed to restore: " + e.getMessage()); }
        });
    }

    public void permanentlyDeletePlaylist(DeletedPlaylistEntity d) {
        executor.execute(() -> {
            try { deletedPlaylistDao.permanentlyDeletePlaylist(d); scheduleCloudBackup(); }
            catch (Exception e) { errorMessage.postValue("Failed to delete: " + e.getMessage()); }
        });
    }

    public void clearTrashBin() {
        executor.execute(() -> {
            try { deletedPlaylistDao.clearTrashBin(); scheduleCloudBackup(); }
            catch (Exception e) { errorMessage.postValue("Failed to clear: " + e.getMessage()); }
        });
    }

    private void scheduleCloudBackup() {
        try {
            PlaylistCloudSync.backupIfLoggedIn(getApplication());
        } catch (Exception ignored) {}
    }
}

