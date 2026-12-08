package com.xoeris.android.app.musify.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;

import java.io.File;

/**
 * Unified persistent downloader settings (General, Download directory, Format, Network, Custom command)
 * shared across SettingsFragment, DownloadFragment, and MusicDownloader.
 */
public final class DownloadSettings {

    public static final String PREFS_NAME = "musify_download_options";

    // General
    public boolean downloadNotification = true;
    public boolean configureBeforeDownload = false;
    public boolean saveThumbnail = true;
    public boolean detailedOutput = false;
    public boolean incognito = false;
    public boolean disablePreview = false;
    public boolean downloadPlaylist = true;
    public boolean downloadArchive = false;
    public boolean sponsorBlock = false;

    // Download directory
    public String audioFolder = "";
    public String customCommandDirectory = "";
    public boolean saveToSubdirectory = false;
    public boolean privateDirectory = false;
    public String outputTemplate = "%(artist,uploader|Unknown Artist)s - %(title)s.%(ext)s";
    public boolean restrictFilenames = false;

    // Format
    public int quality = 0; // 0=Best/320k, 1=256k, 2=192k, 3=128k
    public String audioFormat = "default";
    public String convertFormat = "none";
    public boolean embedLyrics = true;
    public boolean saveLrc = true;
    public boolean mergeMultipleAudioStreams = false;
    public boolean embedSubtitles = false;
    public String subtitleLanguages = "en";
    public boolean formatSortingEnabled = false;
    public String formatSorting = "";
    public boolean formatSelection = false;

    // Network
    public boolean rateLimitEnabled = false;
    public int rateLimitKbps = 1000;
    public boolean downloadUsingCellular = true;
    public boolean useAria2c = true;
    public boolean proxyEnabled = false;
    public String proxyUrl = "";
    public boolean multiThreadedDownload = true;
    public int concurrentFragments = 4;
    public boolean forceIpv4 = false;
    public boolean cookiesEnabled = false;
    public String cookiesPath = "";

    // Custom command
    public boolean commandMode = false;
    public String customArgs = "";

    public static DownloadSettings load(Context ctx) {
        DownloadSettings s = new DownloadSettings();
        if (ctx == null) return s;
        SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String defaultDir = new File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                "Musify Downloads").getAbsolutePath();

        // General
        s.downloadNotification = sp.getBoolean("download_notification", true);
        s.configureBeforeDownload = sp.getBoolean("configure_before_download", false);
        s.saveThumbnail = sp.getBoolean("save_cover", true);
        s.detailedOutput = sp.getBoolean("detailed_output", false);
        s.incognito = sp.getBoolean("incognito", false);
        s.disablePreview = sp.getBoolean("disable_preview", false);
        s.downloadPlaylist = sp.getBoolean("download_playlist", true);
        s.downloadArchive = sp.getBoolean("download_archive", false);
        s.sponsorBlock = sp.getBoolean("sponsorblock", false);

        // Directory
        s.audioFolder = sp.getString("audio_folder", defaultDir);
        if (s.audioFolder == null || s.audioFolder.trim().isEmpty()) s.audioFolder = defaultDir;
        s.customCommandDirectory = sp.getString("custom_command_dir", defaultDir);
        s.saveToSubdirectory = sp.getBoolean("save_to_subdirectory", false);
        s.privateDirectory = sp.getBoolean("private_directory", false);
        s.outputTemplate = sp.getString("output_template", "%(artist,uploader|Unknown Artist)s - %(title)s.%(ext)s");
        s.restrictFilenames = sp.getBoolean("restrict_filenames", false);

        // Format
        s.quality = sp.getInt("quality", 0);
        s.audioFormat = sp.getString("audio_format", "default");
        MusicDownloader.migrateToOriginalAudio(sp);
        s.convertFormat = sp.getString("convert_format", "none");
        s.embedLyrics = sp.getBoolean("embed_lyrics", true);
        s.saveLrc = sp.getBoolean("save_lrc", true);
        s.mergeMultipleAudioStreams = sp.getBoolean("merge_multi_audio", false);
        s.embedSubtitles = sp.getBoolean("embed_subtitles", false);
        s.subtitleLanguages = sp.getString("subtitle_langs", "en");
        s.formatSortingEnabled = sp.getBoolean("format_sorting_enabled", false);
        s.formatSorting = sp.getString("format_sorting", "");
        s.formatSelection = sp.getBoolean("format_selection", false);

