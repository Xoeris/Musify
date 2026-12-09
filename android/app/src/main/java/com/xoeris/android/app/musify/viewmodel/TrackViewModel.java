package com.xoeris.android.app.musify.viewmodel;

import android.app.Application;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;
import com.xoeris.android.app.musify.utils.LanguageHelper;
import com.xoeris.android.app.musify.fragment.SettingsFragment;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import xime.media.dao.TrackDao;
import xime.media.database.MusicDatabase;
import xime.media.entity.TrackEntity;
import xime.media.music.manager.AdvancedMusicCacheManager;
import xime.media.metadata.manager.MetadataManager;

/* TrackViewModel restoration. */
public class TrackViewModel extends AndroidViewModel {
    private static final String TAG = "TrackViewModel";
    private static final long SCAN_DEBOUNCE_MS = 2500;
    
    private final AdvancedMusicCacheManager advancedCacheManager;
    private final MutableLiveData<List<TrackEntity>> allTracks = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<List<TrackEntity>> filteredTracks = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<Boolean> isLoading = new MutableLiveData<>(false);
    private final MutableLiveData<String> errorMessage = new MutableLiveData<>();
    private final MutableLiveData<Integer> trackCount = new MutableLiveData<>(0);
    
    private final MusicDatabase database;
    private final TrackDao trackDao;
    private final xesc.ai.nlp.LanguageNLP languageNLP;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final ExecutorService scanExecutor = Executors.newSingleThreadExecutor();
    private final MetadataManager metadataManager;
    
    private String currentSearchQuery = "";
    private String currentSortOrder = "title";
    private boolean isAscending = true;
    private final AtomicBoolean isScanning = new AtomicBoolean(false);
    private Future<?> currentScanTask;
    private ContentObserver mediaStoreObserver;
    private final Handler observerHandler = new Handler(Looper.getMainLooper());
    /** Set in onCleared: a scan posted to observerHandler before then must not reach the shut-down executors. */
    private volatile boolean cleared = false;
    /** Room returns a new LiveData on every getAllTracks() call, so keep the one observed to remove it again. */
    private final LiveData<List<TrackEntity>> dbTracksSource;

    private volatile List<TrackEntity> rawDbTracks = new ArrayList<>();
    private final Runnable debouncedScanRunnable = () -> scanDeviceForMusic(false);
    private final Observer<List<TrackEntity>> dbObserver = tracks -> {
        if (tracks != null) {
            rawDbTracks = new ArrayList<>(tracks);
            List<TrackEntity> eligible = filterByDuration(rawDbTracks);
            allTracks.postValue(eligible);
            applyFilter(eligible);
        }
    };

    private List<TrackEntity> filterByDuration(List<TrackEntity> input) {
        if (input == null) return new ArrayList<>();
        android.content.SharedPreferences sp = getApplication().getSharedPreferences("theme_prefs", android.content.Context.MODE_PRIVATE);
        boolean filterShort = sp.getBoolean(SettingsFragment.KEY_FILTER_SHORT_TRACKS, false);
        long minDurationMs = sp.getInt(SettingsFragment.KEY_MIN_TRACK_DURATION, 30) * 1000L;
        if (!filterShort || minDurationMs <= 0) {
            return new ArrayList<>(input);
        }
        List<TrackEntity> out = new ArrayList<>();
        for (TrackEntity t : input) {
            if (t != null && t.getDuration() >= minDurationMs) {
                out.add(t);
            }
        }
        return out;
    }

    public TrackViewModel(Application application) {
        super(application);
        this.database = MusicDatabase.getDatabase(application);
        this.trackDao = this.database.trackDao();
        this.metadataManager = MetadataManager.getInstance(application);
        this.advancedCacheManager = new AdvancedMusicCacheManager(application);
        this.languageNLP = new xesc.ai.nlp.LanguageNLP(application);
        
        this.dbTracksSource = this.trackDao.getAllTracks();
        this.dbTracksSource.observeForever(this.dbObserver);
        registerMediaStoreObserver();
        loadInitialTracks();
    }

