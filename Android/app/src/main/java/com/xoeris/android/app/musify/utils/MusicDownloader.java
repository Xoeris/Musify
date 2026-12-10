package com.xoeris.android.app.musify.utils;

import android.content.Context;
import android.os.Environment;
import android.util.Log;

import com.yausername.aria2c.Aria2c;
import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.youtubedl_android.YoutubeDLResponse;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Online music search + download for Musify Android. Search: Deezer + iTunes. Audio: Piped streams (original AAC/Opus,
 * no transcoding on device). Lyrics: LRCLIB exact, LRCLIB search, Netease fallback (same chain as Musify desktop,
 * lrcget and SongSync). Saves audio, {@code .lrc} sidecar and cover art next to each other in the Music folder.
 */
public final class MusicDownloader {

    public static final class Track {
        public String id = "", provider = "", title = "", artist = "", album = "", artworkUrl = "", sourceUrl = "";
        public int durationSeconds;
        public String subtitle() { return album.isEmpty() ? artist : artist + "  ·  " + album; }
    }

    public static final class Lyrics {
        public String synced, plain;
        public boolean instrumental;
        public boolean hasAny() { return instrumental || notBlank(synced) || notBlank(plain); }
    }

    /** One-time switch from the old MP3 default to keeping the source audio untouched (no lossy re-encode). */
    public static void migrateToOriginalAudio(android.content.SharedPreferences sp) {
        if (sp.getBoolean("original_audio_v1", false)) return;
        android.content.SharedPreferences.Editor e = sp.edit().putBoolean("original_audio_v1", true);
        if ("mp3".equals(sp.getString("convert_format", "mp3"))) e.putString("convert_format", "none");
        e.apply();
    }

    public static final class Options {
        /** 0 = best/unlimited, 1 = 320k, 2 = 256k, 3 = 192k, 4 = 128k. */
        public int quality = 0;
        public boolean saveCover = true, fetchLyrics = true, saveLrc = true, embedLyrics = true;
        public boolean useAria2c = true, downloadPlaylist = false;
        /** "default", "mp3", "m4a", "opus", "flac", "wav" */
        public String audioFormat = "default";
        /** "none" (unconverted), "mp3", "m4a", "opus", "flac", "wav" */
        public String convertFormat = "none";
        public String customArgs = "";
        public File outputDir = defaultDir();
    }

    public static final class PlaylistInfo {
        public String title = "Playlist";
        public String error = "";
        public List<Track> tracks = new ArrayList<>();
    }

