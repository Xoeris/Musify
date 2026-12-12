package com.xoeris.android.app.musify.activity;

import android.content.Intent;
import android.graphics.Typeface;

import java.util.Arrays;
import java.util.List;

import xime.ui.onboarding.GuideScreen;
import xime.ui.onboarding.GuideScreen;
import xime.ui.onboarding.GuideScreen;
import xime.ui.onboarding.XoerisGuideActivity;

/** Musify's first run: 9 pages in Musify's own shapes, permissions asked from the page that explains them. */
public class OnboardingActivity extends XoerisGuideActivity {
    @Override
    protected int accent() {
        return 0xFF38BDF8;
    }

    @Override
    protected Look look() {
        return new Look(Edge.SWEEP, Marks.ORBIT, 28, Typeface.create("sans-serif", Typeface.NORMAL), 0xFF14191F);
    }

    @Override
    protected Intent next() {
        return new Intent(this, com.xoeris.android.app.musify.activity.MainActivity.class);
    }

    @Override
    protected List<Page> pages() {
        return Arrays.asList(
                new Page("Welcome to Musify",
                        "Your own music library, with a player that stays out of the way."),
                new Page("Everything organised",
                        "Songs, artists, playlists and a queue you can reshape."),
                new Page("Lyrics that follow",
                        "Lyrics move with the song, and you can edit them yourself."),
                new Page("Download for offline",
                        "Save tracks and pick their language and lyrics."),
                new Page("Playlists with covers",
                        "Make playlists, import them, and give each its own picture."),
                new Page("A bin for mistakes",
                        "Deleted tracks wait in the Trash Bin until you empty it."),
                Page.ask(MUSIC, "Find your music",
                        "Musify needs access to audio files to fill your library."),
                Page.ask(NOTIFICATIONS, "Controls everywhere",
                        "Play, pause and skip from the notification and lock screen."),
                new Page("Press play",
                        "Your library is ready."));
    }

    @Override
    protected void draw(GuideScreen s, int page) {
        switch (page) {
            case 0:
                s.player("Morning Tide", "Aurora Lane", 0);
                break;
            case 1:
                s.top(xime.R.drawable.xoeris_library_music, "Your library", xime.R.drawable.xoeris_search);
                s.tiles(3, new int[]{xime.R.drawable.xoeris_music_note, xime.R.drawable.xoeris_album, xime.R.drawable.xoeris_person, xime.R.drawable.xoeris_queue_music, xime.R.drawable.xoeris_genres, xime.R.drawable.xoeris_documents}, new String[]{"Songs", "Albums", "Artists", "Playlists", "Genres", "Folders"});
                break;
            case 2:
                s.top(xime.R.drawable.xoeris_lyrics, "Morning Tide", 0);
                s.lyrics(1, "The harbour wakes in silver", "And the tide comes rolling home", "Every light along the water", "Says you are not alone");
                s.actions(new int[]{xime.R.drawable.xoeris_skip_previous, xime.R.drawable.xoeris_pause, xime.R.drawable.xoeris_skip_next}, new String[]{"Back", "Pause", "Next"});
                break;
            case 3:
                s.top(xime.R.drawable.xoeris_downloads, "Downloads", 0);
                s.row(xime.R.drawable.xoeris_guide_check, "Morning Tide", "Aurora Lane", "Saved");
                s.row(xime.R.drawable.xoeris_guide_check, "Paper Boats", "Mira Sol", "Saved");
                s.progress("Night Drive", 46);
                s.progress("Glass Hours", 12);
                break;
            case 4:
                s.top(xime.R.drawable.xoeris_playlist_music, "Playlists", xime.R.drawable.xoeris_plus);
                s.photos(2, 2, 0, 2);
                s.row(xime.R.drawable.xoeris_playlist_add, "New playlist", "Pick a cover and songs", null);
                break;
            case 5:
                s.top(xime.R.drawable.xoeris_delete, "Recycle bin", xime.R.drawable.xoeris_restore);
                s.row(xime.R.drawable.xoeris_music_note, "Old demo", "Deleted 2 days ago", "28 days");
                s.row(xime.R.drawable.xoeris_music_note, "Voice memo", "Deleted today", "30 days");
                s.actions(new int[]{xime.R.drawable.xoeris_restore, xime.R.drawable.xoeris_delete_forever}, new String[]{"Restore", "Empty"});
                break;
            case 6:
                s.top(xime.R.drawable.xoeris_audio_file, "Music access", 0);
                s.search("Scanning this phone");
                s.row(xime.R.drawable.xoeris_music_note, "Music folder", "Songs stay on your device", "Off");
                s.row(xime.R.drawable.xoeris_downloads, "Downloads", "Audio files", null);
                break;
            case 7:
                s.notice(xime.R.drawable.xoeris_music_note, "Musify", "Morning Tide", "Aurora Lane");
                s.actions(new int[]{xime.R.drawable.xoeris_skip_previous, xime.R.drawable.xoeris_pause, xime.R.drawable.xoeris_skip_next}, new String[]{"Back", "Pause", "Next"});
                s.row(xime.R.drawable.xoeris_headphones, "Earbuds", "Buttons and lock screen work", null);
                break;
            case 8:
                s.hero(xime.R.drawable.xoeris_play_arrow, "Press play", "Your music is ready");
                break;
            default:
                break;
        }
    }
}
