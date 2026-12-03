package com.xoeris.android.app.musify.utils;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Finds out what language a song is in by looking the song up on the web.
 *
 * <p>A title on its own is not enough to tell one language from another. "In
 * Your Eyes" has an Italian word in it, and a title is usually only a couple
 * of words long, so a title that happens to contain a common word in another
 * language can be counted as a perfect match for that language. The song
 * itself is known though, so it is looked up on Wikidata, which holds the
 * language of work for the songs it knows about.
 *
 * <p>Every answer is cached, because the same song comes up again on every
 * scan, and a library that has not changed should not be looked up again.
 */
public final class WebLanguageResolver {

    private static final String TAG = "WebLanguage";

    private static final String WIKIDATA_API = "https://www.wikidata.org/w/api.php";
    private static final String USER_AGENT = "musify-language-lookup/1.0 (https://xoeris.com)";
    private static final int TIMEOUT_MS = 6000;
    /** How many hits of a search are looked at. */
    private static final int MAX_HITS = 4;

    private static final Map<String, String> CACHE = new HashMap<>();

    private WebLanguageResolver() {}

    /**
     * The language of a song, or null when the web does not know it.
     *
     * @param title  The title of the song.
     * @param artist The artist of the song.
     */
    public static synchronized String resolve(String title, String artist) {
        if (title == null || title.trim().isEmpty()) return null;
        final String key = (title.trim() + "|" + (artist == null ? "" : artist.trim()))
                .toLowerCase(Locale.ROOT);
        if (CACHE.containsKey(key)) return CACHE.get(key);

        String language = null;
        try {
            language = lookup(title.trim(), artist == null ? "" : artist.trim());
        } catch (Throwable t) {
            Log.d(TAG, "lookup failed for " + title + ": " + t.getMessage());
        }
        CACHE.put(key, language);
        return language;
    }

    private static String lookup(String title, String artist) throws Exception {
        // The search is on the title alone. Wikidata matches every word of
        // the search, so asking for the title and the artist together finds
        // nothing at all - it wants a song called that, by an artist called
        // that, on Wikidata. The artist is used afterwards to pick the right
        // one out of the hits.
        final JSONObject search = get(WIKIDATA_API
                + "?action=wbsearchentities&search=" + encode(title)
                + "&language=en&uselang=en&format=json&limit=" + MAX_HITS + "&type=item");
        final JSONArray hits = search.optJSONArray("search");
        if (hits == null || hits.length() == 0) return null;

        final List<String> ids = new ArrayList<>();
        for (int i = 0; i < hits.length() && ids.size() < MAX_HITS; i++) {
            final String id = hits.optJSONObject(i).optString("id", "");
            if (!id.isEmpty()) ids.add(id);
        }
        if (ids.isEmpty()) return null;

        final JSONObject entities = get(WIKIDATA_API
                + "?action=wbgetentities&ids=" + encode(String.join("|", ids))
                + "&props=claims|labels|descriptions&languages=en&format=json");
        final JSONObject all = entities.optJSONObject("entities");
        if (all == null) return null;

        final List<String> languageIds = new ArrayList<>();
        for (final String id : ids) {
            final JSONObject entity = all.optJSONObject(id);
            if (entity == null) continue;
            final String description = descriptionOf(entity);
            if (!isSong(description)) continue;
            if (!artistMatches(description, artist)) continue;
            final JSONArray claims = entity.optJSONObject("claims") == null ? null
                    : entity.optJSONObject("claims").optJSONArray("P407");
            if (claims == null || claims.length() == 0) continue;
            final String languageId = claims.optJSONObject(0)
                    .optJSONObject("mainsnak").optJSONObject("datavalue").optString("id", "");
            if (!languageId.isEmpty() && !languageIds.contains(languageId)) {
                languageIds.add(languageId);
            }
        }
        if (languageIds.isEmpty()) return null;

        // The language itself is one more lookup, but only for the songs that
        // were found, and for all of them at once.
        final JSONObject languages = get(WIKIDATA_API
                + "?action=wbgetentities&ids=" + encode(String.join("|", languageIds))
                + "&props=labels&languages=en&format=json");
        final JSONObject allLanguages = languages.optJSONObject("entities");
        if (allLanguages == null) return null;
        for (final String id : languageIds) {
            final JSONObject entity = allLanguages.optJSONObject(id);
            if (entity == null) continue;
            final JSONObject label = entity.optJSONObject("labels");
            if (label == null) continue;
            final JSONObject english = label.optJSONObject("en");
            if (english == null) continue;
            final String name = english.optString("value", "");
            if (!name.isEmpty()) return name;
        }
        return null;
    }

    /** The English description of an entry, which is usually a one liner. */
    private static String descriptionOf(JSONObject entity) {
        final JSONObject descriptions = entity.optJSONObject("descriptions");
        if (descriptions == null) return "";
        final JSONObject english = descriptions.optJSONObject("en");
        return english == null ? "" : english.optString("value", "");
    }

    /**
     * Whether the entry is a song rather than a film, a series or an album
     * that happens to have the same name.
     */
    private static boolean isSong(String description) {
        final String text = description.toLowerCase(Locale.ROOT);
        if (text.contains("song") || text.contains("single")
                || text.contains("track") || text.contains("music video")
                || text.contains("anthem")) {
            return true;
        }
        if (text.contains("film") || text.contains("series")
                || text.contains("album") || text.contains("episode")
                || text.contains("television") || text.contains("novel")) {
            return false;
        }
        // No description to go by: an entry that carries a language of work
        // and is not a film is close enough.
        return true;
    }

    /**
     * Whether the entry is by the artist of the track.
     *
     * <p>The description of a song nearly always names the artist, so this
     * is what keeps a song from being matched with a different one that
     * happens to have the same title.
     */
    private static boolean artistMatches(String description, String artist) {
        if (artist == null || artist.trim().isEmpty()) return true;
        final String text = description.toLowerCase(Locale.ROOT);
        final String name = artist.trim().toLowerCase(Locale.ROOT);
        if (text.contains(name)) return true;
        // The name is often written out in full on the entry, so the first
        // word of it is a good enough test.
        for (final String part : name.split("[^\\p{L}\\p{N}]+")) {
            if (part.length() < 3) continue;
            if (text.contains(part)) return true;
        }
        return false;
    }

    private static JSONObject get(String url) throws Exception {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setRequestProperty("User-Agent", USER_AGENT);
            connection.setRequestProperty("Accept", "application/json");
            connection.connect();
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IllegalStateException("http " + connection.getResponseCode());
            }
            final StringBuilder body = new StringBuilder();
            try (InputStream in = connection.getInputStream();
                 BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) body.append(line);
            }
            return new JSONObject(body.toString());
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (Exception e) {
            return value;
        }
    }
}
