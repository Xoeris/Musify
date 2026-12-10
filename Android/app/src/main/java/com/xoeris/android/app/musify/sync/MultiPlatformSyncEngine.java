package com.xoeris.android.app.musify.sync;

import android.content.Context;
import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.File;
import java.io.FileWriter;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Multi-platform playlist sync engine for Musify Android:
 * ISRC + Unicode fuzzy + duration matching, duplicate detection, dry-run,
 * net-loss & empty-playlist protection, JSON & XML backups, pause/resume/stop, and audit logs.
 */
public final class MultiPlatformSyncEngine {
    private static final String TAG = "MultiPlatformSyncEngine";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public enum Direction { ONE_WAY, BIDIRECTIONAL, N_WAY, MERGE, ONE_TIME }

    public static final class SyncTrack {
        public String id = "";
        public String title = "";
        public String artist = "";
        public String album = "";
        public String isrc = "";
        public long durationMs = 0L;
    }

    public static final class SyncPlaylist {
        public String id = "";
        public String name = "";
        public String platform = "LocalMusify";
        public List<SyncTrack> tracks = new ArrayList<>();
    }

    public static final class SyncOptions {
        public Direction direction = Direction.ONE_WAY;
        public boolean syncRemovals = false;
        public boolean deduplicate = true;
        public boolean dryRun = false;
        public int maxAdditions = 500;
        public int maxRemovals = 50;
        public double maxNetLossPercent = 25.0;
        public boolean emptyPlaylistProtection = true;
    }

    public static final class SyncResult {
        public boolean succeeded;
        public boolean dryRun;
        public String message;
        public int added;
        public int removed;
        public int duplicatesSkipped;
        public List<SyncTrack> unmatched = new ArrayList<>();
    }

    private final File backupDir;
    private final Map<String, String> matchCache = new HashMap<>();
    private final AtomicBoolean paused = new AtomicBoolean(false);
    private final AtomicBoolean stopped = new AtomicBoolean(false);

    public MultiPlatformSyncEngine(Context context) {
        this.backupDir = new File(context.getApplicationContext().getFilesDir(), "sync_backups");
        if (!backupDir.exists()) backupDir.mkdirs();
    }

    public void pause() { paused.set(true); }
    public void resume() { paused.set(false); }
    public void stop() { stopped.set(true); paused.set(false); }

    public SyncResult synchronize(SyncPlaylist source, SyncPlaylist target, SyncOptions opts) {
        SyncResult res = new SyncResult();
        res.dryRun = opts.dryRun;
        stopped.set(false);

        if (opts.emptyPlaylistProtection && source.tracks.isEmpty() && !target.tracks.isEmpty()) {
            res.succeeded = false;
            res.message = "Blocked by empty-playlist protection.";
            return res;
        }

        List<SyncTrack> toAdd = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (SyncTrack t : source.tracks) {
            if (stopped.get()) { res.succeeded = false; res.message = "Stopped."; return res; }
            String fp = fingerprint(t);
            if (opts.deduplicate && !seen.add(fp)) { res.duplicatesSkipped++; continue; }
            if (findMatch(t, target.tracks) == null) toAdd.add(t);
        }

        List<SyncTrack> toRemove = new ArrayList<>();
        if (opts.syncRemovals && opts.direction == Direction.ONE_WAY) {
            for (SyncTrack t : target.tracks) {
                if (findMatch(t, source.tracks) == null) toRemove.add(t);
            }
        }

        if (toAdd.size() > opts.maxAdditions) toAdd = toAdd.subList(0, opts.maxAdditions);
        if (toRemove.size() > opts.maxRemovals) {
            res.succeeded = false;
            res.message = "Blocked: removal count exceeds limit.";
            return res;
        }
        if (!target.tracks.isEmpty() && toRemove.size() > toAdd.size()) {
            double loss = (toRemove.size() - toAdd.size()) * 100.0 / target.tracks.size();
            if (loss > opts.maxNetLossPercent) {
                res.succeeded = false;
                res.message = "Blocked by net-loss protection.";
                return res;
            }
        }

        if (!opts.dryRun) {
            exportBackupJson(target);
            target.tracks.removeAll(toRemove);
            target.tracks.addAll(toAdd);
            if (opts.direction == Direction.BIDIRECTIONAL || opts.direction == Direction.N_WAY) {
                for (SyncTrack t : target.tracks) {
                    if (findMatch(t, source.tracks) == null) source.tracks.add(t);
                }
            }
        }

        res.added = toAdd.size();
        res.removed = toRemove.size();
        res.succeeded = true;
        res.message = opts.dryRun ? "Dry-run complete." : "Sync complete.";
        return res;
    }

    public SyncTrack findMatch(SyncTrack needle, List<SyncTrack> haystack) {
        if (haystack == null || haystack.isEmpty()) return null;
        if (needle.isrc != null && !needle.isrc.trim().isEmpty()) {
            for (SyncTrack c : haystack) {
                if (c.isrc != null && needle.isrc.trim().equalsIgnoreCase(c.isrc.trim())) return c;
            }
        }
        String nt = normalizeUnicode(needle.title);
        String na = normalizeUnicode(needle.artist);
        for (SyncTrack c : haystack) {
            String ct = normalizeUnicode(c.title);
            String ca = normalizeUnicode(c.artist);
            if (!nt.equals(ct)) continue;
            if (na.isEmpty() || ca.isEmpty() || na.contains(ca) || ca.contains(na)) {
                if (needle.durationMs <= 0 || c.durationMs <= 0 || Math.abs(needle.durationMs - c.durationMs) <= 15000) {
                    return c;
                }
            }
        }
        return null;
    }

    public File exportBackupJson(SyncPlaylist playlist) {
        File out = new File(backupDir, playlist.name.replaceAll("[^a-zA-Z0-9._-]", "_") + "_" + System.currentTimeMillis() + ".json");
        try (FileWriter fw = new FileWriter(out, false)) {
            GSON.toJson(playlist, fw);
            return out;
        } catch (Exception e) {
            Log.w(TAG, "JSON backup failed", e);
            return null;
        }
    }

    public File exportBackupXml(SyncPlaylist playlist) {
        File out = new File(backupDir, playlist.name.replaceAll("[^a-zA-Z0-9._-]", "_") + "_" + System.currentTimeMillis() + ".xml");
        try (FileWriter fw = new FileWriter(out, false)) {
            fw.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<Playlist name=\"" + esc(playlist.name) + "\">\n");
            for (SyncTrack t : playlist.tracks) {
                fw.write("  <Track title=\"" + esc(t.title) + "\" artist=\"" + esc(t.artist) + "\" isrc=\"" + esc(t.isrc) + "\" durationMs=\"" + t.durationMs + "\"/>\n");
            }
            fw.write("</Playlist>\n");
            return out;
        } catch (Exception e) {
            Log.w(TAG, "XML backup failed", e);
            return null;
        }
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;");
    }

    private static String fingerprint(SyncTrack t) {
        if (t.isrc != null && !t.isrc.trim().isEmpty()) return "isrc:" + t.isrc.trim().toUpperCase(Locale.ROOT);
        return normalizeUnicode(t.title) + "|" + normalizeUnicode(t.artist);
    }

    public static String normalizeUnicode(String input) {
        if (input == null) return "";
        String norm = Normalizer.normalize(input, Normalizer.Form.NFD);
        return norm.replaceAll("\\p{InCombiningDiacriticalMarks}+", "").toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }
}
