package com.xoeris.android.app.musify.metadata;

import android.content.Context;
import android.util.Log;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * On-device Metadata & Tag Studio for Musify Android:
 * - Online MusicBrainz & Deezer metadata search
 * - LRCLIB plain + synchronized LRC lyrics search
 * - Automatic audio file backups before metadata edits + Undo stack
 * - Filename-to-metadata extraction and missing-metadata identification
 */
public final class MetadataStudioManager {
    private static final String TAG = "MetadataStudioManager";
    private static final Pattern TRACK_PREFIX = Pattern.compile("^(\\d{1,3})\\s*[-._]\\s*(.+)$");

    public static final class MetadataCandidate {
        public String title;
        public String artist;
        public String album;
        public int year;
        public String isrc;
        public String artworkUrl;
    }

    public static final class LyricsCandidate {
        public String title;
        public String artist;
        public String plainLyrics;
        public String syncedLrc;
    }

    private final File backupDir;
    private final Map<String, Deque<File>> undoStacks = new HashMap<>();

    public MetadataStudioManager(Context context) {
        this.backupDir = new File(context.getApplicationContext().getFilesDir(), "tag_backups");
        if (!backupDir.exists()) backupDir.mkdirs();
    }

    public synchronized File createBackup(File audioFile) {
        if (audioFile == null || !audioFile.isFile()) return null;
        File dst = new File(backupDir, audioFile.getName() + "." + System.currentTimeMillis() + ".bak");
        try (FileInputStream in = new FileInputStream(audioFile);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            undoStacks.computeIfAbsent(audioFile.getAbsolutePath(), k -> new ArrayDeque<>()).push(dst);
            return dst;
        } catch (Exception e) {
            Log.w(TAG, "Backup failed for " + audioFile, e);
            return null;
        }
    }

    public synchronized boolean undoLastEdit(File audioFile) {
        if (audioFile == null) return false;
        Deque<File> stack = undoStacks.get(audioFile.getAbsolutePath());
        if (stack == null || stack.isEmpty()) return false;
        File bak = stack.pop();
        if (!bak.isFile()) return false;
        try (FileInputStream in = new FileInputStream(bak);
             FileOutputStream out = new FileOutputStream(audioFile)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Undo failed for " + audioFile, e);
            return false;
        }
    }

    public static MetadataCandidate extractFromFilename(String filePath) {
        MetadataCandidate c = new MetadataCandidate();
        String name = new File(filePath).getName();
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot).trim() : name.trim();
        Matcher m = TRACK_PREFIX.matcher(stem);
        if (m.matches()) stem = m.group(2).trim();
        String[] parts = stem.split(" - ", 2);
        if (parts.length == 2) {
            c.artist = parts[0].trim();
            c.title = parts[1].trim();
        } else {
            c.title = stem;
        }
        return c;
    }

    public List<MetadataCandidate> searchDeezer(String query) {
        List<MetadataCandidate> out = new ArrayList<>();
        try {
            String body = httpGet("https://api.deezer.com/search?q=" + URLEncoder.encode(query, "UTF-8") + "&limit=10");
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            JsonArray arr = root.getAsJsonArray("data");
            if (arr != null) {
                for (JsonElement el : arr) {
                    JsonObject o = el.getAsJsonObject();
                    MetadataCandidate c = new MetadataCandidate();
                    c.title = str(o, "title");
                    if (o.has("artist") && o.get("artist").isJsonObject()) c.artist = str(o.getAsJsonObject("artist"), "name");
                    if (o.has("album") && o.get("album").isJsonObject()) {
                        JsonObject al = o.getAsJsonObject("album");
                        c.album = str(al, "title");
                        c.artworkUrl = str(al, "cover_xl");
                    }
                    out.add(c);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Deezer search failed", e);
        }
        return out;
    }

    public List<MetadataCandidate> searchMusicBrainz(String query) {
        List<MetadataCandidate> out = new ArrayList<>();
        try {
            String body = httpGet("https://musicbrainz.org/ws/2/recording/?query=" + URLEncoder.encode(query, "UTF-8") + "&fmt=json&limit=10");
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            JsonArray arr = root.getAsJsonArray("recordings");
            if (arr != null) {
                for (JsonElement el : arr) {
                    JsonObject o = el.getAsJsonObject();
                    MetadataCandidate c = new MetadataCandidate();
                    c.title = str(o, "title");
                    if (o.has("artist-credit") && o.get("artist-credit").isJsonArray()) {
                        StringBuilder sb = new StringBuilder();
                        for (JsonElement a : o.getAsJsonArray("artist-credit")) {
                            if (a.isJsonObject()) {
                                String n = str(a.getAsJsonObject(), "name");
                                if (n != null && !n.isEmpty()) {
                                    if (sb.length() > 0) sb.append(", ");
                                    sb.append(n);
                                }
                            }
                        }
                        c.artist = sb.toString();
                    }
                    if (o.has("isrcs") && o.get("isrcs").isJsonArray() && o.getAsJsonArray("isrcs").size() > 0) {
                        c.isrc = o.getAsJsonArray("isrcs").get(0).getAsString();
                    }
                    out.add(c);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "MusicBrainz search failed", e);
        }
        return out;
    }

    public List<LyricsCandidate> searchLyrics(String title, String artist) {
        List<LyricsCandidate> out = new ArrayList<>();
        // Prioritize Word-by-Word Enhanced LRC via XIME SmartLyricsRetriever by default
        try {
            String smart = xime.media.music.lyrics.SmartLyricsRetriever.fetchLyrics(title, artist);
            if (smart != null && !smart.trim().isEmpty()) {
                LyricsCandidate wbw = new LyricsCandidate();
                wbw.title = xime.media.music.lyrics.SmartLyricsRetriever.isWordByWordLrc(smart)
                        ? title + " (Word-by-Word)"
                        : title;
                wbw.artist = artist != null ? artist : "";
                wbw.syncedLrc = smart.trim();
                wbw.plainLyrics = smart.replaceAll("\\[\\d{1,2}:\\d{2}(?:[.:]\\d{1,3})?\\]", "")
                        .replaceAll("<\\d{1,2}:\\d{2}[.:]\\d{1,3}>", "").trim();
                out.add(wbw);
            }
        } catch (Throwable e) {
            Log.w(TAG, "SmartLyricsRetriever search failed", e);
        }
        try {
            String url = "https://lrclib.net/api/search?track_name=" + URLEncoder.encode(title, "UTF-8")
                    + "&artist_name=" + URLEncoder.encode(artist != null ? artist : "", "UTF-8");
            String body = httpGet(url);
            JsonArray arr = JsonParser.parseString(body).getAsJsonArray();
            for (JsonElement el : arr) {
                JsonObject o = el.getAsJsonObject();
                LyricsCandidate c = new LyricsCandidate();
                c.title = str(o, "trackName");
                c.artist = str(o, "artistName");
                c.plainLyrics = str(o, "plainLyrics");
                c.syncedLrc = str(o, "syncedLyrics");
                out.add(c);
            }
        } catch (Exception e) {
            Log.w(TAG, "LRCLIB search failed", e);
        }
        return out;
    }

    private static String httpGet(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(12000);
        conn.setRequestProperty("User-Agent", "Musify-Android/2.0");
        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : null;
    }
}
