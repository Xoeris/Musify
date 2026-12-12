package com.xoeris.android.app.musify.activity;

import android.app.Activity;
import android.graphics.Typeface;

import java.util.Arrays;
import java.util.List;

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
    protected Class<? extends Activity> home() {
        return SplashActivity.class;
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
    protected void draw(Sheet s, int page) {
        switch (page) {
            case 0: {
                s.dot(160,148,120,0xFF15161A); s.arc(160,148,104,2,0,359,Sheet.HIGH); s.arc(160,148,86,2,0,359,Sheet.HIGH); s.arc(160,148,68,2,0,359,Sheet.HIGH); s.dot(160,148,46,s.accent); s.dot(160,148,7,Sheet.BACK); s.line(282,30,252,96,9,Sheet.INK); s.line(252,96,214,126,9,Sheet.INK); s.box(198,118,30,20,5,Sheet.WHITE);
                break;
            }
            case 1: {
                for(int i=0;i<4;i++){float y=40+i*60,x=i==1?58:38; s.box(x,y,244,50,25,i==1?s.soft:Sheet.CARD); s.dot(x+25,y+25,18,i==1?Sheet.WHITE:s.accent); s.dot(x+25,y+25,5,Sheet.BLACK);} String[] t={"Songs","Now playing","Artists","Queue"}; for(int i=0;i<4;i++)s.text(i==1?110:90,70+i*60,15,Sheet.WHITE,t[i]); for(int i=0;i<4;i++)s.line(262+i*7,125,262+i*7,125-8-(i*9)%20,4,Sheet.WHITE);
                break;
            }
            case 2: {
                for(int i=0;i<9;i++){float h=10+(i*53)%48; s.line(48+i*28,56-h/2,48+i*28,56+h/2,10,s.soft);} s.box(40,108,150,12,6,Sheet.INK); s.box(40,142,230,22,11,s.accent); s.box(40,188,190,12,6,Sheet.INK); s.box(40,222,120,12,6,Sheet.HIGH); s.middle(155,158,14,Sheet.BLACK,"la la, sing along"); s.dot(286,153,8,s.accent); s.line(294,153,294,122,4,s.accent);
                break;
            }
            case 3: {
                s.dot(160,124,92,s.faint); s.arc(160,124,92,12,-90,250,s.accent); s.box(148,70,24,70,6,Sheet.WHITE); s.poly(Sheet.WHITE,122,128,198,128,160,172); s.box(56,240,92,34,17,Sheet.HIGH); s.box(172,240,92,34,17,Sheet.HIGH); s.middle(102,262,13,Sheet.WHITE,"EN"); s.middle(218,262,13,Sheet.WHITE,"lyrics");
                break;
            }
            case 4: {
                s.box(36,70,108,108,54,s.faint); s.box(70,54,140,140,18,s.soft); s.box(108,86,176,176,22,s.accent); s.dot(196,174,54,0x33000000); s.poly(Sheet.WHITE,182,148,224,174,182,200); s.dot(68,226,26,Sheet.HIGH); s.line(56,226,80,226,6,Sheet.WHITE); s.line(68,214,68,238,6,Sheet.WHITE);
                break;
            }
            case 5: {
                s.poly(Sheet.HIGH,96,110,224,110,208,262,112,262); s.box(80,88,160,18,9,Sheet.INK); s.box(136,70,48,22,8,Sheet.INK); for(int i=0;i<3;i++)s.box(128+i*26,130,10,112,5,Sheet.CARD); s.dot(262,66,30,s.soft); s.dot(262,66,8,Sheet.BACK); s.arc(160,150,126,6,150,80,s.accent); s.poly(s.accent,26,196,52,208,56,182);
                break;
            }
            case 6: {
                s.box(62,108,30,106,10,s.accent); s.box(228,108,30,106,10,s.accent); s.arc(160,138,100,18,180,180,Sheet.HIGH); s.box(44,128,30,68,15,s.soft); s.box(246,128,30,68,15,s.soft); s.dot(146,190,20,Sheet.WHITE); s.line(163,190,163,108,8,Sheet.WHITE); s.poly(Sheet.WHITE,159,108,196,120,196,140,159,128);
                break;
            }
            case 7: {
                s.box(46,66,228,170,30,Sheet.CARD); s.box(64,86,62,62,14,s.accent); s.box(140,96,108,12,6,Sheet.WHITE); s.box(140,120,70,9,4,Sheet.INK); s.box(64,166,192,6,3,Sheet.HIGH); s.box(64,166,104,6,3,s.accent); s.dot(160,204,20,Sheet.WHITE); s.poly(Sheet.BLACK,154,193,172,204,154,215); s.poly(Sheet.WHITE,208,193,224,204,208,215); s.poly(Sheet.WHITE,112,193,96,204,112,215);
                break;
            }
            case 8: {
                for(int i=0;i<24;i++){double a=Math.PI/12*i; float h=104+((i*37)%36); s.line(160+(float)Math.cos(a)*86,150+(float)Math.sin(a)*86,160+(float)Math.cos(a)*h,150+(float)Math.sin(a)*h,8,i%2==0?s.accent:s.soft);} s.dot(160,150,68,Sheet.WHITE); s.poly(Sheet.BLACK,142,116,198,150,142,184);
                break;
            }
            default:
                break;
        }
    }
}
