package com.xoeris.android.app.musify.utils;

import android.content.Context;
import android.net.Uri;
import android.util.Log;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.annotations.SerializedName;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import xime.media.dao.PlaylistDao;
import xime.media.dao.TrackDao;
import xime.media.database.MusicDatabase;
import xime.media.entity.PlaylistEntity;
import xime.media.entity.PlaylistTrackEntity;
import xime.media.entity.TrackEntity;

import com.xoeris.android.app.musify.cloud.PlaylistCloudSync;

/* AsyncPlaylistImporter restoration. */
public class AsyncPlaylistImporter {
    private static final String TAG = "AsyncPlaylistImporter";
    private static final ExecutorService ioExecutor = Executors.newCachedThreadPool();

    public static class ImportResult {
        public final boolean success;
        public final String message;
        public final String playlistName;
        public final int tracksImported;

        public ImportResult(boolean success, String message, String playlistName, int tracksImported) {
            this.success = success;
            this.message = message;
            this.playlistName = playlistName;
            this.tracksImported = tracksImported;
        }
    }

    private static class UniversalTrack {
        @SerializedName(value = "title") public String title;
        @SerializedName(value = "artist") public String artist;
        @SerializedName(value = "album") public String album;
        @SerializedName(value = "path", alternate = {"filePath"}) public String path;
        @SerializedName(value = "duration") public long duration;
    }

    private static class UniversalPlaylist {
        @SerializedName(value = "name", alternate = {"playlistName"}) public String name;
        @SerializedName(value = "description", alternate = {"playlistDescription"}) public String description;
        @SerializedName(value = "tracks", alternate = {"trackEntityEntities"}) public List<UniversalTrack> tracks;
    }

    private static class UniversalLibrary {
        @SerializedName(value = "playlists") public List<UniversalPlaylist> playlists;
    }

    public static CompletableFuture<ImportResult> importPlaylistAsync(final Context context, final Uri uri) {
        final Context appContext = context.getApplicationContext();
        return CompletableFuture.supplyAsync(() -> {
            try {
                String json = readFileFromUri(appContext, uri);
                ImportResult result = importPlaylistFromJson(appContext, json);
                if (result != null && result.success) {
                    try {
                        PlaylistCloudSync.backupIfLoggedIn(appContext);
                    } catch (Exception ignored) {}
                }
                return result;
            } catch (Exception e) {
                Log.e(TAG, "Import failed", e);
                return new ImportResult(false, "Import failed: " + e.getMessage(), null, 0);
            }
        }, ioExecutor);
    }

    private static ImportResult importPlaylistFromJson(Context context, String json) {
        try {
            Gson gson = new Gson();
            JsonObject root = gson.fromJson(json, JsonObject.class);
            if (root == null) return new ImportResult(false, "Empty file", null, 0);

            MusicDatabase db = MusicDatabase.getDatabase(context);
            PlaylistDao playlistDao = db.playlistDao();
            TrackDao trackDao = db.trackDao();

            // Build a track map for faster matching
            Map<String, TrackEntity> pathMap = new HashMap<>();
            Map<String, TrackEntity> metadataMap = new HashMap<>();
            List<TrackEntity> allTracks = trackDao.getAllTracksSync();
            for (TrackEntity t : allTracks) {
                if (t.getPath() != null) pathMap.put(t.getPath(), t);
                String key = createMetadataKey(t.getTitle(), t.getArtist());
                if (key != null) metadataMap.put(key, t);
            }

            if (root.has("playlists")) {
                UniversalLibrary library = gson.fromJson(root, UniversalLibrary.class);
                int totalTracks = 0;
                int playlistsCount = 0;
                if (library.playlists != null) {
                    for (UniversalPlaylist up : library.playlists) {
                        if (up.name != null) {
                            totalTracks += importSinglePlaylist(playlistDao, up, pathMap, metadataMap, allTracks);
                            playlistsCount++;
                        }
                    }
                }
                return new ImportResult(true, "Imported " + playlistsCount + " playlists", "Library", totalTracks);
            } else {
                UniversalPlaylist up = gson.fromJson(root, UniversalPlaylist.class);
                if (up == null || up.name == null) return new ImportResult(false, "Invalid format: missing playlist name", null, 0);
                int imported = importSinglePlaylist(playlistDao, up, pathMap, metadataMap, allTracks);
                return new ImportResult(true, "Successfully imported '" + up.name + "'", up.name, imported);
            }
        } catch (Exception e) {
            Log.e(TAG, "Parse error during import", e);
            return new ImportResult(false, "Parse error: " + e.getMessage(), null, 0);
        }
    }

    private static int importSinglePlaylist(PlaylistDao dao, UniversalPlaylist up, Map<String, TrackEntity> pathMap, Map<String, TrackEntity> metadataMap, List<TrackEntity> allTracks) {
        PlaylistEntity p = new PlaylistEntity();
        p.setName(up.name);
        p.setDescription(up.description != null ? up.description : "Imported from .xmpx");
        p.setLanguage("English");
        p.setCreatedAt(System.currentTimeMillis());
        p.setUpdatedAt(System.currentTimeMillis());
        long pId = dao.insertPlaylist(p);

        List<PlaylistTrackEntity> ptList = new ArrayList<>();
        if (up.tracks != null) {
            for (UniversalTrack ut : up.tracks) {
                TrackEntity match = findMatch(ut, pathMap, metadataMap, allTracks);
                if (match != null) {
                    PlaylistTrackEntity pt = new PlaylistTrackEntity(pId, match.getId(), ptList.size());
                    pt.setAddedAt(System.currentTimeMillis());
                    ptList.add(pt);
                }
            }
        }

        if (!ptList.isEmpty()) {
            dao.insertPlaylistTracks(ptList);
            p.setId(pId);
            p.setTrackCount(ptList.size());
            dao.updatePlaylist(p);
        }
        return ptList.size();
    }

    private static TrackEntity findMatch(UniversalTrack ut, Map<String, TrackEntity> pathMap, Map<String, TrackEntity> metadataMap, List<TrackEntity> allTracks) {
        // Prefer Title + Artist (exact, then multi-artist / feat. variants) so replaced files still resolve cleanly.
        String key = createMetadataKey(ut.title, ut.artist);
        if (key != null) {
            TrackEntity byMeta = metadataMap.get(key);
            if (byMeta != null) return byMeta;
        }
        TrackEntity fuzzy = xime.media.music.service.PlaylistTrackReconciler.findBestMatch(ut.title, ut.artist, -1L, allTracks);
        if (fuzzy != null) return fuzzy;

        if (ut.path != null) {
            TrackEntity t = pathMap.get(ut.path);
            if (t != null) return t;
            
            // Try normalized path (common for cross-device or OS updates)
            String normalized = ut.path.replace("/sdcard/", "/storage/emulated/0/");
            t = pathMap.get(normalized);
            if (t != null) return t;
            
            normalized = ut.path.replace("/storage/emulated/0/", "/sdcard/");
            t = pathMap.get(normalized);
            if (t != null) return t;
        }
        
        return null;
    }

    private static String createMetadataKey(String title, String artist) {
        if (title == null || artist == null) return null;
        return (title.trim() + "|" + artist.trim()).toLowerCase();
    }

    private static String readFileFromUri(Context context, Uri uri) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (InputStream is = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(is))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append("\n");
            }
        }
        return sb.toString();
    }
}