    private void registerMediaStoreObserver() {
        if (this.mediaStoreObserver != null) return;
        this.mediaStoreObserver = new ContentObserver(this.observerHandler) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                observerHandler.removeCallbacks(debouncedScanRunnable);
                observerHandler.postDelayed(debouncedScanRunnable, SCAN_DEBOUNCE_MS);
            }
        };
        try {
            getApplication().getContentResolver().registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, this.mediaStoreObserver);
        } catch (Exception e) {
            Log.e(TAG, "Observer registration failed", e);
        }
    }

    private void loadInitialTracks() {
        this.isLoading.postValue(true);
        this.executor.execute(() -> {
            List<TrackEntity> tracks = this.trackDao.getAllTracksSync();
            this.rawDbTracks = tracks != null ? new ArrayList<>(tracks) : new ArrayList<>();
            List<TrackEntity> eligible = filterByDuration(this.rawDbTracks);
            this.allTracks.postValue(eligible);
            applyFilter(eligible);
            this.isLoading.postValue(false);
            if (tracks == null || tracks.isEmpty()) scanDeviceForMusic(true);
            else healMissingLanguages();
        });
    }

    /** One-shot backfill for rows written without a language (scanner, restore, import). */
    private void healMissingLanguages() {
        try {
            android.content.SharedPreferences prefs = getApplication().getSharedPreferences("theme_prefs", android.content.Context.MODE_PRIVATE);
            if (prefs != null && prefs.getBoolean("auto_detect_language", true)) {
                runAutoDetectLanguage();
            }
        } catch (Exception e) {
            Log.w(TAG, "Language heal failed", e);
        }
    }

    public void scanDeviceForMusic() { scanDeviceForMusic(true); }

    public void scanDeviceForMusic(boolean showLoading) {
        // A scan can still be asked for after onCleared (a debounced MediaStore change, a rescan after a
        // tag edit, a screen holding on to this ViewModel). The executor is shut down by then.
        if (this.cleared || this.scanExecutor.isShutdown()) return;
        if (!this.isScanning.compareAndSet(false, true)) return;
        if (showLoading) this.isLoading.postValue(true);

        if (this.currentScanTask != null) this.currentScanTask.cancel(true);
        Runnable scan = () -> {
            try {
                Log.d(TAG, "Starting music scan...");
                List<TrackEntity> scanned = scanMusicFiles();
                Log.d(TAG, "Scanned " + scanned.size() + " tracks from MediaStore");
                
                if (!Thread.currentThread().isInterrupted()) {
                    android.content.SharedPreferences prefs = getApplication().getSharedPreferences("theme_prefs", android.content.Context.MODE_PRIVATE);
                    if (prefs.getBoolean("auto_detect_language", true)) {
                        for (TrackEntity t : scanned) {
                            if (t.getLanguage() == null || t.getLanguage().trim().isEmpty() || t.getLanguage().equalsIgnoreCase("Unknown")) {
                                t.setLanguage(detectLanguageFromText(t.getTitle(), t.getArtist()));
                            }
                        }
                    }
                    // Reconcile scanned tracks: upsert, re-link playlists by Title + Artist for replaced files, auto-readd from manifest, and prune dead IDs.
                    xime.media.music.service.PlaylistTrackReconciler.reconcile(getApplication(), this.database, scanned);
                }
            } catch (Exception e) {
                Log.e(TAG, "Scan error", e);
                this.errorMessage.postValue("Scan failed: " + e.getMessage());
            } finally {
                this.isScanning.set(false);
                if (showLoading) this.isLoading.postValue(false);
                Log.d(TAG, "Music scan completed");
            }
        };
        try {
            this.currentScanTask = this.scanExecutor.submit(scan);
        } catch (RejectedExecutionException e) {
            // onCleared shut the executor down between the check above and now.
            this.isScanning.set(false);
            if (showLoading) this.isLoading.postValue(false);
        }
    }

    private List<TrackEntity> scanMusicFiles() {
        List<TrackEntity> scanned = new ArrayList<>();
        // Be more inclusive
        String selection = MediaStore.Audio.Media.IS_MUSIC + " != 0 OR " + 
                          MediaStore.Audio.Media.IS_PODCAST + " != 0";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selection += " OR " + MediaStore.Audio.Media.IS_AUDIOBOOK + " != 0";
        }
        selection = "(" + selection + ")";

        List<String> selectionArgs = new ArrayList<>();
        
        String scanDir = SettingsFragment.getScanDirectory(getApplication());
        Log.d(TAG, "Scanning directory: " + scanDir);
        
        // Handle common variations of root path to avoid unnecessary LIKE filters
        String rootPath = Environment.getExternalStorageDirectory().getAbsolutePath();
        if (scanDir != null && !scanDir.isEmpty() && 
            !scanDir.equals(rootPath) &&
            !scanDir.equals("/storage/emulated/0") &&
            !scanDir.equals("/storage/emulated/0/")) {
            
            // Ensure trailing slash for proper prefix matching in LIKE clause
            String prefix = scanDir.endsWith("/") ? scanDir : scanDir + "/";
            selection += " AND " + MediaStore.Audio.Media.DATA + " LIKE ?";
            selectionArgs.add(prefix + "%");
            Log.d(TAG, "Applied directory filter: " + prefix);
        }
        
        android.content.SharedPreferences sp = getApplication().getSharedPreferences("theme_prefs", android.content.Context.MODE_PRIVATE);
        boolean filterShort = sp.getBoolean(SettingsFragment.KEY_FILTER_SHORT_TRACKS, false);
        long minDurationMs = sp.getInt(SettingsFragment.KEY_MIN_TRACK_DURATION, 30) * 1000L;
        if (filterShort && minDurationMs > 0) {
            selection += " AND " + MediaStore.Audio.Media.DURATION + " >= ?";
            selectionArgs.add(String.valueOf(minDurationMs));
        }

        String[] projection = {
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.SIZE
        };

        try (Cursor cursor = getApplication().getContentResolver().query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs.isEmpty() ? null : selectionArgs.toArray(new String[0]),
                MediaStore.Audio.Media.DATE_ADDED + " DESC")) {
            
            if (cursor != null && cursor.moveToFirst()) {
                int idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
                int titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE);
                int artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST);
                int albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM);
                int dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA);
                int durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);
                int albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID);
                int dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED);
                int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE);

                do {
                    String path = cursor.getString(dataCol);
                    if (path == null) continue;

                    TrackEntity t = new TrackEntity();
                    t.setId(cursor.getLong(idCol));
                    t.setTitle(cursor.getString(titleCol));
                    t.setArtist(cursor.getString(artistCol));
                    t.setAlbum(cursor.getString(albumCol));
                    t.setPath(path);
                    t.setDuration(cursor.getLong(durCol));
                    t.setAlbumArt(getAlbumArtUri(cursor.getLong(albumIdCol)));
                    t.setDateAdded(cursor.getLong(dateCol));
                    t.setSize(cursor.getLong(sizeCol));

                    // Prefer actual embedded file tags over potentially stale MediaStore title/artist/album
                    try (android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever()) {
                        mmr.setDataSource(path);
                        String ft = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE);
                        if (ft != null && !ft.trim().isEmpty()) t.setTitle(ft.trim());
                        String fa = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST);
                        if (fa != null && !fa.trim().isEmpty()) t.setArtist(fa.trim());
                        String fal = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM);
                        if (fal != null && !fal.trim().isEmpty()) t.setAlbum(fal.trim());
                    } catch (Throwable ignored) { }

                    scanned.add(t);
                } while (cursor.moveToNext());
            }
        } catch (Exception e) {
            Log.e(TAG, "ContentResolver query failed", e);
        }
        return scanned;
    }

    private String getAlbumArtUri(long albumId) {
        return Uri.parse("content://media/external/audio/albumart").buildUpon().appendPath(String.valueOf(albumId)).build().toString();
    }

    public void searchTracks(String query) {
        this.currentSearchQuery = query != null ? query.trim() : "";
        applyFilter();
    }

    public void setSortOrder(String order) {
        if (order != null && order.equals(this.currentSortOrder)) {
            // Toggle direction if same sort order clicked
            this.isAscending = !this.isAscending;
        }
        this.currentSortOrder = order != null ? order : "title";
        applyFilter();
    }

    public void setSortOrder(String order, boolean ascending) {
        this.currentSortOrder = order != null ? order : "title";
        this.isAscending = ascending;
        applyFilter();
    }

    public String getSortOrder() {
        return currentSortOrder;
    }

    public boolean isAscending() {
        return isAscending;
    }

    public void setAscending(boolean ascending) {
        if (this.isAscending != ascending) {
            this.isAscending = ascending;
            applyFilter();
        }
    }

    private void applyFilter() {
        applyFilter(null);
    }

    private void applyFilter(List<TrackEntity> prefiltered) {
        if (this.executor.isShutdown()) return;
        
        try {
            this.executor.execute(() -> {
                List<TrackEntity> all = prefiltered != null ? prefiltered : filterByDuration(this.rawDbTracks);
                if (prefiltered == null) {
                    this.allTracks.postValue(all);
                }

                String query = this.currentSearchQuery.toLowerCase();
                List<TrackEntity> filtered = new ArrayList<>();
                for (TrackEntity t : all) {
                    if (query.isEmpty() || (t.getTitle() != null && t.getTitle().toLowerCase().contains(query)) ||
                        (t.getArtist() != null && t.getArtist().toLowerCase().contains(query))) {
                        filtered.add(t);
                    }
                }
                sortTracks(filtered);
                this.filteredTracks.postValue(filtered);
                this.trackCount.postValue(filtered.size());
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // Context is already shutting down
        }
    }

    private void sortTracks(List<TrackEntity> tracks) {
        Comparator<TrackEntity> comp;
        switch (currentSortOrder) {
            case "artist":
                comp = (t1, t2) -> {
                    String a1 = t1.getArtist();
                    String a2 = t2.getArtist();
                    if (a1 == null && a2 == null) return 0;
                    if (a1 == null) return 1;
                    if (a2 == null) return -1;
                    int res = a1.compareToIgnoreCase(a2);
                    return isAscending ? res : -res;
                };
                break;
            case "date_added":
                comp = (t1, t2) -> {
                    // For date_added: default descending is newest first, ascending is oldest first
                    int res = Long.compare(t2.getDateAdded(), t1.getDateAdded());
                    return isAscending ? -res : res;
                };
                break;
            default:
                comp = (t1, t2) -> {
                    String title1 = t1.getTitle();
                    String title2 = t2.getTitle();
                    if (title1 == null && title2 == null) return 0;
                    if (title1 == null) return 1;
                    if (title2 == null) return -1;
                    int res = title1.compareToIgnoreCase(title2);
                    return isAscending ? res : -res;
                };
                break;
        }
        tracks.sort(comp);
    }

    public void updateTrackMetadata(TrackEntity track, xime.media.MetadataEditor editor, Uri artUri) {
        updateTrackMetadata(track, editor, artUri, false, null);
    }

    public void updateTrackMetadata(
            TrackEntity track,
            xime.media.MetadataEditor editor,
            Uri artUri,
            boolean removeCover,
            java.util.function.Consumer<com.xoeris.android.app.musify.metadata.AudioFileTagWriter.WriteResult> callback
    ) {
        this.executor.execute(() -> {
            android.app.Application app = getApplication();
            com.xoeris.android.app.musify.metadata.AudioFileTagWriter.WriteResult writeResult =
                    com.xoeris.android.app.musify.metadata.AudioFileTagWriter.writeTagsToFile(
                            app, track.getPath(), editor, artUri, removeCover);

            if (removeCover) {
                track.setTrackArt(null);
                track.setAlbumArt(null);
            } else if (writeResult.cachedCoverPath != null) {
                track.setTrackArt(writeResult.cachedCoverPath);
            } else if (artUri != null) {
                track.setTrackArt(artUri.toString());
            }

            if (writeResult.newFileSize > 0) {
                track.setSize(writeResult.newFileSize);
            }
            if (editor.getLanguage() != null && !editor.getLanguage().trim().isEmpty()) {
                track.setLanguage(editor.getLanguage().trim());
            }

            this.metadataManager.commitEditorChanges(track, editor);
            xime.system.optimization.zenith.CoreZenith.invalidate(track.getId());
            this.trackDao.updateTrack(track);
            this.advancedCacheManager.updateTrackAsync(track, null);

            // Clear Glide artwork caches so edited covers render immediately everywhere
            try {
                com.bumptech.glide.Glide.get(app).clearDiskCache();
                observerHandler.post(() -> {
                    try { com.bumptech.glide.Glide.get(app).clearMemory(); } catch (Throwable ignored) {}
                });
            } catch (Throwable ignored) {}

            // Trigger MediaStore rescan & library resync after file overwrite
            if (track.getPath() != null && !track.getPath().isEmpty()) {
                android.media.MediaScannerConnection.scanFile(
                        app,
                        new String[]{track.getPath()},
                        null,
                        (scannedPath, scannedUri) -> {
                            observerHandler.removeCallbacks(debouncedScanRunnable);
                            observerHandler.postDelayed(() -> scanDeviceForMusic(false), 350L);
                        }
                );
            }

            applyFilter();

            if (callback != null) {
                observerHandler.post(() -> callback.accept(writeResult));
            }
        });
    }

    public void updateTrackLanguage(TrackEntity track, String language) {
        LanguageHelper.saveLanguage(getApplication(), language);
        this.executor.execute(() -> {
            track.setLanguage(language);
            this.trackDao.updateTrack(track);
            applyFilter();
        });
    }

    public void updateTracksLanguage(List<TrackEntity> tracks, String language) {
        LanguageHelper.saveLanguage(getApplication(), language);
        this.executor.execute(() -> {
            for (TrackEntity track : tracks) {
                track.setLanguage(language);
            }
            this.trackDao.updateTracks(tracks);
            applyFilter();
        });
    }

    /**
     * Works out the language of every song again.
     *
     * <p>The language of a song is worked out when the library is scanned, and
     * a scan leaves the songs that already have a language alone. That is
     * right most of the time, but it also means a song that was worked out
     * wrongly keeps its wrong language for ever. This goes through the whole
     * library again, and the songs that come out with a different language
     * are changed.
     *
     * <p>The title and the artist are used together, and the web is asked
     * first for the songs it knows, the same way the scan does it.
     */
    public void reDetectLanguages() {
        this.executor.execute(() -> {
            final List<TrackEntity> tracks = this.trackDao.getAllTracksSync();
            if (tracks == null || tracks.isEmpty()) return;

            final java.util.Set<String> languages = new java.util.HashSet<>();
            boolean changed = false;
            for (TrackEntity track : tracks) {
                final String title = track.getTitle();
                if (title == null || title.trim().isEmpty()) continue;
                final String detected = detectLanguage(title, track.getArtist());
                if (detected == null || detected.trim().isEmpty()) continue;
                languages.add(detected);
                if (!detected.equals(track.getLanguage())) {
                    track.setLanguage(detected);
                    changed = true;
                }
            }
            if (changed) {
                this.trackDao.updateTracks(tracks);
                for (String language : languages) {
                    LanguageHelper.saveLanguage(getApplication(), language);
                }
                applyFilter();
            }
        });
    }

    /**
     * The language of a song, from the web when it is known and from the
     * title and the artist when it is not.
     */
    private String detectLanguage(String title, String artist) {
        try {
            final String fromWeb = com.xoeris.android.app.musify.utils.WebLanguageResolver
                    .resolve(title, artist);
            if (fromWeb != null && !fromWeb.trim().isEmpty()) return fromWeb.trim();

            final StringBuilder text = new StringBuilder(title == null ? "" : title.trim());
            if (artist != null && !artist.trim().isEmpty()) {
                text.append(' ').append(artist.trim());
            }
            final String detected = languageNLP.detect(text.toString());
            return (detected != null && !detected.trim().isEmpty()) ? detected : "English";
        } catch (Exception e) {
            return "English";
        }
    }

    public void refreshTracks() { scanDeviceForMusic(true); }

    public void runAutoDetectLanguage() {
        this.executor.execute(() -> {
            List<TrackEntity> tracks = this.trackDao.getAllTracksSync();
            if (tracks == null) return;
            boolean updatedAny = false;
            for (TrackEntity track : tracks) {
                String title = track.getTitle();
                if (title == null || title.trim().isEmpty()) continue;
                String detected = detectLanguageFromText(title, track.getArtist());
                String currentLang = track.getLanguage();
                if (currentLang == null || currentLang.trim().isEmpty() || currentLang.equalsIgnoreCase("Unknown")) {
                    track.setLanguage(detected);
                    this.trackDao.updateTrack(track);
                    LanguageHelper.saveLanguage(getApplication(), detected);
                    updatedAny = true;
                }
            }
            if (updatedAny) {
                applyFilter();
            }
        });
    }

    /**
     * The language of a song from its title and its artist.
     *
     * <p>Both are used together. The artist is as much a part of a title as
     * far as a listener is concerned, and on its own a title is often too
     * short to tell one language from another: "Viva La Vida" is two words
     * that Spanish uses all the time, and the English words around it are
     * what give it away.
     */
    private String detectLanguageFromText(String title, String artist) {
        final StringBuilder text = new StringBuilder(title == null ? "" : title.trim());
        if (artist != null && !artist.trim().isEmpty()) {
            text.append(' ').append(artist.trim());
        }
        return languageNLP.detect(text.toString());
    }
    public void refreshFilteredTracks() { applyFilter(); }
    
    public LiveData<List<TrackEntity>> getAllTracks() { return this.allTracks; }
    public LiveData<List<TrackEntity>> getFilteredTracks() { return this.filteredTracks; }
    public LiveData<Boolean> getIsLoading() { return this.isLoading; }
    public LiveData<String> getErrorMessage() { return this.errorMessage; }
    public LiveData<Integer> getTrackCount() { return this.trackCount; }
    public LiveData<List<String>> getDistinctLanguages() { return this.trackDao.getDistinctLanguages(); }

    @Override
    protected void onCleared() {
        super.onCleared();
        this.cleared = true;
        // Drop the debounced scan and any other post still waiting on this ViewModel's handler: run after
        // the shutdown below they threw RejectedExecutionException on the main thread and killed the app.
        this.observerHandler.removeCallbacksAndMessages(null);
        this.dbTracksSource.removeObserver(this.dbObserver);
        if (this.mediaStoreObserver != null) getApplication().getContentResolver().unregisterContentObserver(this.mediaStoreObserver);
        this.executor.shutdown();
        this.scanExecutor.shutdown();
        this.advancedCacheManager.shutdown();
    }
}

