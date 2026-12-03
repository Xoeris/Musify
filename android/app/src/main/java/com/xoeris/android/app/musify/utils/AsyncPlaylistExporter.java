package com.xoeris.android.app.musify.utils;

import android.content.Context;
import android.os.Environment;
import android.util.Log;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import xime.media.entity.PlaylistEntity;
import xime.media.entity.TrackEntity;

/* AsyncPlaylistExporter restoration. */
public class AsyncPlaylistExporter {
    private static final String TAG = "AsyncPlaylistExporter";
    private static final ExecutorService ioExecutor = Executors.newCachedThreadPool();

    public enum ExportFormat {
        M3U, JSON, PLS, XMPX
    }

    public static class PlaylistExportData {
        public String playlistName;
        public String playlistDescription;
        public int trackCount;
        public long exportDate;
        public List<TrackEntity> trackEntityEntities;
    }

    public static class ExportResult {
        public final boolean success;
        public final String message;
        public final File exportedFile;

        public ExportResult(boolean success, String message, File exportedFile) {
            this.success = success;
            this.message = message;
            this.exportedFile = exportedFile;
        }
    }

    public static CompletableFuture<ExportResult> exportPlaylistAsync(Context context, final PlaylistEntity playlist, final List<TrackEntity> tracks, final ExportFormat format) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                File exportDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Music_Playlists");
                if (!exportDir.exists() && !exportDir.mkdirs()) return new ExportResult(false, "Failed to create export directory", null);
                
                String sanitizedName = playlist.getName().replaceAll("[^a-zA-Z0-9\\s]", "_");
                String fileName = "Playlist_" + sanitizedName + getFileExtension(format);
                File exportFile = new File(exportDir, fileName);
                
                switch (format) {
                    case M3U: return exportM3U(exportFile, playlist, tracks);
                    case JSON: return exportJSON(exportFile, playlist, tracks);
                    case PLS: return exportPLS(exportFile, playlist, tracks);
                    case XMPX: return exportXMPX(exportFile, playlist, tracks);
                    default: return new ExportResult(false, "Unsupported format", null);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error exporting playlist", e);
                return new ExportResult(false, "Export failed: " + e.getMessage(), null);
            }
        }, ioExecutor);
    }

    private static ExportResult exportM3U(File file, PlaylistEntity playlist, List<TrackEntity> tracks) {
        try (FileWriter writer = new FileWriter(file)) {
            writer.write("#EXTM3U\n#PLAYLIST:" + playlist.getName() + "\n");
            for (TrackEntity t : tracks) {
                writer.write("#EXTINF:" + (t.getDuration() / 1000) + "," + t.getArtist() + " - " + t.getTitle() + "\n" + t.getPath() + "\n");
            }
            return new ExportResult(true, "Exported to: " + file.getName(), file);
        } catch (IOException e) {
            return new ExportResult(false, "Failed to write M3U", null);
        }
    }

    private static ExportResult exportJSON(File file, PlaylistEntity playlist, List<TrackEntity> tracks) {
        try (FileWriter writer = new FileWriter(file)) {
            PlaylistExportData data = new PlaylistExportData();
            data.playlistName = playlist.getName();
            data.playlistDescription = playlist.getDescription();
            data.trackCount = tracks.size();
            data.exportDate = System.currentTimeMillis();
            data.trackEntityEntities = tracks;
            writer.write(new GsonBuilder().setPrettyPrinting().create().toJson(data));
            return new ExportResult(true, "Exported to: " + file.getName(), file);
        } catch (IOException e) {
            return new ExportResult(false, "Failed to write JSON", null);
        }
    }

    private static ExportResult exportPLS(File file, PlaylistEntity playlist, List<TrackEntity> tracks) {
        try (FileWriter writer = new FileWriter(file)) {
            writer.write("[playlist]\n");
            for (int i = 0; i < tracks.size(); i++) {
                TrackEntity t = tracks.get(i);
                int n = i + 1;
                writer.write("File" + n + "=" + t.getPath() + "\nTitle" + n + "=" + t.getArtist() + " - " + t.getTitle() + "\nLength" + n + "=" + (t.getDuration() / 1000) + "\n");
            }
            writer.write("NumberOfEntries=" + tracks.size() + "\nVersion=2\n");
            return new ExportResult(true, "Exported to: " + file.getName(), file);
        } catch (IOException e) {
            return new ExportResult(false, "Failed to write PLS", null);
        }
    }

    private static ExportResult exportXMPX(File file, PlaylistEntity playlist, List<TrackEntity> tracks) {
        return exportJSON(file, playlist, tracks); // Placeholder
    }

    private static String getFileExtension(ExportFormat format) {
        switch (format) {
            case M3U: return ".m3u";
            case JSON: return ".json";
            case PLS: return ".pls";
            case XMPX: return ".xmpx";
            default: return ".txt";
        }
    }

    public static void shutdown() {
        if (ioExecutor != null && !ioExecutor.isShutdown()) ioExecutor.shutdown();
    }
}

