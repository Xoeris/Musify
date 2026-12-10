package com.xoeris.android.app.musify.manager;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * The options of a batch lyrics download.
 *
 * <p>The names and the meaning of these match the batch screen of the
 * reference app, so the two behave the same way.
 */
public class LyricsBulkOptions {

    private static final String PREFS_NAME = "theme_prefs";
    private static final String KEY_FAST = "lyrics_bulk_fast";
    private static final String KEY_SKIP_EXISTING = "lyrics_bulk_skip_existing";
    private static final String KEY_SAVE_LRC = "lyrics_bulk_save_lrc";
    private static final String KEY_SKIP_NO_LYRICS = "lyrics_bulk_skip_no_lyrics";
    private static final String KEY_EMBED = "lyrics_bulk_embed";
    private static final String KEY_CORRECT_METADATA = "lyrics_bulk_correct_metadata";
    private static final String KEY_TRY_EVERY_PROVIDER = "lyrics_bulk_try_every_provider";
    private static final String KEY_UNSYNCED_FALLBACK = "lyrics_bulk_unsynced_fallback";

    /** The paths a previous run searched and found nothing for. */
    private static final String KEY_NOT_FOUND = "lyrics_bulk_not_found";

    public boolean fastMatching = true;
    public boolean skipExisting = true;
    public boolean saveLrcFile = true;
    public boolean skipNoLyrics = false;
    public boolean embedLyrics = true;
    public boolean correctMetadata = true;
    public boolean tryEveryProvider = true;
    public boolean unsyncedFallback = false;

    private final SharedPreferences prefs;

    public LyricsBulkOptions(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        load();
    }

    private void load() {
        this.fastMatching = this.prefs.getBoolean(KEY_FAST, true);
        this.skipExisting = this.prefs.getBoolean(KEY_SKIP_EXISTING, true);
        this.saveLrcFile = this.prefs.getBoolean(KEY_SAVE_LRC, true);
        this.skipNoLyrics = this.prefs.getBoolean(KEY_SKIP_NO_LYRICS, false);
        this.embedLyrics = this.prefs.getBoolean(KEY_EMBED, true);
        this.correctMetadata = this.prefs.getBoolean(KEY_CORRECT_METADATA, true);
        this.tryEveryProvider = this.prefs.getBoolean(KEY_TRY_EVERY_PROVIDER, true);
        this.unsyncedFallback = this.prefs.getBoolean(KEY_UNSYNCED_FALLBACK, false);
    }

    public void save() {
        this.prefs.edit()
                .putBoolean(KEY_FAST, this.fastMatching)
                .putBoolean(KEY_SKIP_EXISTING, this.skipExisting)
                .putBoolean(KEY_SAVE_LRC, this.saveLrcFile)
                .putBoolean(KEY_SKIP_NO_LYRICS, this.skipNoLyrics)
                .putBoolean(KEY_EMBED, this.embedLyrics)
                .putBoolean(KEY_CORRECT_METADATA, this.correctMetadata)
                .putBoolean(KEY_TRY_EVERY_PROVIDER, this.tryEveryProvider)
                .putBoolean(KEY_UNSYNCED_FALLBACK, this.unsyncedFallback)
                .apply();
    }

    /** Whether a previous run already searched this song and found nothing. */
    public boolean isKnownEmpty(String path) {
        if (path == null || path.isEmpty()) return false;
        return this.prefs.getStringSet(KEY_NOT_FOUND, java.util.Collections.emptySet()).contains(path);
    }

    /** Remembers that a song has no lyrics, so a later run leaves it alone. */
    public void markEmpty(String path) {
        if (path == null || path.isEmpty()) return;
        final java.util.Set<String> set =
                new java.util.HashSet<>(this.prefs.getStringSet(KEY_NOT_FOUND, java.util.Collections.emptySet()));
        if (set.add(path)) {
            this.prefs.edit().putStringSet(KEY_NOT_FOUND, set).apply();
        }
    }

    /** Forgets the songs that were searched and found empty. */
    public void clearEmpty() {
        this.prefs.edit().remove(KEY_NOT_FOUND).apply();
    }
}