    public interface Progress { void onProgress(int percent, String stage); }

    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).followRedirects(true).build();
    private static final String[] PIPED = {
            "https://pipedapi.kavin.rocks", "https://pipedapi.adminforge.de", "https://api.piped.private.coffee"};
    private static final Pattern TS = Pattern.compile("\\[\\d{1,2}:\\d{2}(?:[.:]\\d{1,3})?]\\s*");
    private static volatile boolean ytDlpReady = false;
    private static volatile boolean ytDlpUpdatedThisSession = false;
    private static volatile boolean aria2Ready = false;
    private static volatile String ytDlpInitError = "";
    private static final String YTDLP_PREFS = "musify_ytdlp_prefs";

    private MusicDownloader() { }

    public static synchronized void initYtDlp(Context ctx) {
        if (ctx == null) return;
        Context app = ctx.getApplicationContext();
        if (!ytDlpReady) {
            try {
                YoutubeDL.getInstance().init(app);
                try { FFmpeg.getInstance().init(app); } catch (Throwable ignored) { }
                try { Aria2c.getInstance().init(app); aria2Ready = true; } catch (Throwable ignored) { }
                ytDlpReady = true;
                ytDlpInitError = "";
            } catch (Throwable e) {
                ytDlpInitError = e.getClass().getSimpleName() + ": " + e.getMessage();
                Log.e("MusicDownloader", "YoutubeDL init failed: " + ytDlpInitError, e);
                return;
            }
        }
        // Auto-update yt-dlp if never updated or >24h old (fixes YouTube HTTP 400 / Precondition errors)
        long lastUpd = app.getSharedPreferences(YTDLP_PREFS, Context.MODE_PRIVATE).getLong("last_update_ms", 0L);
        if (!ytDlpUpdatedThisSession && (System.currentTimeMillis() - lastUpd) > 24L * 60L * 60L * 1000L) {
            updateYtDlpInternal(app);
        }
    }

    public static synchronized boolean forceUpdateYtDlp(Context ctx) {
        if (ctx == null || !ytDlpReady || ytDlpUpdatedThisSession) return false;
        return updateYtDlpInternal(ctx.getApplicationContext());
    }

    private static boolean updateYtDlpInternal(Context app) {
        ytDlpUpdatedThisSession = true;
        try {
            YoutubeDL.UpdateStatus status = YoutubeDL.getInstance().updateYoutubeDL(app, YoutubeDL.UpdateChannel._STABLE);
            Log.i("MusicDownloader", "yt-dlp update (STABLE) status: " + status);
            if (status == YoutubeDL.UpdateStatus.DONE || status == YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE) {
                app.getSharedPreferences(YTDLP_PREFS, Context.MODE_PRIVATE).edit()
                        .putLong("last_update_ms", System.currentTimeMillis()).apply();
                return true;
            }
        } catch (Throwable e) {
            Log.w("MusicDownloader", "yt-dlp STABLE update failed, trying NIGHTLY: " + e.getMessage());
            try {
                YoutubeDL.UpdateStatus status = YoutubeDL.getInstance().updateYoutubeDL(app, YoutubeDL.UpdateChannel._NIGHTLY);
                Log.i("MusicDownloader", "yt-dlp update (NIGHTLY) status: " + status);
                if (status == YoutubeDL.UpdateStatus.DONE || status == YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE) {
                    app.getSharedPreferences(YTDLP_PREFS, Context.MODE_PRIVATE).edit()
                            .putLong("last_update_ms", System.currentTimeMillis()).apply();
                    return true;
                }
            } catch (Throwable e2) {
                Log.w("MusicDownloader", "yt-dlp NIGHTLY update failed: " + e2.getMessage());
            }
        }
        return false;
    }

    public static File defaultDir() {
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Musify Downloads");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir;
    }

    private static boolean notBlank(String s) { return s != null && !s.trim().isEmpty(); }

    private static String get(String url) throws IOException {
        try (Response r = HTTP.newCall(new Request.Builder().url(url).header("User-Agent", "Musify/1.0").build()).execute()) {
            if (!r.isSuccessful() || r.body() == null) throw new IOException("HTTP " + r.code());
            return r.body().string();
        }
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, StandardCharsets.UTF_8.name()); } catch (Exception e) { return s; }
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }

    // ── Search ──
    public static List<Track> search(String query) {
        if (SpotifyYouTubeMatcher.isSpotifyTrackUrl(query)) {
            Track sp = SpotifyYouTubeMatcher.resolveSpotifyTrack(query);
            List<Track> single = new ArrayList<>();
            if (sp != null) single.add(sp);
            return single;
        }
        if (SpotifyYouTubeMatcher.isSpotifyCollectionUrl(query)) {
            return SpotifyYouTubeMatcher.resolveSpotifyCollection(query).tracks;
        }
        List<Track> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Track t : searchDeezer(query)) if (seen.add(key(t))) out.add(t);
        for (Track t : searchItunes(query)) if (seen.add(key(t))) out.add(t);
        return SpotifyYouTubeMatcher.filterCleanSearchResults(out, query);
    }

    private static final Pattern YT_ID = Pattern.compile(
            "(?:youtu\\.be/|youtube\\.com/(?:watch\\?v=|shorts/|embed/|live/))([A-Za-z0-9_-]{11})");
    private static final Pattern YT_PLAYLIST_ID = Pattern.compile(
            "[?&]list=([A-Za-z0-9_-]{10,})");

    public static boolean isSpotifyUrl(String url) {
        return SpotifyYouTubeMatcher.isSpotifyUrl(url);
    }

    public static boolean isPlaylistUrl(String url) {
        if (url == null) return false;
        if (SpotifyYouTubeMatcher.isSpotifyCollectionUrl(url)) return true;
        String low = url.toLowerCase(Locale.ROOT);
        return (low.contains("youtube.com/playlist") || low.contains("music.youtube.com/playlist"))
                && YT_PLAYLIST_ID.matcher(url).find();
    }

    /** Resolves a Spotify / YouTube / YouTube Music / generic playlist URL into title + downloadable tracks. */
    public static PlaylistInfo resolvePlaylistWithInfo(Context ctx, String url) {
        if (SpotifyYouTubeMatcher.isSpotifyCollectionUrl(url)) {
            return SpotifyYouTubeMatcher.resolveSpotifyCollection(url);
        }
        if (ctx != null) initYtDlp(ctx);
        PlaylistInfo info = new PlaylistInfo();
        List<Track> out = info.tracks;

        // 0. Fast direct YouTube InnerTube browse API (supports new lockupViewModel + continuation + legacy playlistVideoRenderer)
        Matcher ytPl = YT_PLAYLIST_ID.matcher(url);
        if (ytPl.find()) {
            PlaylistInfo ytInfo = resolveYouTubePlaylistInnerTube(ytPl.group(1));
            if (!ytInfo.tracks.isEmpty()) {
                return ytInfo;
            }
        }

        // 1. Embedded yt-dlp --flat-playlist --dump-single-json (for SoundCloud, Bandcamp, and 1,000+ other sites)
        if (ytDlpReady) {
            try {
                YoutubeDLRequest req = new YoutubeDLRequest(url);
                req.addOption("--flat-playlist");
                req.addOption("--dump-single-json");
                req.addOption("-o", "%(title).200B");
                req.addOption("-R", "1");
                req.addOption("--socket-timeout", "10");
                req.addOption("--no-warnings");
                YoutubeDLResponse resp = YoutubeDL.getInstance().execute(req, url, null);
                String rawOut = resp != null ? resp.getOut() : null;
                if (notBlank(rawOut)) {
                    int brace = rawOut.indexOf('{');
                    String json = brace >= 0 ? rawOut.substring(brace) : rawOut;
                    JsonObject root = JsonParser.parseString(json).getAsJsonObject();
                    String plTitle = str(root, "title");
                    if (notBlank(plTitle)) info.title = plTitle;
                    JsonArray entries = root.getAsJsonArray("entries");
                    if (entries != null) {
                        for (JsonElement el : entries) {
                            if (!el.isJsonObject()) continue;
                            JsonObject e = el.getAsJsonObject();
                            String vid = str(e, "id");
                            String title = str(e, "title");
                            if (!notBlank(title) || "[Deleted video]".equals(title) || "[Private video]".equals(title)) continue;
                            Track t = new Track();
                            t.id = vid;
                            t.provider = "YouTube";
                            t.title = title;
                            String uploader = str(e, "uploader");
                            if (!notBlank(uploader)) uploader = str(e, "channel");
                            if (!notBlank(uploader)) uploader = str(e, "artist");
                            t.artist = notBlank(uploader) ? uploader : "YouTube Music";
                            String entryUrl = str(e, "url");
                            t.sourceUrl = notBlank(entryUrl) && entryUrl.startsWith("http")
                                    ? entryUrl
                                    : (notBlank(vid) ? "https://www.youtube.com/watch?v=" + vid : url);
                            String thumb = "";
                            if (e.has("thumbnails") && e.get("thumbnails").isJsonArray()) {
                                JsonArray thumbs = e.getAsJsonArray("thumbnails");
                                if (thumbs.size() > 0 && thumbs.get(thumbs.size() - 1).isJsonObject()) {
                                    thumb = str(thumbs.get(thumbs.size() - 1).getAsJsonObject(), "url");
                                }
                            }
                            t.artworkUrl = notBlank(thumb) ? thumb : (notBlank(vid) ? "https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg" : "");
                            if (e.has("duration") && !e.get("duration").isJsonNull()) {
                                try { t.durationSeconds = (int) Math.round(e.get("duration").getAsDouble()); } catch (Exception ignored) { }
                            }
                            out.add(t);
                        }
                        if (!out.isEmpty()) return info;
                    }
                }
            } catch (Throwable e) {
                info.error = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                Log.e("MusicDownloader", "yt-dlp playlist resolve failed: " + info.error, e);
            }
        } else if (notBlank(ytDlpInitError)) {
            info.error = "yt-dlp init: " + ytDlpInitError;
        }

        // Fallback to InnerTube / Piped / HTML
        for (Track t : resolvePlaylist(url)) out.add(t);
        if (!out.isEmpty()) info.error = "";
        return info;
    }

    /** Resolves a YouTube/YouTube Music playlist via InnerTube browse API (lockupViewModel + playlistVideoRenderer + continuations). */
    private static PlaylistInfo resolveYouTubePlaylistInnerTube(String listId) {
        PlaylistInfo info = new PlaylistInfo();
        Set<String> seen = new HashSet<>();
        String continuation = null;
        try {
            for (int page = 0; page < 5; page++) {
                String body;
                if (continuation == null) {
                    body = "{\"browseId\":\"VL" + listId + "\",\"context\":{\"client\":{\"clientName\":\"WEB\",\"clientVersion\":\"2.20241101.00.00\",\"hl\":\"en\",\"gl\":\"US\"}}}";
                } else {
                    String escTok = continuation.replace("\\", "\\\\").replace("\"", "\\\"");
                    body = "{\"continuation\":\"" + escTok + "\",\"context\":{\"client\":{\"clientName\":\"WEB\",\"clientVersion\":\"2.20241101.00.00\",\"hl\":\"en\",\"gl\":\"US\"}}}";
                }
                Request req = new Request.Builder()
                        .url("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false")
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                        .header("Content-Type", "application/json")
                        .post(RequestBody.create(body, JSON_MT))
                        .build();
                JsonObject root;
                try (Response r = HTTP.newCall(req).execute()) {
                    if (!r.isSuccessful() || r.body() == null) break;
                    root = JsonParser.parseString(r.body().string()).getAsJsonObject();
                }

                if (page == 0 && root.has("metadata") && root.get("metadata").isJsonObject()) {
                    JsonObject meta = root.getAsJsonObject("metadata");
                    if (meta.has("playlistMetadataRenderer") && meta.get("playlistMetadataRenderer").isJsonObject()) {
                        String t = str(meta.getAsJsonObject("playlistMetadataRenderer"), "title");
                        if (notBlank(t)) info.title = t;
                    }
                }

                String[] nextCont = {null};
                collectPlaylistItems(root, info.tracks, seen, nextCont);
                continuation = nextCont[0];
                if (!notBlank(continuation)) break;
            }
        } catch (Throwable e) {
            info.error = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            Log.e("MusicDownloader", "InnerTube playlist browse failed: " + info.error, e);
        }
        return info;
    }

    private static void collectPlaylistItems(JsonElement node, List<Track> out, Set<String> seen, String[] nextCont) {
        if (node == null || node.isJsonNull()) return;
        if (node.isJsonArray()) {
            for (JsonElement el : node.getAsJsonArray()) collectPlaylistItems(el, out, seen, nextCont);
            return;
        }
        if (!node.isJsonObject()) return;
        JsonObject obj = node.getAsJsonObject();

        // Modern YouTube 2025/2026 playlist item: lockupViewModel
        if (obj.has("lockupViewModel") && obj.get("lockupViewModel").isJsonObject()) {
            JsonObject lvm = obj.getAsJsonObject("lockupViewModel");
            String vid = str(lvm, "contentId");
            if (notBlank(vid) && vid.length() == 11 && seen.add(vid)) {
                Track t = new Track();
                t.id = vid;
                t.provider = "YouTube";
                t.sourceUrl = "https://www.youtube.com/watch?v=" + vid;
                t.artworkUrl = "https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg";
                if (lvm.has("metadata") && lvm.get("metadata").isJsonObject()) {
                    JsonObject lm = lvm.getAsJsonObject("metadata").getAsJsonObject("lockupMetadataViewModel");
                    if (lm != null) {
                        if (lm.has("title") && lm.get("title").isJsonObject()) {
                            t.title = str(lm.getAsJsonObject("title"), "content");
                        }
                        // Artist from decoratedAvatarViewModel.a11yLabel ("Go to channel <Name>")
                        if (lm.has("image") && lm.get("image").isJsonObject()) {
                            JsonObject dav = lm.getAsJsonObject("image").getAsJsonObject("decoratedAvatarViewModel");
                            if (dav != null) {
                                String a11y = str(dav, "a11yLabel");
                                if (a11y.startsWith("Go to channel ")) {
                                    t.artist = a11y.substring("Go to channel ".length()).trim();
                                }
                            }
                        }
                        // Fallback artist from contentMetadataViewModel.metadataRows[0].metadataParts[0].text.content
                        if (!notBlank(t.artist) && lm.has("metadata") && lm.get("metadata").isJsonObject()) {
                            JsonObject cmv = lm.getAsJsonObject("metadata").getAsJsonObject("contentMetadataViewModel");
                            if (cmv != null && cmv.has("metadataRows") && cmv.get("metadataRows").isJsonArray()) {
                                JsonArray rows = cmv.getAsJsonArray("metadataRows");
                                if (rows.size() > 0 && rows.get(0).isJsonObject()) {
                                    JsonArray parts = rows.get(0).getAsJsonObject().getAsJsonArray("metadataParts");
                                    if (parts != null && parts.size() > 0 && parts.get(0).isJsonObject()) {
                                        JsonObject txt = parts.get(0).getAsJsonObject().getAsJsonObject("text");
                                        if (txt != null) t.artist = str(txt, "content");
                                    }
                                }
                            }
                        }
                    }
                }
                if (!notBlank(t.artist)) t.artist = "YouTube Music";
                if (notBlank(t.title)) out.add(t);
            }
            return;
        }

        // Legacy YouTube playlist item: playlistVideoRenderer
        if (obj.has("playlistVideoRenderer") && obj.get("playlistVideoRenderer").isJsonObject()) {
            JsonObject pvr = obj.getAsJsonObject("playlistVideoRenderer");
            String vid = str(pvr, "videoId");
            if (notBlank(vid) && seen.add(vid)) {
                Track t = new Track();
                t.id = vid;
                t.provider = "YouTube";
                t.sourceUrl = "https://www.youtube.com/watch?v=" + vid;
                t.artworkUrl = "https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg";
                if (pvr.has("title") && pvr.get("title").isJsonObject()) {
                    JsonObject to = pvr.getAsJsonObject("title");
                    if (to.has("runs") && to.get("runs").isJsonArray() && to.getAsJsonArray("runs").size() > 0) {
                        t.title = str(to.getAsJsonArray("runs").get(0).getAsJsonObject(), "text");
                    } else {
                        t.title = str(to, "simpleText");
                    }
                }
                if (pvr.has("shortBylineText") && pvr.get("shortBylineText").isJsonObject()) {
                    JsonObject sb = pvr.getAsJsonObject("shortBylineText");
                    if (sb.has("runs") && sb.get("runs").isJsonArray() && sb.getAsJsonArray("runs").size() > 0) {
                        t.artist = str(sb.getAsJsonArray("runs").get(0).getAsJsonObject(), "text");
                    }
                }
                if (!notBlank(t.artist)) t.artist = "YouTube Music";
                if (notBlank(t.title)) out.add(t);
            }
            return;
        }

        // Continuation token for playlists with >100 items
        if (nextCont[0] == null && obj.has("continuationCommand") && obj.get("continuationCommand").isJsonObject()) {
            String tok = str(obj.getAsJsonObject("continuationCommand"), "token");
            if (notBlank(tok)) nextCont[0] = tok;
        }

        for (java.util.Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            collectPlaylistItems(entry.getValue(), out, seen, nextCont);
        }
    }

    /** Legacy wrapper for playlist resolution without Context. */
    public static List<Track> resolvePlaylist(String url) {
        List<Track> out = new ArrayList<>();
        Matcher pm = YT_PLAYLIST_ID.matcher(url);
        if (!pm.find()) return out;
        String listId = pm.group(1);

        PlaylistInfo yt = resolveYouTubePlaylistInnerTube(listId);
        if (!yt.tracks.isEmpty()) return yt.tracks;

        // 1. Try Piped API instances
        for (String base : PIPED) {
            try {
                JsonObject o = JsonParser.parseString(get(base + "/playlists/" + enc(listId))).getAsJsonObject();
                JsonArray streams = o.getAsJsonArray("relatedStreams");
                if (streams != null && streams.size() > 0) {
                    for (JsonElement el : streams) {
                        JsonObject s = el.getAsJsonObject();
                        String relUrl = str(s, "url");
                        Matcher vm = YT_ID.matcher("https://www.youtube.com" + relUrl);
                        String vid = vm.find() ? vm.group(1) : "";
                        if (vid.isEmpty()) continue;
                        Track t = new Track();
                        t.id = vid;
                        t.provider = "YouTube";
                        t.title = str(s, "title");
                        t.artist = str(s, "uploaderName");
                        t.artworkUrl = notBlank(str(s, "thumbnail")) ? str(s, "thumbnail") : "https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg";
                        t.sourceUrl = "https://www.youtube.com/watch?v=" + vid;
                        if (s.has("duration") && !s.get("duration").isJsonNull()) t.durationSeconds = s.get("duration").getAsInt();
                        if (notBlank(t.title)) out.add(t);
                    }
                    if (!out.isEmpty()) return out;
                }
            } catch (Exception ignored) { }
        }

        // 2. Fallback: scrape YouTube playlist page for videoIds + titles
        try {
            String html = get("https://www.youtube.com/playlist?list=" + enc(listId));
            Pattern itemRx = Pattern.compile("\"playlistVideoRenderer\":\\{\"videoId\":\"([A-Za-z0-9_-]{11})\".*?\"title\":\\{\"runs\":\\[\\{\"text\":\"([^\"]+)\"", Pattern.DOTALL);
            Matcher im = itemRx.matcher(html);
            Set<String> seen = new HashSet<>();
            while (im.find() && out.size() < 200) {
                String vid = im.group(1);
                if (!seen.add(vid)) continue;
                Track t = new Track();
                t.id = vid;
                t.provider = "YouTube";
                t.title = im.group(2).replace("\\u0026", "&").replace("\\\"", "\"");
                t.artist = "YouTube Music";
                t.artworkUrl = "https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg";
                t.sourceUrl = "https://www.youtube.com/watch?v=" + vid;
                out.add(t);
            }
        } catch (Exception ignored) { }

        return out;
    }

    public static Track resolveUrl(String url) {
        if (SpotifyYouTubeMatcher.isSpotifyUrl(url)) {
            if (SpotifyYouTubeMatcher.isSpotifyCollectionUrl(url)) {
                PlaylistInfo pi = SpotifyYouTubeMatcher.resolveSpotifyCollection(url);
                Track t = new Track();
                t.sourceUrl = url;
                t.title = pi.title;
                t.artist = pi.tracks.size() + " tracks  ·  Spotify";
                t.provider = "Spotify Playlist";
                if (!pi.tracks.isEmpty()) t.artworkUrl = pi.tracks.get(0).artworkUrl;
                return t;
            }
            Track sp = SpotifyYouTubeMatcher.resolveSpotifyTrack(url);
            if (sp != null) return sp;
        }
        Track t = new Track();
        t.sourceUrl = url;
        t.title = url;
        t.artist = "Direct Link";
        t.provider = "URL";
        if (isPlaylistUrl(url)) {
            Matcher pm = YT_PLAYLIST_ID.matcher(url);
            if (pm.find()) {
                PlaylistInfo pi = resolveYouTubePlaylistInnerTube(pm.group(1));
                if (!pi.tracks.isEmpty()) {
                    t.title = pi.title;
                    t.artist = pi.tracks.size() + " tracks  ·  YouTube Playlist";
                    t.provider = "Playlist";
                    t.artworkUrl = pi.tracks.get(0).artworkUrl;
                    return t;
                }
            }
        }
        Matcher m = YT_ID.matcher(url);
        if (m.find()) {
            String vid = m.group(1);
            t.id = vid;
            t.provider = "YouTube";
            t.artworkUrl = "https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg";
            for (String base : PIPED) {
                try {
                    JsonObject o = JsonParser.parseString(get(base + "/streams/" + vid)).getAsJsonObject();
                    String title = str(o, "title");
                    if (notBlank(title)) {
                        t.title = title;
                        t.artist = str(o, "uploader");
                        String thumb = str(o, "thumbnailUrl");
                        if (notBlank(thumb)) t.artworkUrl = thumb;
                        if (o.has("duration") && !o.get("duration").isJsonNull()) {
                            t.durationSeconds = o.get("duration").getAsInt();
                        }
                        return t;
                    }
                } catch (Exception ignored) { }
            }
            try {
                JsonObject o = JsonParser.parseString(
                        get("https://www.youtube.com/oembed?url=" + enc(url) + "&format=json")).getAsJsonObject();
                String title = str(o, "title");
                if (notBlank(title)) t.title = title;
                String author = str(o, "author_name");
                if (notBlank(author)) t.artist = author;
                String thumb = str(o, "thumbnail_url");
                if (notBlank(thumb)) t.artworkUrl = thumb;
            } catch (Exception ignored) { }
        }
        return t;
    }

    private static String key(Track t) {
        return (t.title + "|" + t.artist).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9|]", "");
    }

    private static List<Track> searchDeezer(String q) {
        List<Track> list = new ArrayList<>();
        try {
            JsonArray data = JsonParser.parseString(get("https://api.deezer.com/search?limit=18&q=" + enc(q)))
                    .getAsJsonObject().getAsJsonArray("data");
            if (data == null) return list;
            for (JsonElement el : data) {
                JsonObject o = el.getAsJsonObject();
                Track t = new Track();
                t.id = "dz:" + str(o, "id");
                t.provider = "Deezer";
                t.title = str(o, "title");
                t.durationSeconds = o.has("duration") ? o.get("duration").getAsInt() : 0;
                if (o.has("artist")) t.artist = str(o.getAsJsonObject("artist"), "name");
                if (o.has("album")) {
                    JsonObject al = o.getAsJsonObject("album");
                    t.album = str(al, "title");
                    t.artworkUrl = !str(al, "cover_xl").isEmpty() ? str(al, "cover_xl") : str(al, "cover_big");
                }
                if (!t.title.isEmpty()) list.add(t);
            }
        } catch (Exception ignored) { }
        return list;
    }

    private static List<Track> searchItunes(String q) {
        List<Track> list = new ArrayList<>();
        try {
            JsonArray res = JsonParser.parseString(get("https://itunes.apple.com/search?media=music&entity=song&limit=15&term=" + enc(q)))
                    .getAsJsonObject().getAsJsonArray("results");
            if (res == null) return list;
            for (JsonElement el : res) {
                JsonObject o = el.getAsJsonObject();
                Track t = new Track();
                t.id = "it:" + str(o, "trackId");
                t.provider = "iTunes";
                t.title = str(o, "trackName");
                t.artist = str(o, "artistName");
                t.album = str(o, "collectionName");
                t.artworkUrl = str(o, "artworkUrl100").replace("100x100bb", "1000x1000bb");
                t.durationSeconds = o.has("trackTimeMillis") ? o.get("trackTimeMillis").getAsInt() / 1000 : 0;
                if (!t.title.isEmpty()) list.add(t);
            }
        } catch (Exception ignored) { }
        return list;
    }

    // ── Lyrics (Word-by-Word Enhanced LRC first via SmartLyricsRetriever, then LRCLIB/Netease fallback) ──
    public static Lyrics fetchLyrics(Track t) {
        if (t == null || !notBlank(t.title)) return new Lyrics();
        try {
            String smart = xime.media.music.lyrics.SmartLyricsRetriever.fetchLyrics(
                    t.title, t.artist, t.album, t.durationSeconds);
            if (notBlank(smart)) {
                Lyrics l = new Lyrics();
                l.synced = smart.trim();
                l.plain = strip(smart);
                return l;
            }
        } catch (Throwable ignored) { }

        Lyrics l = lrclibExact(t);
        if (l.hasAny()) return l;
        l = lrclibSearch(t);
        if (l.hasAny()) return l;
        return netease(t);
    }

    private static Lyrics parseLrclib(JsonObject o) {
        Lyrics l = new Lyrics();
        l.synced = str(o, "syncedLyrics");
        l.plain = str(o, "plainLyrics");
        l.instrumental = o.has("instrumental") && !o.get("instrumental").isJsonNull() && o.get("instrumental").getAsBoolean();
        if (!notBlank(l.synced)) l.synced = null;
        if (!notBlank(l.plain)) l.plain = l.synced != null ? strip(l.synced) : null;
        return l;
    }

    private static Lyrics lrclibExact(Track t) {
        try {
            StringBuilder u = new StringBuilder("https://lrclib.net/api/get?track_name=").append(enc(t.title))
                    .append("&artist_name=").append(enc(t.artist));
            if (notBlank(t.album)) u.append("&album_name=").append(enc(t.album));
            if (t.durationSeconds >= 1 && t.durationSeconds <= 3600) u.append("&duration=").append(t.durationSeconds);
            return parseLrclib(JsonParser.parseString(get(u.toString())).getAsJsonObject());
        } catch (Exception e) { return new Lyrics(); }
    }

    private static Lyrics lrclibSearch(Track t) {
        try {
            JsonArray arr = JsonParser.parseString(get("https://lrclib.net/api/search?q=" + enc(t.title + " " + t.artist))).getAsJsonArray();
            Lyrics best = new Lyrics();
            int bestScore = Integer.MIN_VALUE;
            for (JsonElement el : arr) {
                JsonObject o = el.getAsJsonObject();
                Lyrics l = parseLrclib(o);
                if (!l.hasAny()) continue;
                int score = l.synced != null ? 100 : 0;
                if (t.durationSeconds > 0 && o.has("duration") && !o.get("duration").isJsonNull()) {
                    double diff = Math.abs(o.get("duration").getAsDouble() - t.durationSeconds);
                    score += diff <= 3 ? 40 : diff <= 8 ? 20 : -(int) Math.min(50, diff);
                }
                if (score > bestScore) { bestScore = score; best = l; }
            }
            return best;
        } catch (Exception e) { return new Lyrics(); }
    }

    private static Lyrics netease(Track t) {
        try {
            JsonObject res = JsonParser.parseString(get("https://music.163.com/api/search/get?type=1&limit=3&s=" + enc(t.title + " " + t.artist)))
                    .getAsJsonObject().getAsJsonObject("result");
            JsonArray songs = res == null ? null : res.getAsJsonArray("songs");
            if (songs == null || songs.size() == 0) return new Lyrics();
            long id = songs.get(0).getAsJsonObject().get("id").getAsLong();
            JsonObject lrc = JsonParser.parseString(get("https://music.163.com/api/song/lyric?lv=1&kv=1&tv=-1&id=" + id))
                    .getAsJsonObject().getAsJsonObject("lrc");
            Lyrics l = new Lyrics();
            if (lrc != null && notBlank(str(lrc, "lyric"))) { l.synced = str(lrc, "lyric").trim(); l.plain = strip(l.synced); }
            return l;
        } catch (Exception e) { return new Lyrics(); }
    }

    private static String strip(String lrc) {
        StringBuilder sb = new StringBuilder();
        for (String line : lrc.split("\n")) {
            String s = TS.matcher(line).replaceAll("").trim();
            if (!s.isEmpty()) sb.append(s).append('\n');
        }
        return sb.toString().trim();
    }

    // ── Download ──
    /** @return the saved audio file; sidecar .lrc / cover are written next to it. */
    public static File download(Track t, Options opt, Progress cb) throws Exception {
        return download(null, t, opt, cb);
    }

    /** yt-dlp's YouTube search returns nothing for queries containing the literal word ("fuck, i'm lonely"); the censored form finds it. */
    private static String maskProfanity(String q) {
        return q.replaceAll("\\b([fF])[uU]([cC][kK]\\w*)", "$1*$2");
    }

    private static YoutubeDLRequest buildYtDlpAudioRequest(Context ctx, String target, String outTemplate, String bitrate,
                                                           Options opt, String ytExtractorArgs, boolean allowAria2c) {
        DownloadSettings ds = ctx != null ? DownloadSettings.load(ctx) : new DownloadSettings();
        YoutubeDLRequest req = new YoutubeDLRequest(target);
        boolean isSoundCloud = target != null && (target.startsWith("scsearch") || target.startsWith("ytsearch5"));
        if (isSoundCloud) {
            req.addOption("--ignore-errors");
            req.addOption("--max-downloads", "1");
        } else {
            req.addOption("--no-playlist");
        }
        req.addOption("--no-overwrites");
        req.addOption("--retries", "3");
        req.addOption("--fragment-retries", "3");
        if (!ds.detailedOutput) req.addOption("--no-warnings");
        if (notBlank(ytExtractorArgs)) {
            req.addOption("--extractor-args", ytExtractorArgs);
        }
        req.addOption("-f", "bestaudio[protocol^=http][ext=m4a]/bestaudio[protocol^=http][ext=webm]/bestaudio/best");
        req.addOption("-x");
        if (opt.convertFormat != null && !opt.convertFormat.equalsIgnoreCase("none")) {
            req.addOption("--audio-format", opt.convertFormat.toLowerCase(Locale.ROOT));
        } else if (opt.audioFormat != null && !opt.audioFormat.equalsIgnoreCase("default")) {
            req.addOption("--audio-format", opt.audioFormat.toLowerCase(Locale.ROOT));
        }
        req.addOption("--audio-quality", bitrate);
        req.addOption("--embed-metadata");
        if (opt.saveCover) req.addOption("--embed-thumbnail");
        if (ds.mergeMultipleAudioStreams) req.addOption("--audio-multistreams");
        if (ds.formatSortingEnabled && notBlank(ds.formatSorting)) {
            req.addOption("-S", ds.formatSorting);
        }
        if (ds.restrictFilenames) req.addOption("--restrict-filenames");
        boolean isYtTarget = target != null && (target.contains("youtube.com") || target.contains("youtu.be") || target.startsWith("ytsearch"));
        if (ds.sponsorBlock) {
            req.addOption("--sponsorblock-remove", "default,music_offtopic,intro,outro");
        } else if (isYtTarget) {
            // Force-remove non-music video intros & outros on YouTube to match Spotify studio audio
            req.addOption("--sponsorblock-remove", "music_offtopic,intro,outro");
        }
        if (ds.downloadArchive && ctx != null) {
            File arch = new File(ctx.getFilesDir(), "download_archive.txt");
            req.addOption("--download-archive", arch.getAbsolutePath());
        }
        if (ds.rateLimitEnabled && ds.rateLimitKbps > 0) {
            req.addOption("--limit-rate", ds.rateLimitKbps + "K");
        }
        if (ds.proxyEnabled && notBlank(ds.proxyUrl)) {
            req.addOption("--proxy", ds.proxyUrl);
        }
        if (ds.multiThreadedDownload && ds.concurrentFragments > 1) {
            req.addOption("-N", String.valueOf(ds.concurrentFragments));
        }
        if (ds.forceIpv4) req.addOption("-4");
        if (ds.cookiesEnabled && notBlank(ds.cookiesPath) && new File(ds.cookiesPath).isFile()) {
            req.addOption("--cookies", ds.cookiesPath);
        }
        // Never use aria2c on SoundCloud (HLS m3u8) or after an ffprobe/corrupt-input failure
        if (allowAria2c && !isSoundCloud && opt.useAria2c && aria2Ready) {
            req.addOption("--downloader", "libaria2c.so");
            req.addOption("--downloader-args", "aria2c:-x 8 -s 8 -k 1M");
        }
        if (notBlank(opt.customArgs)) {
            for (String tok : opt.customArgs.trim().split("\\s+")) {
                if (!tok.isEmpty()) req.addOption(tok);
            }
        }
        req.addOption("-o", outTemplate);
        return req;
    }

    private static void cleanupStemFiles(File dir, String stem) {
        if (dir == null || !dir.isDirectory() || stem == null) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.getName().startsWith(stem + ".")) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    public static File download(Context ctx, Track t, Options opt, Progress cb) throws Exception {
        if (ctx != null) initYtDlp(ctx);
        DownloadSettings ds = ctx != null ? DownloadSettings.load(ctx) : new DownloadSettings();
        if (notBlank(ds.audioFolder)) {
            File baseDir = new File(ds.audioFolder);
            if (ds.saveToSubdirectory && notBlank(t.artist)) {
                baseDir = new File(baseDir, sanitize(t.artist));
            }
            opt.outputDir = baseDir;
        }
        //noinspection ResultOfMethodCallIgnored
        opt.outputDir.mkdirs();
        if (ds.privateDirectory) {
            try {
                File nomedia = new File(opt.outputDir, ".nomedia");
                if (!nomedia.exists()) //noinspection ResultOfMethodCallIgnored
                    nomedia.createNewFile();
            } catch (Exception ignored) { }
        }

        // Prefer embedded yt-dlp + FFmpeg + aria2c with JS-runtime-free YouTube clients (android_vr / ios / tv_embedded)
        // and SoundCloud / audio-mirror fallback for age-restricted or JS-gated tracks (e.g. explicit titles).
        String ytDlpError = null;
        if (ytDlpReady && (notBlank(t.sourceUrl) || notBlank(t.title))) {
            String base = sanitize(t.artist.isEmpty() ? t.title : t.artist + " - " + t.title);
            String targetExt = (opt.convertFormat != null && !opt.convertFormat.equalsIgnoreCase("none"))
                    ? opt.convertFormat.toLowerCase(Locale.ROOT)
                    : ((opt.audioFormat != null && !opt.audioFormat.equalsIgnoreCase("default")) ? opt.audioFormat.toLowerCase(Locale.ROOT) : "m4a");
            File targetPlaceholder = unique(new File(opt.outputDir, base + "." + targetExt));
            String stemPath = targetPlaceholder.getPath().substring(0, targetPlaceholder.getPath().lastIndexOf('.'));
            String outTemplate = stemPath + ".%(ext)s";
            String bitrate = opt.quality == 0 ? "0" : opt.quality == 1 ? "320K" : opt.quality == 2 ? "256K" : opt.quality == 3 ? "192K" : "128K";

            String query = (notBlank(t.artist) && !"YouTube Music".equalsIgnoreCase(t.artist) && !"Direct Link".equalsIgnoreCase(t.artist))
                    ? (t.artist + " - " + t.title)
                    : t.title;
            // Clean "- Topic" suffix from YouTube auto-generated artist names for cleaner SoundCloud/mirror searches
            query = query.replace(" - Topic", "").trim();

            // Force-resolve Spotify links OR find clean Spotify-version YouTube Music studio audio
            // (rejecting Edit, Cover, Remix, Extended, Karaoke, Mashup, and Video Intro/Outro)
            String resolvedSource = t.sourceUrl;
            if (SpotifyYouTubeMatcher.isSpotifyUrl(resolvedSource)) {
                cb.onProgress(5, "Matching Spotify track on YouTube Music...");
                if (!notBlank(t.title) || t.title.startsWith("http")) {
                    Track sp = SpotifyYouTubeMatcher.resolveSpotifyTrack(resolvedSource);
                    if (sp != null) {
                        t.title = sp.title;
                        t.artist = sp.artist;
                        t.album = sp.album;
                        t.durationSeconds = sp.durationSeconds;
                        if (notBlank(sp.artworkUrl)) t.artworkUrl = sp.artworkUrl;
                        resolvedSource = sp.sourceUrl;
                    }
                } else {
                    String ytClean = SpotifyYouTubeMatcher.findBestCleanYouTubeUrl(t);
                    resolvedSource = notBlank(ytClean) ? ytClean : "";
                }
                if (SpotifyYouTubeMatcher.isSpotifyUrl(resolvedSource)) resolvedSource = "";
            } else if (!notBlank(resolvedSource) || (!resolvedSource.contains("music.youtube.com")
                    && (SpotifyYouTubeMatcher.isVideoVersionTitle(t.title, "") || SpotifyYouTubeMatcher.isBannedVersionTitle(t.title, "")))) {
                cb.onProgress(5, "Finding clean Spotify-version audio on YouTube Music...");
                String ytClean = SpotifyYouTubeMatcher.findBestCleanYouTubeUrl(t);
                if (notBlank(ytClean)) {
                    resolvedSource = ytClean;
                }
            }

            List<String[]> strategies = new ArrayList<>();
            if (notBlank(resolvedSource)) {
                // yt-dlp's default clients first: android_vr streams now return HTTP 403 (checked 2026-12-08).
                strategies.add(new String[]{resolvedSource, "", "Downloading clean studio audio..."});
                strategies.add(new String[]{resolvedSource, "youtube:player_client=android_vr,mweb,android", "Retrying with alternate client..."});
                // Age-restricted uploads ("Sign in to confirm your age") need an account: look for another upload of the song.
                if (notBlank(query) && !query.startsWith("http")) {
                    strategies.add(new String[]{"ytsearch5:" + maskProfanity(query) + " official audio", "youtube:player_client=default,tv_embedded,android_vr", "Source needs sign-in, trying another upload..."});
                }
            }
            if (notBlank(query) && !query.startsWith("http") && !notBlank(resolvedSource)) {
                strategies.add(new String[]{"ytsearch1:" + maskProfanity(query) + " Topic", "", "Searching official Topic audio..."});
                strategies.add(new String[]{"ytsearch1:" + maskProfanity(query) + " official audio", "", "Searching official studio audio..."});
                strategies.add(new String[]{"scsearch3:" + query, "", "Trying SoundCloud mirror..."});
            }

            boolean triedUpdate = false;
            boolean allowAria2c = opt.useAria2c;
            String stemName = new File(stemPath).getName();
            for (int i = 0; i < strategies.size(); i++) {
                String[] st = strategies.get(i);
                Exception runEx = null;
                cleanupStemFiles(opt.outputDir, stemName);
                try {
                    cb.onProgress(10 + i * 5, st[2]);
                    YoutubeDLRequest req = buildYtDlpAudioRequest(ctx, st[0], outTemplate, bitrate, opt, st[1], allowAria2c);
                    YoutubeDL.getInstance().execute(req, st[0] + "#" + i, null);
                } catch (Exception e) {
                    runEx = e;
                }

                String errMsg = runEx != null && runEx.getMessage() != null ? runEx.getMessage() : "";
                boolean isCorruptInputErr = errMsg.contains("ffprobe")
                        || errMsg.contains("Invalid data found")
                        || errMsg.contains("Error opening input");

                // Note: yt-dlp exits with code 101 ("Maximum number of downloads reached") when
                // --max-downloads 1 succeeds on scsearch3:, causing YoutubeDL.execute() to throw
                // even though the audio file was downloaded and converted cleanly.
                // Never accept a file if ffprobe/ffmpeg reported invalid/corrupt input!
                File saved = !isCorruptInputErr
                        ? ((targetPlaceholder.isFile() && targetPlaceholder.length() > 1024)
                            ? targetPlaceholder
                            : findByStem(opt.outputDir, stemName))
                        : null;
                if (saved != null && saved.isFile() && saved.length() > 1024) {
                    cb.onProgress(86, "Processing audio...");
                    String savedStem = saved.getPath().substring(0, saved.getPath().lastIndexOf('.'));
                    if (opt.fetchLyrics && (opt.saveLrc || opt.embedLyrics)) {
                        cb.onProgress(92, "Fetching lyrics...");
                        Lyrics l = fetchLyrics(t);
                        if (l.hasAny()) {
                            String body = l.instrumental ? "[au: instrumental]\n" : notBlank(l.synced) ? l.synced : l.plain;
                            if (opt.saveLrc) {
                                String ext = l.instrumental || notBlank(l.synced) ? ".lrc" : ".txt";
                                try (OutputStream o = new FileOutputStream(savedStem + ext)) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
                            }
                            if (opt.embedLyrics) {
                                cb.onProgress(96, "Embedding lyrics...");
                                embedLyricsTag(ctx, saved, body);
                            }
                        }
                    }
                    cb.onProgress(100, "Completed");
                    return saved;
                }

                cleanupStemFiles(opt.outputDir, stemName);
                if (runEx != null) {
                    ytDlpError = runEx.getMessage();
                    Log.w("MusicDownloader", "yt-dlp strategy " + i + " failed: " + ytDlpError);
                    // aria2c also fails outright on streams YouTube refuses it (exit 22 = HTTP 403); yt-dlp's own
                    // downloader sends the headers those streams need.
                    if ((isCorruptInputErr || errMsg.contains("aria2c")) && allowAria2c) {
                        // Retry immediately with yt-dlp's native downloader (aria2c can corrupt HLS/throttled streams)
                        allowAria2c = false;
                        cb.onProgress(10 + i * 5, "Retrying with native downloader...");
                        i--;
                        continue;
                    }
                    if (!triedUpdate && ctx != null && forceUpdateYtDlp(ctx)) {
                        triedUpdate = true;
                        cb.onProgress(8, "Updating yt-dlp...");
                        i--; // retry same strategy after updating yt-dlp
                    }
                }
            }
        }

        cb.onProgress(3, "Finding audio stream...");
        String[] stream = findStream(t, opt.quality); // {url, ext}
        if (stream == null) throw new IOException(notBlank(ytDlpError) ? ytDlpError : "No audio stream found for this track");

        String base = sanitize(t.artist.isEmpty() ? t.title : t.artist + " - " + t.title);
        File audio = unique(new File(opt.outputDir, base + "." + stream[1]));
        File part = new File(audio.getPath() + ".part");
        Request.Builder dlReq = new Request.Builder().url(stream[0]);
        if (stream.length > 2 && notBlank(stream[2])) dlReq.header("User-Agent", stream[2]);
        try (Response r = HTTP.newCall(dlReq.build()).execute()) {
            if (!r.isSuccessful() || r.body() == null) throw new IOException("Download failed (HTTP " + r.code() + ")");
            long total = r.body().contentLength();
            try (InputStream in = r.body().byteStream(); OutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[65536];
                long read = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    read += n;
                    if (total > 0) cb.onProgress(5 + (int) (read * 80 / total), "Downloading audio...");
                }
            }
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw e;
        }
        if (!part.renameTo(audio)) throw new IOException("Could not save " + audio.getName());
        String stem = audio.getPath().substring(0, audio.getPath().lastIndexOf('.'));

        if (opt.fetchLyrics && (opt.saveLrc || opt.embedLyrics)) {
            cb.onProgress(88, "Fetching lyrics...");
            Lyrics l = fetchLyrics(t);
            if (l.hasAny()) {
                String body = l.instrumental ? "[au: instrumental]\n" : notBlank(l.synced) ? l.synced : l.plain;
                if (opt.saveLrc) {
                    String ext = l.instrumental || notBlank(l.synced) ? ".lrc" : ".txt";
                    try (OutputStream o = new FileOutputStream(stem + ext)) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
                }
                if (opt.embedLyrics) {
                    cb.onProgress(91, "Embedding lyrics...");
                    embedLyricsTag(ctx, audio, body);
                }
            }
        }
        if (opt.saveCover && notBlank(t.artworkUrl)) {
            cb.onProgress(94, "Saving cover art...");
            try (Response r = HTTP.newCall(new Request.Builder().url(t.artworkUrl).build()).execute()) {
                if (r.isSuccessful() && r.body() != null)
                    try (OutputStream o = new FileOutputStream(stem + ".jpg")) { o.write(r.body().bytes()); }
            } catch (Exception ignored) { }
        }
        cb.onProgress(100, "Completed");
        return audio;
    }

    private static final MediaType JSON_MT = MediaType.get("application/json; charset=utf-8");

    private static JsonObject innerTubePlayer(String videoId, String clientName, String clientVersion, String ua) {
        try {
            String body = "{\"videoId\":\"" + videoId + "\",\"context\":{\"client\":{\"clientName\":\""
                    + clientName + "\",\"clientVersion\":\"" + clientVersion
                    + "\",\"hl\":\"en\",\"gl\":\"US\"}},\"contentCheckOk\":true,\"racyCheckOk\":true}";
            Request req = new Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                    .header("User-Agent", ua)
                    .header("Content-Type", "application/json")
                    .post(RequestBody.create(body, JSON_MT))
                    .build();
            try (Response r = HTTP.newCall(req).execute()) {
                if (!r.isSuccessful() || r.body() == null) return null;
                return JsonParser.parseString(r.body().string()).getAsJsonObject();
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static String searchYouTubeInnerTube(String query) {
        try {
            String escaped = query.replace("\\", "\\\\").replace("\"", "\\\"");
            String body = "{\"query\":\"" + escaped + "\",\"context\":{\"client\":{\"clientName\":\"WEB\",\"clientVersion\":\"2.20241101.00.00\",\"hl\":\"en\",\"gl\":\"US\"}}}";
            Request req = new Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Content-Type", "application/json")
                    .post(RequestBody.create(body, JSON_MT))
                    .build();
            try (Response r = HTTP.newCall(req).execute()) {
                if (!r.isSuccessful() || r.body() == null) return null;
                String json = r.body().string();
                Matcher m = Pattern.compile("\"videoId\":\"([A-Za-z0-9_-]{11})\"").matcher(json);
                return m.find() ? m.group(1) : null;
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static String[] fetchInnerTubeAudio(String videoId, int quality) {
        String[][] clients = {
                {"ANDROID_VR", "1.60.19", "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"},
                {"IOS", "19.29.1", "com.google.ios.youtube/19.29.1 (iPhone16,2; U; CPU iOS 17_5_1 like Mac OS X;)"},
                {"ANDROID", "19.29.37", "com.google.android.youtube/19.29.37 (Linux; U; Android 14) gzip"}
        };
        for (String[] cl : clients) {
            JsonObject root = innerTubePlayer(videoId, cl[0], cl[1], cl[2]);
            if (root == null || !root.has("streamingData")) continue;
            JsonObject sd = root.getAsJsonObject("streamingData");
            JsonArray formats = sd.has("adaptiveFormats") ? sd.getAsJsonArray("adaptiveFormats") : null;
            if (formats == null) continue;
            List<JsonObject> audio = new ArrayList<>();
            for (JsonElement el : formats) {
                JsonObject f = el.getAsJsonObject();
                String mime = str(f, "mimeType");
                if (mime.startsWith("audio/") && notBlank(str(f, "url"))) {
                    audio.add(f);
                }
            }
            if (audio.isEmpty()) continue;
            audio.sort((a, b) -> Integer.compare(
                    b.has("bitrate") ? b.get("bitrate").getAsInt() : 0,
                    a.has("bitrate") ? a.get("bitrate").getAsInt() : 0));
            JsonObject pick = audio.get(Math.min(quality, audio.size() - 1));
            String mime = str(pick, "mimeType");
            return new String[]{str(pick, "url"), mime.contains("webm") ? "webm" : "m4a", cl[2]};
        }
        return null;
    }

    private static String[] findStream(Track t, int quality) {
        String id = youTubeId(t.sourceUrl);
        if (id == null) {
            id = SpotifyYouTubeMatcher.findBestCleanYouTubeId(t);
        }
        if (id == null) {
            id = searchYouTubeInnerTube(t.artist.isEmpty() ? t.title : (t.artist + " " + t.title + " Topic"));
        }
        if (id != null) {
            String[] directStream = fetchInnerTubeAudio(id, quality);
            if (directStream != null) return directStream;
        }
        for (String inst : PIPED) {
            try {
                String pid = id;
                if (pid == null) {
                    JsonArray items = JsonParser.parseString(get(inst + "/search?filter=music_songs&q=" + enc(t.artist + " " + t.title)))
                            .getAsJsonObject().getAsJsonArray("items");
                    if (items == null || items.size() == 0) continue;
                    pid = youTubeId(str(items.get(0).getAsJsonObject(), "url"));
                }
                if (pid == null) continue;
                JsonArray streams = JsonParser.parseString(get(inst + "/streams/" + pid)).getAsJsonObject().getAsJsonArray("audioStreams");
                if (streams == null || streams.size() == 0) continue;
                List<JsonObject> sorted = new ArrayList<>();
                for (JsonElement e : streams) if (notBlank(str(e.getAsJsonObject(), "url"))) sorted.add(e.getAsJsonObject());
                sorted.sort((a, b) -> Integer.compare(b.has("bitrate") ? b.get("bitrate").getAsInt() : 0, a.has("bitrate") ? a.get("bitrate").getAsInt() : 0));
                if (sorted.isEmpty()) continue;
                JsonObject pick = sorted.get(Math.min(quality, sorted.size() - 1));
                String mime = str(pick, "mimeType");
                return new String[]{str(pick, "url"), mime.contains("webm") ? "webm" : "m4a", "Musify/1.0"};
            } catch (Exception ignored) { }
        }
        return null;
    }

    private static String youTubeId(String url) {
        if (!notBlank(url)) return null;
        Matcher m = Pattern.compile("(?:v=|youtu\\.be/|shorts/)([A-Za-z0-9_-]{11})").matcher(url);
        return m.find() ? m.group(1) : null;
    }

    private static String sanitize(String s) {
        String c = s.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return c.isEmpty() ? "track" : c.length() > 120 ? c.substring(0, 120) : c;
    }

    private static File findByStem(File dir, String stem) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (!f.isFile()) continue;
            String n = f.getName();
            if (n.startsWith(stem + ".") && !n.endsWith(".part") && !n.endsWith(".jpg") && !n.endsWith(".webp") && !n.endsWith(".lrc")) {
                return f;
            }
        }
        return null;
    }

    private static void embedLyricsTag(Context ctx, File audioFile, String lyrics) {
        if (ctx == null || audioFile == null || !audioFile.isFile() || !notBlank(lyrics)) return;
        File ffmpegBin = new File(ctx.getApplicationInfo().nativeLibraryDir, "libffmpeg.so");
        if (!ffmpegBin.isFile()) return;
        String name = audioFile.getName();
        int dot = name.lastIndexOf('.');
        String ext = dot > 0 ? name.substring(dot) : ".m4a";
        File tmp = new File(audioFile.getParentFile(), ".embed_" + System.nanoTime() + ext);
        try {
            List<String> cmd = new ArrayList<>();
            cmd.add(ffmpegBin.getAbsolutePath());
            cmd.add("-y");
            cmd.add("-i");
            cmd.add(audioFile.getAbsolutePath());
            cmd.add("-map");
            cmd.add("0");
            cmd.add("-c");
            cmd.add("copy");
            if (ext.equalsIgnoreCase(".mp3")) {
                cmd.add("-id3v2_version");
                cmd.add("3");
            }
            cmd.add("-metadata");
            cmd.add("lyrics=" + lyrics);
            cmd.add("-metadata");
            cmd.add("LYRICS=" + lyrics);
            cmd.add(tmp.getAbsolutePath());
            ProcessBuilder pb = new ProcessBuilder(cmd);
            // libffmpeg.so links against libavdevice.so and the other FFmpeg libraries, which
            // youtubedl-android unpacks outside nativeLibraryDir: without that folder ffmpeg cannot start.
            String ldPath = ctx.getApplicationInfo().nativeLibraryDir;
            File unpackedLib = new File(ctx.getNoBackupFilesDir(), "youtubedl-android/packages/ffmpeg/usr/lib");
            if (unpackedLib.isDirectory()) ldPath = ldPath + ":" + unpackedLib.getAbsolutePath();
            pb.environment().put("LD_LIBRARY_PATH", ldPath);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            try (InputStream is = p.getInputStream()) {
                byte[] buf = new byte[4096];
                while (is.read(buf) != -1) { /* drain */ }
            }
            int rc = p.waitFor();
            if (rc == 0 && tmp.isFile() && tmp.length() > 0) {
                //noinspection ResultOfMethodCallIgnored
                audioFile.delete();
                //noinspection ResultOfMethodCallIgnored
                tmp.renameTo(audioFile);
            } else {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        } catch (Exception e) {
            Log.w("MusicDownloader", "embedLyricsTag failed: " + e.getMessage());
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    private static File unique(File f) {
        if (!f.exists()) return f;
        String p = f.getPath();
        int dot = p.lastIndexOf('.');
        for (int i = 1; ; i++) {
            File c = new File(p.substring(0, dot) + " (" + i + ")" + p.substring(dot));
            if (!c.exists()) return c;
        }
    }
}
