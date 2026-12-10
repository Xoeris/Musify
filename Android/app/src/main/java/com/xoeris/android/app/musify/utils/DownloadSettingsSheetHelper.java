package com.xoeris.android.app.musify.utils;

import xime.ui.common.Dropdown;
import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.xoeris.android.app.musify.R;
import com.yausername.youtubedl_android.YoutubeDL;

import java.util.concurrent.Executors;

/**
 * Musify glass-blur bottom sheets for Downloader Settings:
 * General, Download directory, Format, Network, and Custom command (audio-only, no video settings).
 */
public final class DownloadSettingsSheetHelper {

    private static final int COLOR_YELLOW = 0xFFFFD600;
    private static final int COLOR_MUTED = 0x99FFFFFF;

    private DownloadSettingsSheetHelper() { }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private interface SheetBuilder {
        void populate(Context c, LinearLayout box, DownloadSettings s, BottomSheetDialog sheet);
    }

    private static void showGlassSheet(Activity activity, String titleText, String subtitleText, SheetBuilder builder) {
        if (activity == null || activity.isFinishing()) return;
        DownloadSettings s = DownloadSettings.load(activity);
        BottomSheetDialog sheet = new BottomSheetDialog(activity, R.style.CustomBottomSheetDialogTheme);

        View sheetRoot = LayoutInflater.from(activity).inflate(R.layout.dialog_configure_download, null);
        LinearLayout outer = sheetRoot.findViewById(R.id.downloadSheetContent);

        View handle = new View(activity);
        GradientDrawable hbg = new GradientDrawable();
        hbg.setColor(0x44FFFFFF);
        hbg.setCornerRadius(dp(activity, 3));
        handle.setBackground(hbg);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(activity, 40), dp(activity, 4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = dp(activity, 14);
        outer.addView(handle, hlp);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText(titleText);
        tvTitle.setTextSize(20f);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTypeface(tvTitle.getTypeface(), android.graphics.Typeface.BOLD);
        tvTitle.setGravity(Gravity.CENTER_HORIZONTAL);
        outer.addView(tvTitle);

        TextView tvSub = new TextView(activity);
        tvSub.setText(subtitleText);
        tvSub.setTextSize(12.5f);
        tvSub.setTextColor(COLOR_MUTED);
        tvSub.setGravity(Gravity.CENTER_HORIZONTAL);
        tvSub.setPadding(0, dp(activity, 4), 0, dp(activity, 12));
        outer.addView(tvSub);

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        builder.populate(activity, box, s, sheet);
        scroll.addView(box);

        int maxScrollH = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.62f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.weight = 1f;
        outer.addView(scroll, slp);
        scroll.post(() -> {
            if (scroll.getHeight() > maxScrollH) {
                ViewGroup.LayoutParams lp = scroll.getLayoutParams();
                lp.height = maxScrollH;
                scroll.setLayoutParams(lp);
            }
        });

        LinearLayout footer = new LinearLayout(activity);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END);
        footer.setPadding(0, dp(activity, 12), 0, 0);

        TextView btnDone = new TextView(activity);
        btnDone.setText("Done");
        btnDone.setTextColor(Color.BLACK);
        btnDone.setTextSize(14f);
        btnDone.setTypeface(btnDone.getTypeface(), android.graphics.Typeface.BOLD);
        btnDone.setGravity(Gravity.CENTER);
        GradientDrawable doneBg = new GradientDrawable();
        doneBg.setColor(COLOR_YELLOW);
        doneBg.setCornerRadius(dp(activity, 21));
        btnDone.setBackground(doneBg);
        btnDone.setOnClickListener(v -> {
            s.save(activity);
            sheet.dismiss();
        });
        footer.addView(btnDone, new LinearLayout.LayoutParams(dp(activity, 112), dp(activity, 42)));
        outer.addView(footer);

        sheet.setContentView(sheetRoot);
        sheet.setOnShowListener(d -> {
            View bs = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bs != null) {
                bs.setBackgroundResource(android.R.color.transparent);
                bs.setElevation(0f);
            }
            if (sheet.getWindow() != null && activity.getWindow() != null) {
                xime.ui.utils.Window.applyGlassToPanel(
                        sheet.getWindow().getDecorView(),
                        activity.getWindow().getDecorView()
                );
            }
        });
        sheet.show();
    }

    private static void addSectionHeader(Context c, LinearLayout box, String title) {
        TextView tv = new TextView(c);
        tv.setText(title);
        tv.setTextSize(12f);
        tv.setTextColor(COLOR_YELLOW);
        tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
        tv.setPadding(0, dp(c, 12), 0, dp(c, 6));
        box.addView(tv);
    }

    private interface BoolConsumer { void accept(boolean v); }

    private static void addSwitchRow(Context c, LinearLayout box, String title, String subtitle,
                                     boolean checked, BoolConsumer onChange) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 4), dp(c, 9), dp(c, 4), dp(c, 9));

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(c);
        t.setText(title);
        t.setTextColor(Color.WHITE);
        t.setTextSize(14.5f);
        col.addView(t);

        TextView sub = new TextView(c);
        sub.setText(subtitle);
        sub.setTextColor(COLOR_MUTED);
        sub.setTextSize(12f);
        col.addView(sub);

        Switch sw = new Switch(c);
        sw.setChecked(checked);
        sw.setThumbTintList(ColorStateList.valueOf(COLOR_YELLOW));
        sw.setOnCheckedChangeListener((b, isChecked) -> onChange.accept(isChecked));

        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(sw);
        row.setOnClickListener(v -> sw.setChecked(!sw.isChecked()));
        box.addView(row);
    }

    private static EditText addTextRow(Context c, LinearLayout box, String label, String value, String hint, boolean numeric) {
        TextView tv = new TextView(c);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(13.5f);
        tv.setPadding(dp(c, 4), dp(c, 10), dp(c, 4), dp(c, 4));
        box.addView(tv);

        EditText et = new EditText(c);
        et.setText(value != null ? value : "");
        et.setHint(hint);
        et.setTextColor(Color.WHITE);
        et.setHintTextColor(COLOR_MUTED);
        et.setTextSize(13f);
        if (numeric) et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x26FFFFFF);
        bg.setCornerRadius(dp(c, 12));
        bg.setStroke(dp(c, 1), 0x33FFFFFF);
        et.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 6);
        box.addView(et, lp);
        return et;
    }

    private static void addActionRow(Context c, LinearLayout box, String title, String subtitle, View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(c, 12), dp(c, 11), dp(c, 12), dp(c, 11));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x1AFFFFFF);
        bg.setCornerRadius(dp(c, 14));
        bg.setStroke(dp(c, 1), 0x26FFFFFF);
        row.setBackground(bg);

        TextView t = new TextView(c);
        t.setText(title);
        t.setTextColor(Color.WHITE);
        t.setTextSize(14.5f);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        row.addView(t);

        TextView sub = new TextView(c);
        sub.setText(subtitle);
        sub.setTextColor(COLOR_MUTED);
        sub.setTextSize(12f);
        sub.setTag("subtitle");
        row.addView(sub);

        row.setOnClickListener(onClick);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 6);
        lp.bottomMargin = dp(c, 6);
        box.addView(row, lp);
    }

    public static void showGeneralSheet(Activity activity) {
        showGlassSheet(activity, "General", "yt-dlp version, notifications, privacy & playlists", (c, box, s, sheet) -> {
            String ver = "Tap to update embedded yt-dlp";
            try {
                String v = YoutubeDL.getInstance().version(c.getApplicationContext());
                if (v != null && !v.trim().isEmpty()) ver = "Installed: " + v.trim() + "  •  Tap to update";
            } catch (Throwable ignored) { }

            addActionRow(c, box, "Update yt-dlp", ver, v -> {
                Toast.makeText(c, "Updating yt-dlp...", Toast.LENGTH_SHORT).show();
                Executors.newSingleThreadExecutor().execute(() -> {
                    MusicDownloader.initYtDlp(c.getApplicationContext());
                    boolean ok = MusicDownloader.forceUpdateYtDlp(c.getApplicationContext());
                    String newVer = "";
                    try {
                        String tmp = YoutubeDL.getInstance().version(c.getApplicationContext());
                        if (tmp != null) newVer = tmp.trim();
                    } catch (Throwable ignored) { }
                    final String finalVer = newVer;
                    new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(c,
                            ok ? ("yt-dlp up to date" + (finalVer.isEmpty() ? "" : " (" + finalVer + ")"))
                               : "yt-dlp is already up to date",
                            Toast.LENGTH_SHORT).show());
                });
            });

            addSwitchRow(c, box, "Download notification", "Show progress and completion notifications", s.downloadNotification, v -> { s.downloadNotification = v; s.save(c); });
            addSwitchRow(c, box, "Configure before download", "Show options before starting each download", s.configureBeforeDownload, v -> { s.configureBeforeDownload = v; s.save(c); });
            addSwitchRow(c, box, "Save thumbnail", "Embed and save album artwork", s.saveThumbnail, v -> { s.saveThumbnail = v; s.save(c); });
            addSwitchRow(c, box, "Detailed output", "Log detailed yt-dlp messages while downloading", s.detailedOutput, v -> { s.detailedOutput = v; s.save(c); });

            addSectionHeader(c, box, "Privacy");
            addSwitchRow(c, box, "Incognito", "Disable saving download history", s.incognito, v -> { s.incognito = v; s.save(c); });
            addSwitchRow(c, box, "Disable preview", "Hide artwork thumbnails during download", s.disablePreview, v -> { s.disablePreview = v; s.save(c); });

            addSectionHeader(c, box, "Advanced");
            addSwitchRow(c, box, "Download playlist", "Download multiple tracks from a playlist URL", s.downloadPlaylist, v -> { s.downloadPlaylist = v; s.save(c); });
            addSwitchRow(c, box, "Download archive", "Record downloaded IDs to avoid duplicates", s.downloadArchive, v -> { s.downloadArchive = v; s.save(c); });
            addSwitchRow(c, box, "SponsorBlock", "Remove non-music segments via SponsorBlock API", s.sponsorBlock, v -> { s.sponsorBlock = v; s.save(c); });
        });
    }

    public static void showDirectorySheet(Activity activity) {
        showGlassSheet(activity, "Download directory", "Audio output folder, templates & temp files", (c, box, s, sheet) -> {
            addSectionHeader(c, box, "General");
            EditText etAudio = addTextRow(c, box, "Audio folder", s.audioFolder, "/storage/emulated/0/Music/Musify Downloads", false);
            EditText etCmdDir = addTextRow(c, box, "Custom command directory", s.customCommandDirectory, "/storage/emulated/0/Music/Musify Downloads", false);
            addSwitchRow(c, box, "Save to subdirectory", "Save tracks in artist/playlist subfolders", s.saveToSubdirectory, v -> { s.saveToSubdirectory = v; s.save(c); });

            addSectionHeader(c, box, "Privacy");
            addSwitchRow(c, box, "Private directory", "Store downloads in a .nomedia hidden directory", s.privateDirectory, v -> { s.privateDirectory = v; s.save(c); });

            addSectionHeader(c, box, "Advanced");
            EditText etTemplate = addTextRow(c, box, "Output template", s.outputTemplate, "%(artist,uploader|Unknown Artist)s - %(title)s.%(ext)s", false);
            addSwitchRow(c, box, "Restrict filenames", "Limit filenames to ASCII characters for compatibility", s.restrictFilenames, v -> { s.restrictFilenames = v; s.save(c); });
            addActionRow(c, box, "Clear temporary files", "Delete .part, .ytdl, and temporary audio files", v -> {
                int removed = DownloadSettings.clearTemporaryFiles(c);
                Toast.makeText(c, "Cleared " + removed + " temporary file(s)", Toast.LENGTH_SHORT).show();
            });

            sheet.setOnDismissListener(d -> {
                String a = etAudio.getText() != null ? etAudio.getText().toString().trim() : "";
                if (!a.isEmpty()) s.audioFolder = a;
                String cd = etCmdDir.getText() != null ? etCmdDir.getText().toString().trim() : "";
                if (!cd.isEmpty()) s.customCommandDirectory = cd;
                String tmpl = etTemplate.getText() != null ? etTemplate.getText().toString().trim() : "";
                if (!tmpl.isEmpty()) s.outputTemplate = tmpl;
                s.save(c);
            });
        });
    }

    public static void showFormatSheet(Activity activity) {
        showGlassSheet(activity, "Format", "Audio format, quality, lyrics & stream options", (c, box, s, sheet) -> {
            addSectionHeader(c, box, "Audio");
            String[] qualities = {"Best available (only when converting)", "320 kbps", "256 kbps", "192 kbps", "128 kbps"};
            Dropdown spQual = new Dropdown(c);
            spQual.setItems(qualities);
            spQual.setSelection(Math.max(0, Math.min(qualities.length - 1, s.quality)));
            spQual.setOnItemSelectedListener((pos, item) -> { s.quality = pos; s.save(c); });
            LinearLayout.LayoutParams qualityParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            qualityParams.bottomMargin = dp(c, 8);
            box.addView(spQual, qualityParams);

            String[] convLabels = {"Original (best, no re-encode)", "Convert to MP3", "Convert to M4A", "Convert to FLAC (not lossless, bigger file)", "Convert to OPUS", "Convert to WAV (not lossless, bigger file)"};
            String[] convVals = {"none", "mp3", "m4a", "flac", "opus", "wav"};
            Dropdown spConv = new Dropdown(c);
            spConv.setItems(convLabels);
            int cIdx = 0;
            for (int i = 0; i < convVals.length; i++) if (convVals[i].equals(s.convertFormat)) cIdx = i;
            spConv.setSelection(cIdx);
            spConv.setOnItemSelectedListener((pos, item) -> { s.convertFormat = convVals[pos]; s.save(c); });
            box.addView(spConv);

            addSwitchRow(c, box, "Embed lyrics", "Embed synced/plain lyrics into audio tags", s.embedLyrics, v -> { s.embedLyrics = v; s.save(c); });
            addSwitchRow(c, box, ".lrc sidecar file", "Save synchronized .lrc lyrics next to audio", s.saveLrc, v -> { s.saveLrc = v; s.save(c); });
            addSwitchRow(c, box, "Merge multiple audio streams", "Allow multiple audio streams to be merged into a single file", s.mergeMultipleAudioStreams, v -> { s.mergeMultipleAudioStreams = v; s.save(c); });

            addSectionHeader(c, box, "Advanced");
            addSwitchRow(c, box, "Format sorting", "Sort audio formats with the -S option of yt-dlp", s.formatSortingEnabled, v -> { s.formatSortingEnabled = v; s.save(c); });
            EditText etSort = addTextRow(c, box, "Format sort expression (-S)", s.formatSorting, "e.g. abr,acodec:opus", false);
            addSwitchRow(c, box, "Format selection", "Select the audio format before starting the download", s.formatSelection, v -> { s.formatSelection = v; s.save(c); });

            sheet.setOnDismissListener(d -> {
                s.formatSorting = etSort.getText() != null ? etSort.getText().toString().trim() : "";
                s.save(c);
            });
        });
    }

    public static void showNetworkSheet(Activity activity) {
        showGlassSheet(activity, "Network", "Rate limit, aria2c, proxy, IPv4 & cookies", (c, box, s, sheet) -> {
            addSectionHeader(c, box, "General");
            addSwitchRow(c, box, "Rate limit", "Limit the maximum download speed", s.rateLimitEnabled, v -> { s.rateLimitEnabled = v; s.save(c); });
            EditText etRate = addTextRow(c, box, "Max speed (KB/s)", String.valueOf(s.rateLimitKbps), "1000", true);
            addSwitchRow(c, box, "Download using cellular", "Allow downloading audio on metered mobile networks", s.downloadUsingCellular, v -> { s.downloadUsingCellular = v; s.save(c); });

            addSectionHeader(c, box, "Advanced");
            addSwitchRow(c, box, "Aria2", "Use aria2c as the external parallel downloader", s.useAria2c, v -> { s.useAria2c = v; s.save(c); });
            addSwitchRow(c, box, "Proxy", "Use proxy for internet connections", s.proxyEnabled, v -> { s.proxyEnabled = v; s.save(c); });
            EditText etProxy = addTextRow(c, box, "Proxy URL", s.proxyUrl, "http://127.0.0.1:7890 or socks5://...", false);
            addSwitchRow(c, box, "Multi-threaded download", "Download audio fragments in parallel (-N)", s.multiThreadedDownload, v -> { s.multiThreadedDownload = v; s.save(c); });
            EditText etThreads = addTextRow(c, box, "Concurrent fragments", String.valueOf(s.concurrentFragments), "4", true);
            addSwitchRow(c, box, "Force IPv4", "Make all connections via IPv4 (-4)", s.forceIpv4, v -> { s.forceIpv4 = v; s.save(c); });
            addSwitchRow(c, box, "Cookies", "Use Netscape formatted cookies.txt for downloads", s.cookiesEnabled, v -> { s.cookiesEnabled = v; s.save(c); });
            EditText etCookies = addTextRow(c, box, "Cookies file path", s.cookiesPath, "/storage/emulated/0/Download/cookies.txt", false);

            sheet.setOnDismissListener(d -> {
                try { s.rateLimitKbps = Math.max(50, Integer.parseInt(etRate.getText().toString().trim())); } catch (Exception ignored) { }
                s.proxyUrl = etProxy.getText() != null ? etProxy.getText().toString().trim() : "";
                try { s.concurrentFragments = Math.max(1, Math.min(16, Integer.parseInt(etThreads.getText().toString().trim()))); } catch (Exception ignored) { }
                s.cookiesPath = etCookies.getText() != null ? etCookies.getText().toString().trim() : "";
                s.save(c);
            });
        });
    }

    public static void showCustomCommandSheet(Activity activity) {
        showGlassSheet(activity, "Custom command", "Run yt-dlp with custom command templates", (c, box, s, sheet) -> {
            addSwitchRow(c, box, "Enable custom command template", "Append custom yt-dlp flags to audio downloads", s.commandMode, v -> { s.commandMode = v; s.save(c); });
            EditText etArgs = addTextRow(c, box, "Custom yt-dlp arguments", s.customArgs, "e.g. --audio-format flac --embed-metadata", false);
            sheet.setOnDismissListener(d -> {
                s.customArgs = etArgs.getText() != null ? etArgs.getText().toString().trim() : "";
                s.save(c);
            });
        });
    }

    public interface IntCallback { void onSelected(int index); }
    public interface StringCallback { void onSelected(String value); }

    /**
     * Generic Blur BottomSheet single-choice picker (used for Languages, Appearance / Theme Mode, Blur Type).
     */
    public static void showChoiceBottomSheet(Activity activity, String title, String subtitle,
                                             String[] items, int selectedIndex, IntCallback onSelect) {
        if (activity == null || activity.isFinishing() || items == null) return;
        showGlassSheet(activity, title, subtitle, (c, box, s, sheet) -> {
            for (int i = 0; i < items.length; i++) {
                final int idx = i;
                final boolean selected = (i == selectedIndex);
                LinearLayout row = new LinearLayout(c);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dp(c, 14));
                bg.setColor(selected ? 0x33FFD600 : 0x1AFFFFFF);
                bg.setStroke(dp(c, 1), selected ? 0xAAFFD600 : 0x26FFFFFF);
                row.setBackground(bg);

                TextView tv = new TextView(c);
                tv.setText(items[i]);
                tv.setTextColor(Color.WHITE);
                tv.setTextSize(14.5f);
                tv.setTypeface(tv.getTypeface(), selected ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                if (selected) {
                    TextView ck = new TextView(c);
                    ck.setText("✓");
                    ck.setTextColor(COLOR_YELLOW);
                    ck.setTextSize(16f);
                    ck.setTypeface(ck.getTypeface(), android.graphics.Typeface.BOLD);
                    row.addView(ck);
                }

                row.setOnClickListener(v -> {
                    sheet.dismiss();
                    if (onSelect != null) onSelect.onSelected(idx);
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = dp(c, 8);
                box.addView(row, lp);
            }
        });
    }

    /**
     * Blur BottomSheet for Music Scan Directory selection (quick presets, custom path, and system picker).
     */
    public static void showScanDirectoryBottomSheet(Activity activity, String currentPath,
                                                    StringCallback onPathSelected, Runnable onBrowseSystem) {
        if (activity == null || activity.isFinishing()) return;
        String root = android.os.Environment.getExternalStorageDirectory().getAbsolutePath();
        String[] presets = {
                root,
                root + "/Music",
                root + "/Music/Musify Downloads",
                root + "/Download"
        };
        showGlassSheet(activity, "Music Scan Directory", "Choose where Musify scans for audio files", (c, box, s, sheet) -> {
            addSectionHeader(c, box, "Quick folders");
            for (String p : presets) {
                boolean active = p.equals(currentPath);
                addActionRow(c, box, p.equals(root) ? "Internal Storage (All)" : p.substring(root.length() + 1),
                        (active ? "✓ Current  •  " : "") + p, v -> {
                            sheet.dismiss();
                            if (onPathSelected != null) onPathSelected.onSelected(p);
                        });
            }

            addSectionHeader(c, box, "Custom path");
            EditText etPath = addTextRow(c, box, "Directory path", currentPath, root + "/Music", false);

            addActionRow(c, box, "Apply custom path", "Save path above and rescan library", v -> {
                String val = etPath.getText() != null ? etPath.getText().toString().trim() : "";
                if (!val.isEmpty()) {
                    sheet.dismiss();
                    if (onPathSelected != null) onPathSelected.onSelected(val);
                }
            });

            if (onBrowseSystem != null) {
                addActionRow(c, box, "Browse system folder…", "Open Android folder picker", v -> {
                    sheet.dismiss();
                    onBrowseSystem.run();
                });
            }
        });
    }

    /**
     * Blur BottomSheet for Manage Account Details.
     */
    public static void showAccountDetailsBottomSheet(Activity activity, Runnable onOpenFullAccount, Runnable onSignIn) {
        // Account / Xoeris auth removed in open-source build.
        return;
    }
}
