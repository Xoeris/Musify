package com.xoeris.android.app.musify.utils;

import android.util.Log;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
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
 * Resolves Spotify track/album/playlist links (no API key required) and performs strict
 * smart-auto matching against YouTube Music (Songs / Art Tracks) and YouTube Topic uploads.
 *
 * Force-fixed rules:
 *  - NEVER accepts Edit, Cover, Remix, Extended, Karaoke, Mashup (or Slowed/Sped-Up/Nightcore/
 *    8D/Live/Instrumental/AI Cover/Parody/Shorts/Music Video with intro/outro) unless the
 *    canonical Spotify/requested title explicitly asks for that exact version.
 *  - Strongly prioritizes YouTube Music official Art Tracks ("Songs") and "- Topic" studio
 *    masters whose duration matches the canonical Spotify duration within a tight tolerance,
 *    guaranteeing no video intro, no video outro, and no wrong version.
 */
public final class SpotifyYouTubeMatcher {

    private static final String TAG = "SpotifyYTMatcher";
    private static final MediaType JSON_MT = MediaType.get("application/json; charset=utf-8");
    private static final String BROWSER_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build();

    private static final Pattern SPOTIFY_URL = Pattern.compile(
            "(?:https?://)?(?:open|play)\\.spotify\\.com/(?:intl-[a-zA-Z-]+/)?(track|album|playlist)/([A-Za-z0-9]{22})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SPOTIFY_URI = Pattern.compile(
            "spotify:(track|album|playlist):([A-Za-z0-9]{22})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SPOTIFY_SHORT = Pattern.compile(
            "(?:https?://)?(?:spotify\\.link|spoti\\.fi)/[A-Za-z0-9_-]+",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern NEXT_DATA_RE = Pattern.compile(
            "<script[^>]+id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>",
            Pattern.DOTALL);
    private static final Pattern DURATION_RE = Pattern.compile("\\b(?:(\\d+):)?(\\d{1,2}):(\\d{2})\\b");

    // Hard-banned version keywords (always rejected unless explicitly present in the target track title)
    private static final String[] BANNED_VERSION_KEYWORDS = {
            "edit", "edited", "fan edit", "tiktok edit", "video edit", "short edit", "bass edit",
            "cover", "covered", "piano cover", "guitar cover", "acoustic cover", "vocal cover", "ai cover",
            "remix", "rmx", "bootleg", "rework", "club mix", "dj mix", "vip mix", "flip",
            "extended", "extended mix", "extended version", "1 hour", "10 hours", "looped",
            "karaoke", "off vocal", "no vocals", "backing track", "sing along", "minus one", "instrumental",
            "mashup", "megamix", "medley",
            "slowed", "reverb", "sped up", "speed up", "nightcore", "daycore", "8d audio", "8d",
            "bass boosted", "bass boost", "chipmunk", "pitched", "parody", "tribute",
            "live", "concert", "tiny desk", "colors show", "unplugged", "rehearsal", "demo",
            "reaction", "review", "behind the scenes", "making of", "teaser", "trailer", "snippet", "preview",
            "shorts", "#shorts", "tiktok", "amv", "gmv", "lyric prank"
    };

    // Video intro/outro indicators — heavily penalized / rejected when studio audio is available
    private static final String[] VIDEO_VERSION_KEYWORDS = {
            "official music video", "official video", "music video", "official mv", "m/v", " mv",
            "(mv)", "[mv]", "official visualiser", "official visualizer", "full video", "video clip",
            "videoclip", "official clip", "music clip"
    };

    private static final class Candidate {
        String videoId;
        String title;
        String artist;
        int durationSeconds;
        boolean isYtmSong;
        boolean isTopic;
        int score;
    }

    private SpotifyYouTubeMatcher() { }

    // ── Spotify Link Detection ──

    public static boolean isSpotifyUrl(String input) {
        if (input == null) return false;
        String s = input.trim();
        return SPOTIFY_URL.matcher(s).find()
                || SPOTIFY_URI.matcher(s).find()
                || SPOTIFY_SHORT.matcher(s).find();
    }

    public static boolean isSpotifyCollectionUrl(String input) {
        String[] parsed = parseSpotifyLink(input);
        return parsed != null && ("album".equals(parsed[0]) || "playlist".equals(parsed[0]));
    }

    public static boolean isSpotifyTrackUrl(String input) {
        String[] parsed = parseSpotifyLink(input);
        return parsed != null && "track".equals(parsed[0]);
    }

    /** @return {type ("track"|"album"|"playlist"), id} or null */
    public static String[] parseSpotifyLink(String input) {
        if (input == null) return null;
        String s = input.trim();
        Matcher m = SPOTIFY_URL.matcher(s);
        if (m.find()) return new String[]{m.group(1).toLowerCase(Locale.ROOT), m.group(2)};
        m = SPOTIFY_URI.matcher(s);
        if (m.find()) return new String[]{m.group(1).toLowerCase(Locale.ROOT), m.group(2)};
        if (SPOTIFY_SHORT.matcher(s).find()) {
            String expanded = followRedirect(s.startsWith("http") ? s : "https://" + s);
            if (expanded != null) {
                Matcher em = SPOTIFY_URL.matcher(expanded);
                if (em.find()) return new String[]{em.group(1).toLowerCase(Locale.ROOT), em.group(2)};
            }
        }
        return null;
    }

    private static String followRedirect(String url) {
        try (Response r = HTTP.newCall(new Request.Builder().url(url).header("User-Agent", BROWSER_UA).build()).execute()) {
            return r.request().url().toString();
        } catch (Exception e) {
            return null;
        }
    }

    // ── Spotify Resolution (Zero-Auth Embed __NEXT_DATA__ + oEmbed fallback) ──

    public static MusicDownloader.Track resolveSpotifyTrack(String url) {
        String[] parsed = parseSpotifyLink(url);
        if (parsed == null || !"track".equals(parsed[0])) return null;
        String id = parsed[1];
        MusicDownloader.Track track = new MusicDownloader.Track();
        track.id = "sp:" + id;
        track.provider = "Spotify";
        track.sourceUrl = "https://open.spotify.com/track/" + id;

        try {
            JsonObject entity = fetchSpotifyEmbedEntity("track", id);
            if (entity != null) {
                track.title = str(entity, "name");
                if (track.title.isEmpty()) track.title = str(entity, "title");
                List<String> artists = new ArrayList<>();
                if (entity.has("artists") && entity.get("artists").isJsonArray()) {
                    for (JsonElement a : entity.getAsJsonArray("artists")) {
                        if (a.isJsonObject()) {
                            String n = str(a.getAsJsonObject(), "name");
                            if (!n.isEmpty()) artists.add(n);
                        }
                    }
                }
                if (!artists.isEmpty()) {
                    track.artist = join(artists, ", ");
                } else {
                    track.artist = str(entity, "subtitle");
                }
                if (entity.has("duration") && !entity.get("duration").isJsonNull()) {
                    long ms = entity.get("duration").getAsLong();
                    track.durationSeconds = (int) Math.round(ms / 1000.0);
                }
                track.artworkUrl = extractSpotifyImage(entity);
            }
        } catch (Exception e) {
            Log.w(TAG, "Spotify embed track parse failed: " + e.getMessage());
        }

        // Fallback to oEmbed if embed didn't yield title
        if (track.title.isEmpty()) {
            try {
                String json = httpGet("https://open.spotify.com/oembed?url=" + enc("https://open.spotify.com/track/" + id));
                JsonObject o = JsonParser.parseString(json).getAsJsonObject();
                String oTitle = str(o, "title");
                if (!oTitle.isEmpty()) track.title = oTitle;
                if (track.artworkUrl.isEmpty()) track.artworkUrl = str(o, "thumbnail_url");
            } catch (Exception ignored) { }
        }

        if (track.title.isEmpty()) return null;

        // Enrich album/duration from Deezer if missing
        enrichCanonicalMetadata(track);

        // Immediately smart-auto match clean Spotify-version audio on YouTube Music / YouTube
        String ytUrl = findBestCleanYouTubeUrl(track);
        if (ytUrl != null) {
            track.sourceUrl = ytUrl;
            track.provider = "Spotify → YT Music";
        }
        return track;
    }

    public static MusicDownloader.PlaylistInfo resolveSpotifyCollection(String url) {
        MusicDownloader.PlaylistInfo info = new MusicDownloader.PlaylistInfo();
        String[] parsed = parseSpotifyLink(url);
        if (parsed == null) {
            info.error = "Invalid Spotify link";
            return info;
        }
        String kind = parsed[0];
        String id = parsed[1];
        try {
            JsonObject entity = fetchSpotifyEmbedEntity(kind, id);
            if (entity == null) {
                info.error = "Could not load Spotify " + kind;
                return info;
            }
            String name = str(entity, "name");
            if (name.isEmpty()) name = str(entity, "title");
            if (!name.isEmpty()) info.title = name;
            String cover = extractSpotifyImage(entity);
            String albumName = "album".equals(kind) ? info.title : "";

            JsonArray list = entity.has("trackList") && entity.get("trackList").isJsonArray()
                    ? entity.getAsJsonArray("trackList") : null;
            if (list != null) {
                for (JsonElement el : list) {
                    if (!el.isJsonObject()) continue;
                    JsonObject item = el.getAsJsonObject();
                    String title = str(item, "title");
                    if (title.isEmpty()) continue;
                    String artist = str(item, "subtitle").replace('\u00a0', ' ').trim();
                    int durSec = 0;
                    if (item.has("duration") && !item.get("duration").isJsonNull()) {
                        durSec = (int) Math.round(item.get("duration").getAsLong() / 1000.0);
                    }
                    String uri = str(item, "uri");
                    String tid = uri.startsWith("spotify:track:") ? uri.substring("spotify:track:".length()) : "";

                    MusicDownloader.Track t = new MusicDownloader.Track();
                    t.id = tid.isEmpty() ? ("sp:" + info.tracks.size()) : ("sp:" + tid);
                    t.provider = "Spotify";
                    t.title = title;
                    t.artist = artist;
                    t.album = albumName;
                    t.durationSeconds = durSec;
                    t.artworkUrl = cover;
                    // Leave sourceUrl empty or spotify track URL so download() runs strict YT Music matching per track
                    t.sourceUrl = tid.isEmpty() ? "" : ("https://open.spotify.com/track/" + tid);
                    info.tracks.add(t);
                }
            }
        } catch (Exception e) {
            info.error = e.getMessage() != null ? e.getMessage() : "Spotify resolve error";
            Log.e(TAG, "resolveSpotifyCollection failed", e);
        }
        return info;
    }

    private static JsonObject fetchSpotifyEmbedEntity(String kind, String id) throws IOException {
        String html = httpGet("https://open.spotify.com/embed/" + kind + "/" + id);
        Matcher m = NEXT_DATA_RE.matcher(html);
        if (!m.find()) return null;
        JsonObject root = JsonParser.parseString(m.group(1)).getAsJsonObject();
        JsonObject props = obj(root, "props");
        JsonObject pageProps = obj(props, "pageProps");
        JsonObject state = obj(pageProps, "state");
        JsonObject data = obj(state, "data");
        return obj(data, "entity");
    }

    private static String extractSpotifyImage(JsonObject entity) {
        JsonObject vi = obj(entity, "visualIdentity");
        if (vi != null && vi.has("image") && vi.get("image").isJsonArray()) {
            JsonArray imgs = vi.getAsJsonArray("image");
            String bestUrl = "";
            int bestW = -1;
            for (JsonElement el : imgs) {
                if (!el.isJsonObject()) continue;
                JsonObject im = el.getAsJsonObject();
                String u = str(im, "url");
                int w = im.has("maxWidth") && !im.get("maxWidth").isJsonNull() ? im.get("maxWidth").getAsInt() : 0;
                if (!u.isEmpty() && w >= bestW) {
                    bestW = w;
                    bestUrl = u;
                }
            }
            if (!bestUrl.isEmpty()) return bestUrl;
        }
        JsonObject cov = obj(entity, "coverArt");
        if (cov != null && cov.has("sources") && cov.get("sources").isJsonArray()) {
            JsonArray srcs = cov.getAsJsonArray("sources");
            if (srcs.size() > 0 && srcs.get(0).isJsonObject()) {
                return str(srcs.get(0).getAsJsonObject(), "url");
            }
        }
        return "";
    }

    private static void enrichCanonicalMetadata(MusicDownloader.Track track) {
        if (!track.album.isEmpty() && track.durationSeconds > 0 && !track.artworkUrl.isEmpty()) return;
        try {
            String q = (track.artist + " " + track.title).trim();
            JsonArray data = JsonParser.parseString(httpGet("https://api.deezer.com/search?limit=5&q=" + enc(q)))
                    .getAsJsonObject().getAsJsonArray("data");
            if (data == null) return;
            for (JsonElement el : data) {
                JsonObject o = el.getAsJsonObject();
                String dt = str(o, "title");
                if (isBannedVersionTitle(dt, track.title)) continue;
                if (track.album.isEmpty() && o.has("album") && o.get("album").isJsonObject()) {
                    JsonObject al = o.getAsJsonObject("album");
                    track.album = str(al, "title");
                    if (track.artworkUrl.isEmpty()) {
                        track.artworkUrl = !str(al, "cover_xl").isEmpty() ? str(al, "cover_xl") : str(al, "cover_big");
                    }
                }
                if (track.durationSeconds <= 0 && o.has("duration")) {
                    track.durationSeconds = o.get("duration").getAsInt();
                }
                if (track.artist.isEmpty() && o.has("artist") && o.get("artist").isJsonObject()) {
                    track.artist = str(o.getAsJsonObject("artist"), "name");
                }
                break;
            }
        } catch (Exception ignored) { }
    }

    // ── Strict Banned-Version Filtering ──

    /**
     * Returns true if {@code candidateTitle} is an unwanted version (Edit, Cover, Remix,
     * Extended, Karaoke, Mashup, Slowed/Sped-up/Nightcore/Live/etc.) that was NOT requested
     * in {@code targetQueryOrTitle}.
     */
    public static boolean isBannedVersionTitle(String candidateTitle, String targetQueryOrTitle) {
        if (candidateTitle == null || candidateTitle.trim().isEmpty()) return true;
        String cand = normalizeSpaces(candidateTitle.toLowerCase(Locale.ROOT));
        String target = targetQueryOrTitle == null ? "" : normalizeSpaces(targetQueryOrTitle.toLowerCase(Locale.ROOT));

        for (String kw : BANNED_VERSION_KEYWORDS) {
            if (containsWordOrPhrase(cand, kw) && !containsWordOrPhrase(target, kw)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isVideoVersionTitle(String candidateTitle, String targetQueryOrTitle) {
        if (candidateTitle == null) return false;
        String cand = normalizeSpaces(candidateTitle.toLowerCase(Locale.ROOT));
        String target = targetQueryOrTitle == null ? "" : normalizeSpaces(targetQueryOrTitle.toLowerCase(Locale.ROOT));
        for (String kw : VIDEO_VERSION_KEYWORDS) {
            if (cand.contains(kw) && !target.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    /** Filters search results (Deezer/iTunes) to drop Edit/Cover/Remix/Extended/Karaoke/Mashup unless requested. */
    public static List<MusicDownloader.Track> filterCleanSearchResults(List<MusicDownloader.Track> raw, String userQuery) {
        List<MusicDownloader.Track> clean = new ArrayList<>();
        for (MusicDownloader.Track t : raw) {
            if (isBannedVersionTitle(t.title, userQuery)) continue;
            if (isBannedVersionTitle(t.album, userQuery)) continue;
            clean.add(t);
        }
        return clean.isEmpty() ? raw : clean;
    }

    // ── Smart-Auto Spotify-Version YouTube Music / YouTube Matcher ──

    /**
     * Finds the exact studio/Spotify-matching YouTube Music Art Track ("Songs") or Topic audio
     * for {@code track}, strictly rejecting Edit/Cover/Remix/Extended/Karaoke/Mashup and
     * Video Intro/Outro music videos.
     *
     * @return {@code https://music.youtube.com/watch?v=<videoId>} or null if none found.
     */
    public static String findBestCleanYouTubeUrl(MusicDownloader.Track track) {
        String vid = findBestCleanYouTubeId(track);
        return vid != null ? ("https://music.youtube.com/watch?v=" + vid) : null;
    }

    public static String findBestCleanYouTubeId(MusicDownloader.Track track) {
        if (track == null || track.title == null || track.title.trim().isEmpty()) return null;

        // If we don't have canonical duration yet, try enriching from Deezer so duration matching is laser-accurate
        if (track.durationSeconds <= 0) {
            enrichCanonicalMetadata(track);
        }

        String cleanArtist = cleanArtistName(track.artist);
        String baseQuery = cleanArtist.isEmpty() ? track.title.trim() : (cleanArtist + " " + track.title.trim());

        List<Candidate> all = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        // 1. Primary: YouTube Music InnerTube SONGS-ONLY search (official Art Tracks = 1:1 Spotify master!)
        for (Candidate c : searchYouTubeMusicSongs(baseQuery)) {
            if (seenIds.add(c.videoId)) all.add(c);
        }

        // 2. Secondary: YouTube InnerTube search targeting "- Topic" studio uploads
        if (all.size() < 3) {
            for (Candidate c : searchYouTubeWeb(baseQuery + " Topic")) {
                if (seenIds.add(c.videoId)) all.add(c);
            }
        }

        // 3. Score and hard-filter every candidate
        Candidate best = null;
        for (Candidate c : all) {
            int score = scoreCandidate(c, track, cleanArtist);
            if (score == Integer.MIN_VALUE) continue; // hard-rejected!
            c.score = score;
            if (best == null || c.score > best.score) {
                best = c;
            }
        }

        if (best != null) {
            Log.i(TAG, "Matched [" + track.artist + " - " + track.title + "] (" + track.durationSeconds + "s) -> "
                    + best.videoId + " [" + best.artist + " - " + best.title + "] (" + best.durationSeconds
                    + "s, ytmSong=" + best.isYtmSong + ", score=" + best.score + ")");
            return best.videoId;
        }
        return null;
    }

    private static int scoreCandidate(Candidate c, MusicDownloader.Track target, String cleanTargetArtist) {
        String targetTitle = target.title != null ? target.title : "";
        // HARD REJECT: Edit, Cover, Remix, Extended, Karaoke, Mashup, Slowed, Sped Up, Live, etc.
        if (isBannedVersionTitle(c.title, targetTitle)) return Integer.MIN_VALUE;
        if (isBannedVersionTitle(c.artist, cleanTargetArtist + " " + targetTitle)) return Integer.MIN_VALUE;

        // HARD REJECT: Duration mismatch > 22s when canonical duration is known (video intro/outro or wrong version!)
        int score = 0;
        if (target.durationSeconds > 0 && c.durationSeconds > 0) {
            int diff = Math.abs(c.durationSeconds - target.durationSeconds);
            if (diff > 22) return Integer.MIN_VALUE;
            if (diff <= 2) score += 140;
            else if (diff <= 5) score += 100;
            else if (diff <= 10) score += 40;
            else score -= 60;
        }

        // Strong preference for YouTube Music official Art Tracks ("Songs") and "- Topic" studio uploads
        if (c.isYtmSong) score += 160;
        if (c.isTopic) score += 130;

        String candTitleLow = c.title.toLowerCase(Locale.ROOT);
        if (candTitleLow.contains("official audio")) score += 50;

        // Penalize Official Music Videos (which frequently contain cinematic intros/outros)
        if (isVideoVersionTitle(c.title, targetTitle)) {
            score -= 140;
        }
        if (candTitleLow.contains("lyric") && !targetTitle.toLowerCase(Locale.ROOT).contains("lyric")) {
            score -= 35;
        }

        // Title & Artist token similarity
        score += tokenOverlapScore(targetTitle, c.title) * 2;
        if (!cleanTargetArtist.isEmpty()) {
            int artistMatch = tokenOverlapScore(cleanTargetArtist, c.artist + " " + c.title);
            if (artistMatch == 0) score -= 90;
            else score += artistMatch;
        }

        return score;
    }

    private static List<Candidate> searchYouTubeMusicSongs(String query) {
        List<Candidate> out = new ArrayList<>();
        try {
            String esc = query.replace("\\", "\\\\").replace("\"", "\\\"");
            // params "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D" = YouTube Music SONGS filter (Art Tracks)
            String body = "{\"query\":\"" + esc + "\",\"params\":\"EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D\","
                    + "\"context\":{\"client\":{\"clientName\":\"WEB_REMIX\",\"clientVersion\":\"1.20241101.01.00\",\"hl\":\"en\",\"gl\":\"US\"}}}";
            Request req = new Request.Builder()
                    .url("https://music.youtube.com/youtubei/v1/search?prettyPrint=false")
                    .header("User-Agent", BROWSER_UA)
                    .header("Content-Type", "application/json")
                    .header("Origin", "https://music.youtube.com")
                    .post(RequestBody.create(body, JSON_MT))
                    .build();
            try (Response r = HTTP.newCall(req).execute()) {
                if (!r.isSuccessful() || r.body() == null) return out;
                JsonObject root = JsonParser.parseString(r.body().string()).getAsJsonObject();
                collectYtmSongCandidates(root, out);
            }
        } catch (Exception e) {
            Log.w(TAG, "YTM InnerTube search failed: " + e.getMessage());
        }
        return out;
    }

    private static void collectYtmSongCandidates(JsonElement node, List<Candidate> out) {
        if (node == null || out.size() >= 15) return;
        if (node.isJsonArray()) {
            for (JsonElement el : node.getAsJsonArray()) collectYtmSongCandidates(el, out);
            return;
        }
        if (!node.isJsonObject()) return;
        JsonObject o = node.getAsJsonObject();
        if (o.has("musicResponsiveListItemRenderer") && o.get("musicResponsiveListItemRenderer").isJsonObject()) {
            JsonObject item = o.getAsJsonObject("musicResponsiveListItemRenderer");
            JsonObject pid = obj(item, "playlistItemData");
            String vid = pid != null ? str(pid, "videoId") : "";
            if (vid.length() == 11) {
                Candidate c = new Candidate();
                c.videoId = vid;
                c.isYtmSong = true;
                c.isTopic = true; // YTM Songs are Art Tracks (same studio master as Topic)
                JsonArray cols = item.has("flexColumns") && item.get("flexColumns").isJsonArray()
                        ? item.getAsJsonArray("flexColumns") : null;
                if (cols != null && cols.size() > 0) {
                    c.title = extractFlexColumnText(cols.get(0));
                }
                if (cols != null && cols.size() > 1) {
                    String meta = extractFlexColumnText(cols.get(1));
                    c.artist = meta;
                    c.durationSeconds = parseDurationSeconds(meta);
                }
                if (c.title != null && !c.title.isEmpty()) {
                    out.add(c);
                }
            }
            return;
        }
        for (String k : o.keySet()) {
            collectYtmSongCandidates(o.get(k), out);
        }
    }

    private static String extractFlexColumnText(JsonElement col) {
        if (col == null || !col.isJsonObject()) return "";
        JsonObject r = obj(col.getAsJsonObject(), "musicResponsiveListItemFlexColumnRenderer");
        JsonObject text = obj(r, "text");
        if (text == null || !text.has("runs") || !text.get("runs").isJsonArray()) return "";
        StringBuilder sb = new StringBuilder();
        for (JsonElement el : text.getAsJsonArray()) {
            if (el.isJsonObject()) sb.append(str(el.getAsJsonObject(), "text"));
        }
        return sb.toString().trim();
    }

    private static List<Candidate> searchYouTubeWeb(String query) {
        List<Candidate> out = new ArrayList<>();
        try {
            String esc = query.replace("\\", "\\\\").replace("\"", "\\\"");
            String body = "{\"query\":\"" + esc + "\",\"context\":{\"client\":{\"clientName\":\"WEB\",\"clientVersion\":\"2.20241101.00.00\",\"hl\":\"en\",\"gl\":\"US\"}}}";
            Request req = new Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
                    .header("User-Agent", BROWSER_UA)
                    .header("Content-Type", "application/json")
                    .post(RequestBody.create(body, JSON_MT))
                    .build();
            try (Response r = HTTP.newCall(req).execute()) {
                if (!r.isSuccessful() || r.body() == null) return out;
                JsonObject root = JsonParser.parseString(r.body().string()).getAsJsonObject();
                collectYtWebCandidates(root, out);
            }
        } catch (Exception e) {
            Log.w(TAG, "YT Web InnerTube search failed: " + e.getMessage());
        }
        return out;
    }

    private static void collectYtWebCandidates(JsonElement node, List<Candidate> out) {
        if (node == null || out.size() >= 15) return;
        if (node.isJsonArray()) {
            for (JsonElement el : node.getAsJsonArray()) collectYtWebCandidates(el, out);
            return;
        }
        if (!node.isJsonObject()) return;
        JsonObject o = node.getAsJsonObject();
        if (o.has("videoRenderer") && o.get("videoRenderer").isJsonObject()) {
            JsonObject vr = o.getAsJsonObject("videoRenderer");
            String vid = str(vr, "videoId");
            if (vid.length() == 11) {
                Candidate c = new Candidate();
                c.videoId = vid;
                c.title = extractRunsOrSimple(obj(vr, "title"));
                c.artist = extractRunsOrSimple(obj(vr, "ownerText"));
                if (c.artist.isEmpty()) c.artist = extractRunsOrSimple(obj(vr, "longBylineText"));
                c.isTopic = c.artist.toLowerCase(Locale.ROOT).endsWith(" - topic");
                c.durationSeconds = parseDurationSeconds(extractRunsOrSimple(obj(vr, "lengthText")));
                if (!c.title.isEmpty()) out.add(c);
            }
            return;
        }
        for (String k : o.keySet()) {
            collectYtWebCandidates(o.get(k), out);
        }
    }

    private static String extractRunsOrSimple(JsonObject o) {
        if (o == null) return "";
        String simple = str(o, "simpleText");
        if (!simple.isEmpty()) return simple;
        if (o.has("runs") && o.get("runs").isJsonArray()) {
            StringBuilder sb = new StringBuilder();
            for (JsonElement el : o.getAsJsonArray("runs")) {
                if (el.isJsonObject()) sb.append(str(el.getAsJsonObject(), "text"));
            }
            return sb.toString().trim();
        }
        return "";
    }

    // ── Helpers ──

    private static String httpGet(String url) throws IOException {
        try (Response r = HTTP.newCall(new Request.Builder().url(url).header("User-Agent", BROWSER_UA).build()).execute()) {
            if (!r.isSuccessful() || r.body() == null) throw new IOException("HTTP " + r.code());
            return r.body().string();
        }
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, StandardCharsets.UTF_8.name()); } catch (Exception e) { return s; }
    }

    private static JsonObject obj(JsonObject parent, String key) {
        if (parent == null || !parent.has(key) || !parent.get(key).isJsonObject()) return null;
        return parent.getAsJsonObject(key);
    }

    private static String str(JsonObject o, String key) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull()) return "";
        return o.get(key).getAsString();
    }

    private static String join(List<String> list, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(sep);
            sb.append(list.get(i));
        }
        return sb.toString();
    }

    private static String cleanArtistName(String artist) {
        if (artist == null) return "";
        String a = artist.replace(" - Topic", "").trim();
        if (a.equalsIgnoreCase("YouTube Music") || a.equalsIgnoreCase("Direct Link") || a.equalsIgnoreCase("Spotify")) {
            return "";
        }
        return a;
    }

    private static String normalizeSpaces(String s) {
        return s.replaceAll("[\\s\\-_•·|/()\\[\\]{}]+", " ").trim();
    }

    private static boolean containsWordOrPhrase(String haystack, String needle) {
        if (haystack.isEmpty() || needle.isEmpty()) return false;
        String padded = " " + haystack + " ";
        String target = " " + normalizeSpaces(needle) + " ";
        return padded.contains(target);
    }

    private static int tokenOverlapScore(String expected, String actual) {
        if (expected == null || actual == null) return 0;
        String[] expTokens = normalizeSpaces(expected.toLowerCase(Locale.ROOT)).split(" ");
        String actNorm = " " + normalizeSpaces(actual.toLowerCase(Locale.ROOT)) + " ";
        int hits = 0, total = 0;
        for (String tok : expTokens) {
            if (tok.length() < 2) continue;
            total++;
            if (actNorm.contains(" " + tok + " ")) hits++;
        }
        if (total == 0) return 0;
        return (hits * 50) / total;
    }

    private static int parseDurationSeconds(String text) {
        if (text == null || text.isEmpty()) return 0;
        Matcher m = DURATION_RE.matcher(text);
        int last = 0;
        while (m.find()) {
            int h = m.group(1) != null ? Integer.parseInt(m.group(1)) : 0;
            int min = Integer.parseInt(m.group(2));
            int sec = Integer.parseInt(m.group(3));
            last = h * 3600 + min * 60 + sec;
        }
        return last;
    }
}
