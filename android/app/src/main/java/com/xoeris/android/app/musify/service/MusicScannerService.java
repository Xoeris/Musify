package com.xoeris.android.app.musify.service;

import android.content.Intent;
import android.util.Log;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.xoeris.android.app.musify.fragment.SettingsFragment;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import android.provider.MediaStore;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import xime.media.entity.TrackEntity;

/* MusicScannerService restoration. */
public class MusicScannerService extends xime.media.music.service.MusicScannerService {
    private static final String TAG = "MusicScannerService";
    private volatile xesc.ai.nlp.LanguageNLP languageNLP;

    @Override
    protected void initializeDirectories() {
        super.initializeDirectories();
        String chosenDir = SettingsFragment.getScanDirectory(this);
        File customDir = new File(chosenDir);
        if (customDir.exists() && customDir.isDirectory()) {
            this.musicDirectories.add(customDir.getAbsolutePath());
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        performScan();
        return super.onStartCommand(intent, flags, startId);
    }

    @Override
    protected void performScan() {
        this.executor.execute(() -> {
            try {
                Log.d(TAG, "Starting deep music scan...");
                List<TrackEntity> scanned = scanMusicFiles();
                Log.d(TAG, "Deep scan found " + scanned.size() + " tracks");

                // Upsert scanned tracks, re-link playlists by Title + Artist for replaced files, and remove dead IDs.
                xime.media.music.service.PlaylistTrackReconciler.reconcile(this, this.database, scanned);

                Intent intent = new Intent(xime.media.music.service.MusicScannerService.ACTION_MUSIC_UPDATED);
                intent.putExtra("silent_update", true);
                LocalBroadcastManager.getInstance(this).sendBroadcast(intent);
                Log.d(TAG, "Scan completed and broadcast sent");
            } catch (Exception e) {
                Log.e(TAG, "Scan error", e);
            }
        });
    }

    /**
     * Works out which language a track is in.
     *
     * <p>The song is looked up on the web first, because the song itself is
     * the only thing that knows for certain which language it is in. A title
     * on its own is a couple of words at best, and a couple of words is not
     * enough: "In Your Eyes" has an Italian word in it.
     *
     * <p>When the web does not know the song, the title and the artist are
     * used instead. The artist is as much a part of a title as far as a
     * listener is concerned, so both are used.
     */
    private String detectLanguage(String title, String artist) {
        try {
            android.content.SharedPreferences prefs = getSharedPreferences("theme_prefs", MODE_PRIVATE);
            if (prefs != null && !prefs.getBoolean("auto_detect_language", true)) return null;
            if (title == null || title.trim().isEmpty()) return "English";

            final String fromWeb = com.xoeris.android.app.musify.utils.WebLanguageResolver
                    .resolve(title, artist);
            if (fromWeb != null && !fromWeb.trim().isEmpty()) return fromWeb.trim();

            if (languageNLP == null) languageNLP = new xesc.ai.nlp.LanguageNLP(getApplicationContext());
            final StringBuilder text = new StringBuilder(title.trim());
            if (artist != null && !artist.trim().isEmpty()) {
                text.append(' ').append(artist.trim());
            }
            String detected = languageNLP.detect(text.toString());
            return (detected != null && !detected.trim().isEmpty()) ? detected : "English";
        } catch (Exception e) {
            return "English";
        }
    }

    private List<TrackEntity> scanMusicFiles() {
        List<TrackEntity> scanned = new ArrayList<>();
        String selection = MediaStore.Audio.Media.IS_MUSIC + " != 0 OR " + 
                          MediaStore.Audio.Media.IS_PODCAST + " != 0";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selection += " OR " + MediaStore.Audio.Media.IS_AUDIOBOOK + " != 0";
        }
        selection = "(" + selection + ")";
        
        List<String> selectionArgs = new ArrayList<>();
        String scanDir = SettingsFragment.getScanDirectory(this);
        String rootPath = Environment.getExternalStorageDirectory().getAbsolutePath();
        
        if (scanDir != null && !scanDir.isEmpty() && !scanDir.equals(rootPath) &&
            !scanDir.equals("/storage/emulated/0") && !scanDir.equals("/storage/emulated/0/")) {
            String prefix = scanDir.endsWith("/") ? scanDir : scanDir + "/";
            selection += " AND " + MediaStore.Audio.Media.DATA + " LIKE ?";
            selectionArgs.add(prefix + "%");
        }
        
        android.content.SharedPreferences sp = getSharedPreferences("theme_prefs", MODE_PRIVATE);
        boolean filterShort = sp.getBoolean(SettingsFragment.KEY_FILTER_SHORT_TRACKS, false);
        long minDurationMs = sp.getInt(SettingsFragment.KEY_MIN_TRACK_DURATION, 30) * 1000L;
        if (filterShort && minDurationMs > 0) {
            selection += " AND " + MediaStore.Audio.Media.DURATION + " >= ?";
            selectionArgs.add(String.valueOf(minDurationMs));
        }

        String[] projection = {"_id", "title", "artist", "album", "_data", "duration", "album_id", "date_added", "_size"};

        try (Cursor cursor = getContentResolver().query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection, selection, 
                selectionArgs.isEmpty() ? null : selectionArgs.toArray(new String[0]), 
                "date_added DESC")) {
            
            if (cursor != null && cursor.moveToFirst()) {
                do {
                    TrackEntity t = new TrackEntity();
                    t.setId(cursor.getLong(0));
                    t.setTitle(cursor.getString(1));
                    t.setArtist(cursor.getString(2));
                    t.setAlbum(cursor.getString(3));
                    t.setPath(cursor.getString(4));
                    t.setDuration(cursor.getLong(5));
                    t.setAlbumArt(Uri.parse("content://media/external/audio/albumart").buildUpon().appendPath(String.valueOf(cursor.getLong(6))).build().toString());
                    t.setDateAdded(cursor.getLong(7));
                    t.setSize(cursor.getLong(8));

                    // Read real embedded tags (title/artist/album/lyrics) from file so stale MediaStore cache never overrides actual tags
                    try (android.media.MediaMetadataRetriever retriever = new android.media.MediaMetadataRetriever()) {
                        retriever.setDataSource(t.getPath());
                        String fileTitle = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE);
                        if (fileTitle != null && !fileTitle.trim().isEmpty()) {
                            t.setTitle(fileTitle.trim());
                        }
                        String fileArtist = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST);
                        if (fileArtist != null && !fileArtist.trim().isEmpty()) {
                            t.setArtist(fileArtist.trim());
                        }
                        String fileAlbum = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM);
                        if (fileAlbum != null && !fileAlbum.trim().isEmpty()) {
                            t.setAlbum(fileAlbum.trim());
                        }
                        int[] keys = {34, 1000, 101, 102, 24, 3001, 13};
                        String lyrics = null;
                        for (int k : keys) {
                            try {
                                String val = retriever.extractMetadata(k);
                                if (val != null && val.length() > 5) {
                                    if (k == 13 && (val.equals(t.getArtist()) || val.equals(t.getAlbum()))) continue;
                                    lyrics = val;
                                    break;
                                }
                            } catch (Exception ignored) {}
                        }
                        t.setLyrics(lyrics);
                        if (lyrics != null) {
                            Log.d(TAG, "Found lyrics in metadata for: " + t.getTitle());
                        }
                    } catch (Exception e) {
                        Log.w(TAG, "Failed to extract metadata for " + t.getPath(), e);
                    }

                    scanned.add(t);
                } while (cursor.moveToNext());
            }
        }
        resolveLanguages(scanned);
        return scanned;
    }

    /**
     * Works out the language of every track that was scanned.
     *
     * <p>Looking a song up on the web is a network call, so they are done a
     * few at a time rather than one after the other. The scan runs in the
     * background, so the wait is not felt.
     */
    private void resolveLanguages(List<TrackEntity> tracks) {
        try {
            android.content.SharedPreferences prefs = getSharedPreferences("theme_prefs", MODE_PRIVATE);
            if (prefs != null && !prefs.getBoolean("auto_detect_language", true)) return;
        } catch (Exception ignored) {
            return;
        }
        if (tracks == null || tracks.isEmpty()) return;
        final java.util.concurrent.ExecutorService pool =
                java.util.concurrent.Executors.newFixedThreadPool(3);
        for (final TrackEntity t : tracks) {
            pool.execute(() -> t.setLanguage(detectLanguage(t.getTitle(), t.getArtist())));
        }
        pool.shutdown();
        try {
            pool.awaitTermination(10, java.util.concurrent.TimeUnit.MINUTES);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}