        // Network
        s.rateLimitEnabled = sp.getBoolean("rate_limit_enabled", false);
        s.rateLimitKbps = sp.getInt("rate_limit_kbps", 1000);
        s.downloadUsingCellular = sp.getBoolean("download_cellular", true);
        s.useAria2c = sp.getBoolean("use_aria2c", true);
        s.proxyEnabled = sp.getBoolean("proxy_enabled", false);
        s.proxyUrl = sp.getString("proxy_url", "");
        s.multiThreadedDownload = sp.getBoolean("multi_threaded_download", true);
        s.concurrentFragments = sp.getInt("concurrent_fragments", 4);
        s.forceIpv4 = sp.getBoolean("force_ipv4", false);
        s.cookiesEnabled = sp.getBoolean("cookies_enabled", false);
        s.cookiesPath = sp.getString("cookies_path", "");

        // Custom command
        s.commandMode = sp.getBoolean("command_mode", false);
        s.customArgs = sp.getString("custom_args", "");
        return s;
    }

    public void save(Context ctx) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putBoolean("download_notification", downloadNotification)
                .putBoolean("configure_before_download", configureBeforeDownload)
                .putBoolean("save_cover", saveThumbnail)
                .putBoolean("detailed_output", detailedOutput)
                .putBoolean("incognito", incognito)
                .putBoolean("disable_preview", disablePreview)
                .putBoolean("download_playlist", downloadPlaylist)
                .putBoolean("download_archive", downloadArchive)
                .putBoolean("sponsorblock", sponsorBlock)
                .putString("audio_folder", audioFolder)
                .putString("custom_command_dir", customCommandDirectory)
                .putBoolean("save_to_subdirectory", saveToSubdirectory)
                .putBoolean("private_directory", privateDirectory)
                .putString("output_template", outputTemplate)
                .putBoolean("restrict_filenames", restrictFilenames)
                .putInt("quality", quality)
                .putString("audio_format", audioFormat)
                .putString("convert_format", convertFormat)
                .putBoolean("embed_lyrics", embedLyrics)
                .putBoolean("save_lrc", saveLrc)
                .putBoolean("merge_multi_audio", mergeMultipleAudioStreams)
                .putBoolean("embed_subtitles", embedSubtitles)
                .putString("subtitle_langs", subtitleLanguages)
                .putBoolean("format_sorting_enabled", formatSortingEnabled)
                .putString("format_sorting", formatSorting)
                .putBoolean("format_selection", formatSelection)
                .putBoolean("rate_limit_enabled", rateLimitEnabled)
                .putInt("rate_limit_kbps", rateLimitKbps)
                .putBoolean("download_cellular", downloadUsingCellular)
                .putBoolean("use_aria2c", useAria2c)
                .putBoolean("proxy_enabled", proxyEnabled)
                .putString("proxy_url", proxyUrl)
                .putBoolean("multi_threaded_download", multiThreadedDownload)
                .putInt("concurrent_fragments", concurrentFragments)
                .putBoolean("force_ipv4", forceIpv4)
                .putBoolean("cookies_enabled", cookiesEnabled)
                .putString("cookies_path", cookiesPath)
                .putBoolean("command_mode", commandMode)
                .putString("custom_args", customArgs)
                .apply();
    }

    public static int clearTemporaryFiles(Context ctx) {
        DownloadSettings s = load(ctx);
        int deleted = 0;
        File[] dirs = {
                new File(s.audioFolder),
                ctx != null ? ctx.getCacheDir() : null
        };
        for (File dir : dirs) {
            if (dir == null || !dir.isDirectory()) continue;
            File[] files = dir.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (!f.isFile()) continue;
                String n = f.getName();
                if (n.endsWith(".part") || n.endsWith(".ytdl") || n.endsWith(".tmp") || n.startsWith(".embed_")) {
                    if (f.delete()) deleted++;
                }
            }
        }
        return deleted;
    }
}
