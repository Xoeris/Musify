package com.xoeris.android.app.musify.utils;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import com.google.gson.GsonBuilder;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import xime.media.entity.PlaylistEntity;
import xime.media.entity.TrackEntity;

/* PlaylistExporter restoration. */
public class PlaylistExporter {
    private static final String EXPORT_DIRECTORY = "musify/Playlists";
    private static final String FILE_EXTENSION = ".xmpx";

    public static class PlaylistExportData {
        public String name, description, createdDate, exportedDate;
        public int trackCount;
        public List<TrackExportData> tracks;

        public static class TrackExportData {
            public String title, artist, album, filePath, albumArt;
            public long duration;
        }
    }

    public static class LibraryExportData {
        public String exportedDate;
        public List<PlaylistExportData> playlists;
    }

    public static void exportPlaylist(Context context, PlaylistEntity playlist, List<TrackEntity> tracks) {
        try {
            File exportDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), EXPORT_DIRECTORY);
            if (!exportDir.exists()) exportDir.mkdirs();
            
            PlaylistExportData data = createExportData(playlist, tracks);
            
            String json = new GsonBuilder().setPrettyPrinting().create().toJson(data);
            String fileName = sanitize(playlist.getName()) + "_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date()) + FILE_EXTENSION;
            File file = new File(exportDir, fileName);
            
            try (FileWriter writer = new FileWriter(file)) {
                writer.write(json);
                sharePlaylistFile(context, file, "Playlist: " + playlist.getName());
            }
        } catch (IOException e) {
            Toast.makeText(context, "Error exporting: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    public static void exportAllPlaylists(Context context, List<PlaylistExportData> playlistsData) {
        try {
            File exportDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), EXPORT_DIRECTORY);
            if (!exportDir.exists()) exportDir.mkdirs();

            LibraryExportData libraryData = new LibraryExportData();
            libraryData.exportedDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
            libraryData.playlists = playlistsData;

            String json = new GsonBuilder().setPrettyPrinting().create().toJson(libraryData);
            String fileName = "AllPlaylists_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date()) + FILE_EXTENSION;
            File file = new File(exportDir, fileName);

            try (FileWriter writer = new FileWriter(file)) {
                writer.write(json);
                sharePlaylistFile(context, file, "All Musify Playlists");
            }
        } catch (IOException e) {
            Toast.makeText(context, "Error exporting: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    public static PlaylistExportData createExportData(PlaylistEntity playlist, List<TrackEntity> tracks) {
        PlaylistExportData data = new PlaylistExportData();
        data.name = playlist.getName();
        data.description = playlist.getDescription();
        data.createdDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date(playlist.getCreatedAt()));
        data.exportedDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
        data.trackCount = tracks.size();
        data.tracks = new ArrayList<>();
        for (TrackEntity t : tracks) {
            PlaylistExportData.TrackExportData td = new PlaylistExportData.TrackExportData();
            td.title = t.getTitle(); td.artist = t.getArtist(); td.album = t.getAlbum();
            td.duration = t.getDuration(); td.filePath = t.getPath(); td.albumArt = t.getAlbumArt();
            data.tracks.add(td);
        }
        return data;
    }

    private static void sharePlaylistFile(Context context, File file, String subject) {
        try {
            Uri uri = FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", file);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.putExtra(Intent.EXTRA_SUBJECT, subject);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            context.startActivity(Intent.createChooser(intent, "Share .xmpx File"));
        } catch (Exception e) {
            Toast.makeText(context, "Error sharing: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private static String sanitize(String name) { return name.replaceAll("[^a-zA-Z0-9._-]", "_"); }
}

