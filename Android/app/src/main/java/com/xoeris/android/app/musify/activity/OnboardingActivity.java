package com.xoeris.android.app.musify.activity;

import android.app.Activity;

import java.util.Arrays;
import java.util.List;

import xime.ui.onboarding.XoerisGuideActivity;

/** Musify's first run: 9 pages, with each permission asked from the page that explains it. */
public class OnboardingActivity extends XoerisGuideActivity {
    @Override
    protected int accent() {
        return 0xFF38BDF8;
    }

    @Override
    protected Class<? extends Activity> home() {
        return SplashActivity.class;
    }

    @Override
    protected List<Page> pages() {
        return Arrays.asList(
                new Page(PLAYER, "Welcome to Musify",
                        "Your own music library, with a player that stays out of the way."),
                new Page(LIST, "Everything organised",
                        "Songs, artists, playlists and a queue you can reshape."),
                new Page(WAVE, "Lyrics that follow",
                        "Lyrics move with the song, and you can edit them yourself."),
                new Page(CARD, "Download for offline",
                        "Save tracks and pick their language and lyrics."),
                new Page(GRID, "Playlists with covers",
                        "Make playlists, import them, and give each its own picture."),
                new Page(CHART, "A bin for mistakes",
                        "Deleted tracks wait in the Trash Bin until you empty it."),
                Page.ask(MUSIC, "Find your music",
                        "Musify needs access to audio files to fill your library."),
                Page.ask(NOTIFICATIONS, "Controls everywhere",
                        "Play, pause and skip from the notification and lock screen."),
                new Page(DONE, "Press play",
                        "Your library is ready."));
    }
}
