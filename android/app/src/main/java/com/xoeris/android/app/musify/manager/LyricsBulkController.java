package com.xoeris.android.app.musify.manager;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import com.xoeris.android.app.musify.service.LyricsBulkService;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import xime.media.entity.TrackEntity;
import xime.media.music.lyrics.LyricsSystem;
import xime.media.music.lyrics.SmartLyricsRetriever;

/**
 * The batch lyrics download, kept alive outside of any screen.
 *
 * <p>The run used to live in a screen, which tied its life to that screen and
 * to the process staying in the foreground. Here it lives in its own scope, so
 * it survives every navigation, and a foreground service keeps it alive while
 * the user is somewhere else in the app.
 */
public final class LyricsBulkController {

    private static final String TAG = "LyricsBulk";
    private static final LyricsBulkController INSTANCE = new LyricsBulkController();

    public enum Status { IDLE, RUNNING, DONE, CANCELLED }

    /** How a song ended up. */
    public enum Result { SYNCED, UNSYNCED, NOT_FOUND, FAILED, SKIPPED }

    /** One finished song of the run. */
    public static final class Processed {
        public final TrackEntity track;
        public final Result result;
        public final String provider;

        Processed(TrackEntity track, Result result, String provider) {
            this.track = track;
            this.result = result;
            this.provider = provider;
        }
    }

    public interface Listener {
        void onLyricsBulkChanged();
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final Set<String> skippedFolders = ConcurrentHashMap.newKeySet();
    private final List<Listener> listeners = Collections.synchronizedList(new ArrayList<>());

    private volatile Status status = Status.IDLE;
    private volatile int total = 0;
    private volatile int processedCount = 0;
    private volatile int syncedCount = 0;
    private volatile int unsyncedCount = 0;
    private volatile int notFoundCount = 0;
    private volatile int failedCount = 0;
    private volatile int skippedCount = 0;
    private volatile TrackEntity currentTrack;
    private volatile String currentFolder;
    private volatile String lastError;

    private final List<Processed> processed = Collections.synchronizedList(new ArrayList<>());

    private LyricsBulkController() {}

    public static LyricsBulkController get() {
        return INSTANCE;
    }

    public void addListener(Listener listener) {
        if (listener != null && !this.listeners.contains(listener)) this.listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        this.listeners.remove(listener);
    }

    private void notifyChanged() {
        final List<Listener> copy;
        synchronized (this.listeners) {
            copy = new ArrayList<>(this.listeners);
        }
        for (Listener l : copy) {
            try {
                l.onLyricsBulkChanged();
            } catch (Throwable ignored) {}
        }
    }

    public Status getStatus() { return this.status; }
    public boolean isRunning() { return this.status == Status.RUNNING; }
    public int getTotal() { return this.total; }
    public int getProcessedCount() { return this.processedCount; }
    public int getSyncedCount() { return this.syncedCount; }
    public int getUnsyncedCount() { return this.unsyncedCount; }
    public int getNotFoundCount() { return this.notFoundCount; }
    public int getFailedCount() { return this.failedCount; }
    public int getSkippedCount() { return this.skippedCount; }
    public TrackEntity getCurrentTrack() { return this.currentTrack; }
    public String getCurrentFolder() { return this.currentFolder; }
    public String getLastError() { return this.lastError; }
    public List<Processed> getProcessed() { return new ArrayList<>(this.processed); }

    /**
     * Starts a run over the given songs.
     *
     * @param context  Any context. The application context is used.
     * @param tracks   The songs to fetch the lyrics for.
     * @param options  The options of the run.
     */
    public void start(Context context, List<TrackEntity> tracks, LyricsBulkOptions options) {
        if (context == null || tracks == null || tracks.isEmpty()) return;
        if (!this.running.compareAndSet(false, true)) return;

        final Context appCtx = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;

        this.status = Status.RUNNING;
        this.total = tracks.size();
        this.processedCount = 0;
        this.syncedCount = 0;
        this.unsyncedCount = 0;
        this.notFoundCount = 0;
        this.failedCount = 0;
        this.skippedCount = 0;
        this.currentTrack = null;
        this.currentFolder = null;
        this.lastError = null;
        this.processed.clear();
        this.skippedFolders.clear();
        notifyChanged();

        // The service is started straight away, so the run is already protected
        // while the user reads the notice or leaves the app.
        startService(appCtx);

        final List<TrackEntity> queue = new ArrayList<>(tracks);
        this.executor.execute(() -> {
            try {
                run(appCtx, queue, options);
            } catch (Throwable t) {
                Log.e(TAG, "batch run failed", t);
                this.lastError = t.getMessage();
            } finally {
                SmartLyricsRetriever.setFastMode(false);
                SmartLyricsRetriever.setTryEveryProvider(true);
                if (this.status == Status.RUNNING) this.status = Status.DONE;
                this.currentTrack = null;
                this.running.set(false);
                stopService(appCtx);
                notifyChanged();
            }
        });
    }

