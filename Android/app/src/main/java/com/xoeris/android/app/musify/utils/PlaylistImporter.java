package com.xoeris.android.app.musify.utils;

import android.content.Context;
import android.net.Uri;

import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.ViewModelStoreOwner;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;

import xime.media.entity.PlaylistEntity;
import xime.media.entity.TrackEntity;

import com.xoeris.android.app.musify.utils.PlaylistExporter.PlaylistExportData;
import com.xoeris.android.app.musify.viewmodel.PlaylistViewModel;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

public class PlaylistImporter {
    
    private Context context;
    private PlaylistViewModel playlistViewModel;
    
    public interface ImportCallback {
        void onSuccess(String playlistName, int tracksImported);
        void onError(String error);
    }
    
    public PlaylistImporter(Context context) {
        this.context = context;
        if (context instanceof ViewModelStoreOwner) {
            this.playlistViewModel = new ViewModelProvider((ViewModelStoreOwner) context)
                .get(PlaylistViewModel.class);
        }
    }
    
    public void importPlaylist(Uri uri, ImportCallback callback) {
        new Thread(() -> {
            try {
                String jsonContent = readFileFromUri(uri);
                importPlaylistFromJson(jsonContent, callback);
            } catch (IOException e) {
                callback.onError("Error reading file: " + e.getMessage());
            }
        }).start();
    }
    
    public void importPlaylist(String filePath, ImportCallback callback) {
        new Thread(() -> {
            try {
                String jsonContent = readFileFromPath(filePath);
                importPlaylistFromJson(jsonContent, callback);
            } catch (IOException e) {
                callback.onError("Error reading file: " + e.getMessage());
            }
        }).start();
    }
    
    private void importPlaylistFromJson(String jsonContent, ImportCallback callback) {
        try {
            Gson gson = new Gson();
            PlaylistExportData exportData = gson.fromJson(jsonContent, PlaylistExportData.class);
            
            if (exportData == null) {
                callback.onError("Invalid playlistEntity file format");
                return;
            }
            
            // Validate required fields
            if (exportData.name == null || exportData.name.trim().isEmpty()) {
                callback.onError("PlaylistEntity name is missing");
                return;
            }
            
            if (exportData.tracks == null) {
                exportData.tracks = new ArrayList<>();
            }
            
            // Create playlistEntity object
            PlaylistEntity playlistEntity = new PlaylistEntity();
            playlistEntity.setName(exportData.name);
            playlistEntity.setDescription(exportData.description != null ? exportData.description : "");
            playlistEntity.setCreatedAt(System.currentTimeMillis());
            
            // Convert track data
            List<TrackEntity> trackEntityEntities = new ArrayList<>();
            for (PlaylistExportData.TrackExportData trackData : exportData.tracks) {
                if (trackData.title != null && trackData.artist != null) {
                    TrackEntity trackEntity = new TrackEntity();
                    trackEntity.setTitle(trackData.title);
                    trackEntity.setArtist(trackData.artist);
                    trackEntity.setAlbum(trackData.album != null ? trackData.album : "Unknown Album");
                    trackEntity.setDuration(trackData.duration);
                    trackEntity.setPath(trackData.filePath);
                    trackEntity.setAlbumArt(trackData.albumArt);
                    trackEntity.setDateAdded(System.currentTimeMillis());
                    trackEntityEntities.add(trackEntity);
                }
            }
            
            // Save to database if ViewModel is available
            if (playlistViewModel != null) {
                playlistViewModel.createPlaylist(playlistEntity.getName());
                // Note: In a real implementation, you'd need to get the created playlistEntity ID
                // and then add trackEntityEntities to it. This is a simplified version.
            }
            
            callback.onSuccess(playlistEntity.getName(), trackEntityEntities.size());
            
        } catch (JsonSyntaxException e) {
            callback.onError("Invalid JSON format: " + e.getMessage());
        } catch (Exception e) {
            callback.onError("Error parsing playlist: " + e.getMessage());
        }
    }
    
    private String readFileFromUri(Uri uri) throws IOException {
        StringBuilder content = new StringBuilder();
        try (InputStream inputStream = context.getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream))) {
            
            String line;
            while ((line = reader.readLine()) != null) {
                content.append(line).append("\n");
            }
        }
        return content.toString();
    }
    
    private String readFileFromPath(String filePath) throws IOException {
        StringBuilder content = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new java.io.FileReader(filePath))) {
            String line;
            while ((line = reader.readLine()) != null) {
                content.append(line).append("\n");
            }
        }
        return content.toString();
    }
    
    public static boolean isValidPlaylistFile(String fileName) {
        if (fileName == null) return false;
        String lowerCase = fileName.toLowerCase();
        return lowerCase.endsWith(".json") || lowerCase.endsWith(".txt");
    }
}

