package com.xoeris.android.app.musify.utils;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

public class LanguageHelper {
    private static final String PREF_NAME = "LanguagePreferences";
    private static final String KEY_LANGUAGES = "languages";

    public static void saveLanguage(Context context, String language) {
        if (language == null || language.trim().isEmpty()) return;
        String lang = language.trim();
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        Set<String> languages = new HashSet<>(prefs.getStringSet(KEY_LANGUAGES, new HashSet<>()));
        if (!languages.contains(lang)) {
            languages.add(lang);
            prefs.edit().putStringSet(KEY_LANGUAGES, languages).apply();
        }
    }

    public static Set<String> getLanguages(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        Set<String> saved = prefs.getStringSet(KEY_LANGUAGES, null);
        if (saved == null) {
            Set<String> defaults = new HashSet<>();
            defaults.add("English");
            defaults.add("Indonesian");
            prefs.edit().putStringSet(KEY_LANGUAGES, defaults).apply();
            return defaults;
        }
        return new HashSet<>(saved);
    }
}