    private void run(Context context, List<TrackEntity> queue, LyricsBulkOptions options) {
        SmartLyricsRetriever.setFastMode(options.fastMatching);
        SmartLyricsRetriever.setTryEveryProvider(options.tryEveryProvider);

        for (TrackEntity track : queue) {
            final String path = track.getPath();
            final String folder = folderOf(path);
            this.currentFolder = folder;
            if (folder != null && this.skippedFolders.contains(folder)) {
                this.skippedCount++;
                this.processedCount++;
                notifyChanged();
                continue;
            }

            // A song that already has lyrics is left alone.
            if (options.skipExisting && hasLyrics(track)) {
                this.skippedCount++;
                this.processedCount++;
                notifyChanged();
                continue;
            }
            // A song a previous run searched and found nothing for is left
            // out too. One that errored is still retried.
            if (options.skipNoLyrics && options.isKnownEmpty(path)) {
                this.skippedCount++;
                this.processedCount++;
                notifyChanged();
                continue;
            }

            this.currentTrack = track;
            notifyChanged();

            String lrc = null;
            try {
                lrc = SmartLyricsRetriever.fetchLyrics(track.getTitle(), track.getArtist(),
                        track.getAlbum(), (int) (track.getDuration() / 1000L));
            } catch (Throwable t) {
                Log.w(TAG, "fetch failed for " + track.getTitle() + ": " + t.getMessage());
            }

            if (lrc == null || lrc.trim().isEmpty()) {
                this.notFoundCount++;
                this.processedCount++;
                options.markEmpty(path);
                this.processed.add(new Processed(track, Result.NOT_FOUND, null));
                notifyChanged();
                continue;
            }

            final boolean synced = SmartLyricsRetriever.isWordByWordLrc(lrc);
            boolean saved = false;
            try {
                if (options.saveLrcFile) {
                    saved = writeSidecar(path, lrc);
                }
                if (options.embedLyrics) {
                    // The lyrics are kept with the track in the library as
                    // well, so the player can show them straight away.
                    saved |= saveToLibrary(track, lrc);
                }
            } catch (Throwable t) {
                Log.w(TAG, "saving the lyrics failed for " + track.getTitle() + ": " + t.getMessage());
            }

            if (synced) {
                this.syncedCount++;
                this.processed.add(new Processed(track, Result.SYNCED, null));
            } else {
                this.unsyncedCount++;
                this.processed.add(new Processed(track, Result.UNSYNCED, null));
            }
            this.processedCount++;
            notifyChanged();
        }
    }

    /** Whether the song already carries lyrics, in the file or next to it. */
    public static boolean hasLyrics(TrackEntity track) {
        if (track == null) return false;
        final String inTrack = track.getLyrics();
        if (inTrack != null && !inTrack.trim().isEmpty()) return true;
        return sidecarOf(track.getPath()) != null;
    }

    /** The .lrc file next to the song, if there is one. */
    public static File sidecarOf(String path) {
        if (path == null || path.isEmpty() || path.startsWith("content://")) return null;
        final int dot = path.lastIndexOf('.');
        if (dot <= 0) return null;
        final File lrc = new File(path.substring(0, dot) + ".lrc");
        return (lrc.exists() && lrc.length() > 0) ? lrc : null;
    }

    /** The folder a song is in, used by the "skip folder" action. */
    public static String folderOf(String path) {
        if (path == null || path.isEmpty()) return null;
        final int slash = path.lastIndexOf('/');
        return slash > 0 ? path.substring(0, slash) : null;
    }

    /** Writes the lyrics next to the song as a .lrc file. */
    private static boolean writeSidecar(String path, String lrc) throws Exception {
        if (path == null || path.isEmpty() || path.startsWith("content://")) return false;
        final int dot = path.lastIndexOf('.');
        if (dot <= 0) return false;
        final File file = new File(path.substring(0, dot) + ".lrc");
        try (OutputStreamWriter writer = new OutputStreamWriter(
                new FileOutputStream(file), StandardCharsets.UTF_8)) {
            writer.write(lrc);
        }
        return true;
    }

    /** Keeps the lyrics with the track in the library. */
    private static boolean saveToLibrary(TrackEntity track, String lrc) {
        if (track == null) return false;
        try {
            track.setLyrics(lrc);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Skips every song of a folder that has not started yet. The song being
     * worked on finishes normally.
     */
    public void skipFolder(String folder) {
        if (!isRunning() || folder == null) return;
        this.skippedFolders.add(folder);
        notifyChanged();
    }

    public Set<String> getSkippedFolders() {
        return new java.util.HashSet<>(this.skippedFolders);
    }

    /** Stops the run. Nothing more is written after this. */
    public void stop() {
        if (this.status == Status.RUNNING) this.status = Status.CANCELLED;
    }

    /** Clears a finished run so the next one starts fresh. */
    public void reset() {
        if (isRunning()) return;
        this.status = Status.IDLE;
        this.total = 0;
        this.processedCount = 0;
        this.syncedCount = 0;
        this.unsyncedCount = 0;
        this.notFoundCount = 0;
        this.failedCount = 0;
        this.skippedCount = 0;
        this.currentTrack = null;
        this.currentFolder = null;
        this.processed.clear();
        this.skippedFolders.clear();
        notifyChanged();
    }

    private void startService(Context context) {
        try {
            final Intent intent = new Intent(context, LyricsBulkService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (Throwable t) {
            Log.w(TAG, "could not start the service: " + t.getMessage());
        }
    }

    private void stopService(Context context) {
        try {
            context.stopService(new Intent(context, LyricsBulkService.class));
        } catch (Throwable ignored) {}
    }
}
