package com.xoeris.android.app.musify.utils;

import android.app.Activity;
import android.content.Context;
import android.util.Pair;

import com.xoeris.android.app.musify.activity.AddToPlaylistActivity;
import com.xoeris.android.app.musify.activity.EditorActivity;
import com.xoeris.android.app.musify.activity.LyricsActivity;
import com.xoeris.android.app.musify.activity.LyricsManagerActivity;
import com.xoeris.android.app.musify.activity.LyricsManagerBulkActivity;
import com.xoeris.android.app.musify.activity.MainActivity;
import com.xoeris.android.app.musify.activity.PlaylistActivity;
import com.xoeris.android.app.musify.activity.PlaylistListActivity;
import com.xoeris.android.app.musify.activity.QueueActivity;
import com.xoeris.android.app.musify.activity.TabletPlaceholderActivity;
import com.xoeris.android.app.musify.activity.TrackSelectionActivity;
import com.xoeris.android.app.musify.activity.TrashBinActivity;

import java.util.Arrays;
import java.util.List;

import xime.ui.tablet.TabletModeManager;

/**
 * Musify adapter for shared XIME TabletModeManager (side-by-side Tablet Mode).
 */
public final class TabletSplitManager {

    private TabletSplitManager() {}

    public static void init(Context context) {
        Class<?>[] secondaries = new Class<?>[]{
                PlaylistActivity.class,
                PlaylistListActivity.class,
                AddToPlaylistActivity.class,
                EditorActivity.class,
                LyricsManagerActivity.class,
                LyricsManagerBulkActivity.class,
                TrashBinActivity.class,
                TrackSelectionActivity.class,
                QueueActivity.class,
                LyricsActivity.class,
        };
        List<Pair<Class<?>, Class<?>>> chained = Arrays.asList(
                new Pair<>(PlaylistListActivity.class, PlaylistActivity.class),
                new Pair<>(PlaylistActivity.class, EditorActivity.class),
                new Pair<>(PlaylistActivity.class, TrackSelectionActivity.class),
                new Pair<>(PlaylistActivity.class, AddToPlaylistActivity.class),
                new Pair<>(PlaylistActivity.class, LyricsActivity.class),
                new Pair<>(LyricsManagerActivity.class, LyricsManagerBulkActivity.class)
        );
        TabletModeManager.configure(context, "Musify", MainActivity.class, secondaries, chained);
    }

    public static boolean isEnabled(Context context) {
        return TabletModeManager.isEnabled(context);
    }

    public static void setEnabled(Context context, boolean enabled) {
        TabletModeManager.setEnabled(context, enabled);
    }

    public static boolean isTabletSplitMode(Context context) {
        return TabletModeManager.isTabletSplitMode(context);
    }

    public static boolean isEmbeddedSecondary(Activity activity) {
        if (activity instanceof TabletPlaceholderActivity) return true;
        return TabletModeManager.isEmbeddedSecondary(activity);
    }
}
