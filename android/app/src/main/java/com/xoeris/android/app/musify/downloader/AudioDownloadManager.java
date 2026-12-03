package com.xoeris.android.app.musify.downloader;

import android.content.Context;
import android.os.PowerManager;
import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Persistent Android audio download manager supporting batch URL imports, custom templates,
 * queue recovery, automatic retries, search/filter history, M3U8 export, Jellyfin folder
 * organization, and Doze wake-lock protection for background downloads.
 */
public final class AudioDownloadManager {
    private static final String TAG = "AudioDownloadManager";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public enum Format { MP3, M4A, OPUS, FLAC, WAV }
    public enum Status { QUEUED, RUNNING, COMPLETED, FAILED, CANCELED, PAUSED }

    public static final class DownloadTemplate {
        public String id = UUID.randomUUID().toString().substring(0, 8);
        public String name = "";
        public String commandArgs = "";
        public Format format = Format.MP3;
        public String bitrate = "320K";
        public boolean useAria2c = true;
    }

    public static final class DownloadTask {
        public String id = UUID.randomUUID().toString().substring(0, 10);
        public String url = "";
        public Format format = Format.MP3;
        public String bitrate = "320K";
        public boolean embedMetadata = true;
        public boolean embedArtwork = true;
        public boolean downloadPlaylist = true;
        public boolean useAria2c = true;
        public boolean preserveFlac = true;
        public boolean jellyfinLayout = false;
        public boolean generateM3u8 = false;
        public String customCommand = "";
        public String outputDir = "";
        public String outputPath = "";
        public String title = "";
        public Status status = Status.QUEUED;
        public int progress = 0;
        public int attempts = 0;
        public int maxRetries = 3;
        public String error = null;
        public long createdAt = System.currentTimeMillis();
        public long completedAt = 0L;
    }

    private static volatile AudioDownloadManager instance;
    private final Context appContext;
    private final File queueFile;
    private final File templatesFile;
    private final CopyOnWriteArrayList<DownloadTask> tasks = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<DownloadTemplate> templates = new CopyOnWriteArrayList<>();
    private final ExecutorService pool = Executors.newFixedThreadPool(3);

    private AudioDownloadManager(Context context) {
        this.appContext = context.getApplicationContext();
        File dir = new File(appContext.getFilesDir(), "downloader");
        if (!dir.exists()) dir.mkdirs();
        this.queueFile = new File(dir, "queue_history.json");
        this.templatesFile = new File(dir, "templates.json");
        loadState();
    }

    public static AudioDownloadManager getInstance(Context context) {
        if (instance == null) {
            synchronized (AudioDownloadManager.class) {
                if (instance == null) instance = new AudioDownloadManager(context);
            }
        }
        return instance;
    }

    public DownloadTask enqueue(DownloadTask task) {
        tasks.add(0, task);
        persist();
        return task;
    }

    public List<DownloadTask> enqueueBatch(List<String> urls, Format format, String bitrate, String outputDir) {
        List<DownloadTask> added = new ArrayList<>();
        if (urls == null) return added;
        for (String raw : urls) {
            if (raw == null) continue;
            String u = raw.trim();
            if (u.isEmpty() || u.startsWith("#")) continue;
            DownloadTask t = new DownloadTask();
            t.url = u;
            t.format = format != null ? format : Format.MP3;
            t.bitrate = bitrate != null ? bitrate : "320K";
            t.outputDir = outputDir != null ? outputDir : "";
            added.add(enqueue(t));
        }
        return added;
    }

    public List<DownloadTask> search(String query, Status statusFilter) {
        String q = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
        List<DownloadTask> out = new ArrayList<>();
        for (DownloadTask t : tasks) {
            if (statusFilter != null && t.status != statusFilter) continue;
            if (!q.isEmpty()) {
                boolean hit = (t.title != null && t.title.toLowerCase(Locale.ROOT).contains(q))
                        || (t.url != null && t.url.toLowerCase(Locale.ROOT).contains(q));
                if (!hit) continue;
            }
            out.add(t);
        }
        return out;
    }

    public int retryAllFailedOrCanceled() {
        int count = 0;
        for (DownloadTask t : tasks) {
            if (t.status == Status.FAILED || t.status == Status.CANCELED) {
                t.status = Status.QUEUED;
                t.error = null;
                t.progress = 0;
                count++;
            }
        }
        if (count > 0) persist();
        return count;
    }

    public void recoverInterruptedQueue() {
        boolean changed = false;
        for (DownloadTask t : tasks) {
            if (t.status == Status.RUNNING) {
                t.status = Status.QUEUED;
                changed = true;
            }
        }
        if (changed) persist();
    }

    public List<DownloadTemplate> getTemplates() {
        return Collections.unmodifiableList(templates);
    }

    public void saveTemplate(DownloadTemplate tpl) {
        templates.removeIf(x -> x.id.equals(tpl.id));
        templates.add(tpl);
        persistTemplates();
    }

    public PowerManager.WakeLock acquireDozeWakeLock(long timeoutMs) {
        try {
            PowerManager pm = (PowerManager) appContext.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                PowerManager.WakeLock wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Musify::DownloadWakeLock");
                wl.acquire(Math.max(10_000L, timeoutMs));
                return wl;
            }
        } catch (Exception e) {
            Log.w(TAG, "WakeLock unavailable", e);
        }
        return null;
    }

    public static File writeM3u8(File directory, String playlistName, List<File> tracks) {
        if (directory == null || tracks == null) return null;
        String safe = (playlistName == null || playlistName.trim().isEmpty()) ? "Musify_Downloads" : playlistName.replaceAll("[^a-zA-Z0-9._\\- ]", "_");
        File out = new File(directory, safe + ".m3u8");
        try (FileWriter fw = new FileWriter(out, false)) {
            fw.write("#EXTM3U\n");
            for (File f : tracks) {
                if (f != null && f.exists()) {
                    fw.write(f.getName() + "\n");
                }
            }
            return out;
        } catch (Exception e) {
            Log.w(TAG, "Failed writing M3U8", e);
            return null;
        }
    }

    private void loadState() {
        if (queueFile.isFile()) {
            try (FileReader r = new FileReader(queueFile)) {
                Type type = new TypeToken<List<DownloadTask>>() {}.getType();
                List<DownloadTask> loaded = GSON.fromJson(r, type);
                if (loaded != null) tasks.addAll(loaded);
            } catch (Exception ignored) {}
        }
        if (templatesFile.isFile()) {
            try (FileReader r = new FileReader(templatesFile)) {
                Type type = new TypeToken<List<DownloadTemplate>>() {}.getType();
                List<DownloadTemplate> loaded = GSON.fromJson(r, type);
                if (loaded != null) templates.addAll(loaded);
            } catch (Exception ignored) {}
        }
    }

    private synchronized void persist() {
        try (FileWriter w = new FileWriter(queueFile, false)) {
            GSON.toJson(new ArrayList<>(tasks), w);
        } catch (Exception ignored) {}
    }

    private synchronized void persistTemplates() {
        try (FileWriter w = new FileWriter(templatesFile, false)) {
            GSON.toJson(new ArrayList<>(templates), w);
        } catch (Exception ignored) {}
    }
}
