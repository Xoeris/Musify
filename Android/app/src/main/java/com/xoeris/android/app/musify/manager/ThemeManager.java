package com.xoeris.android.app.musify.manager;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import com.xoeris.android.app.musify.R;

/* ThemeManager restoration. */
public class ThemeManager {
    public static final int THEME_LIGHT = 0;
    public static final int THEME_DARK = 1;
    public static final int THEME_SYSTEM = 2;
    
    private static final String PREFS_NAME = "theme_prefs";
    private static final String KEY_THEME_MODE = "theme_mode";
    private static final String KEY_COLOR_THEME = "color_theme";
    private static final String KEY_CUSTOM_COLOR = "custom_color";
    
    private static ThemeManager instance;
    private final Context context;
    private final SharedPreferences prefs;

    private ThemeManager(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static ThemeManager getInstance(Context context) {
        if (instance == null) instance = new ThemeManager(context);
        return instance;
    }

    public void applyTheme() {
        int mode = getThemeMode();
        switch (mode) {
            case THEME_LIGHT: AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO); break;
            case THEME_DARK: AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES); break;
            default: AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM); break;
        }
    }

    public int getThemeMode() { return prefs.getInt(KEY_THEME_MODE, THEME_SYSTEM); }
    public void setThemeMode(int mode) { prefs.edit().putInt(KEY_THEME_MODE, mode).apply(); }

    public int getPrimaryColor() { return Color.parseColor("#2F7BFF"); }

    public int getOnPrimaryColor() {
        return calculateRelativeLuminance(getPrimaryColor()) > 0.179d ? Color.BLACK : Color.WHITE;
    }

    public int getSurfaceColor() {
        return getSurfaceColor(context);
    }

    public int getSurfaceColor(Context ctx) {
        return ContextCompat.getColor(context, isDarkMode(ctx) ? R.color.md_theme_dark_surface : R.color.md_theme_light_surface);
    }

    public int getCardColor() {
        return getCardColor(context);
    }

    public int getCardColor(Context ctx) {
        return ContextCompat.getColor(context, R.color.musify_card);
    }

    public int getOnSurfaceColor() {
        return getOnSurfaceColor(context);
    }

    public int getOnSurfaceColor(Context ctx) {
        return ContextCompat.getColor(context, isDarkMode(ctx) ? R.color.md_theme_dark_onSurface : R.color.md_theme_light_onSurface);
    }

    public int getOnBackgroundColor() {
        return getOnBackgroundColor(context);
    }

    public int getOnBackgroundColor(Context ctx) {
        return ContextCompat.getColor(context, isDarkMode(ctx) ? R.color.md_theme_dark_onBackground : R.color.md_theme_light_onBackground);
    }

    public boolean isDarkMode() {
        return isDarkMode(context);
    }

    public boolean isDarkMode(Context ctx) {
        int mode = getThemeMode();
        if (mode != THEME_SYSTEM) return mode == THEME_DARK;
        Context resolveCtx = ctx != null ? ctx : context;
        return (resolveCtx.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    private double calculateRelativeLuminance(int color) {
        double r = Color.red(color) / 255.0;
        double g = Color.green(color) / 255.0;
        double b = Color.blue(color) / 255.0;
        r = r <= 0.03928 ? r / 12.92 : Math.pow((r + 0.055) / 1.055, 2.4);
        g = g <= 0.03928 ? g / 12.92 : Math.pow((g + 0.055) / 1.055, 2.4);
        b = b <= 0.03928 ? b / 12.92 : Math.pow((b + 0.055) / 1.055, 2.4);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }
}

