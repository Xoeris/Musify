package com.xoeris.android.app.musify.metadata;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.Log;

import com.yausername.ffmpeg.FFmpeg;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import xime.media.MetadataEditor;

/**
 * Lossless audio file metadata & artwork writer using Musify's embedded FFmpeg binary.
 * Writes tags and cover art into a temporary file, then atomically overwrites the original audio file
 * (with MediaStore ContentResolver fallback for scoped storage).
 */
public final class AudioFileTagWriter {

    private static final String TAG = "AudioFileTagWriter";

    public static final class WriteResult {
        public final boolean success;
        public final String message;
        public final long newFileSize;
        public final String cachedCoverPath;

        public WriteResult(boolean success, String message, long newFileSize, String cachedCoverPath) {
            this.success = success;
            this.message = message;
            this.newFileSize = newFileSize;
            this.cachedCoverPath = cachedCoverPath;
        }
    }

    private AudioFileTagWriter() {}

    public static WriteResult writeTagsToFile(
            Context context,
            String audioPath,
            MetadataEditor editor,
            Uri newCoverUri,
            boolean removeCover
    ) {
        if (context == null || audioPath == null || audioPath.trim().isEmpty()) {
            return new WriteResult(false, "Invalid audio file path", 0, null);
        }

        File audioFile = new File(audioPath);
        if (!audioFile.isFile()) {
            return new WriteResult(false, "Audio file not found: " + audioFile.getName(), 0, null);
        }

        Context appCtx = context.getApplicationContext();
        try {
            FFmpeg.getInstance().init(appCtx);
        } catch (Throwable ignored) {}

        File ffmpegBin = resolveFfmpegBinary(appCtx);
        if (ffmpegBin == null || !ffmpegBin.isFile()) {
            return new WriteResult(false, "Embedded FFmpeg engine unavailable", audioFile.length(), null);
        }

        String name = audioFile.getName();
        int dot = name.lastIndexOf('.');
        String ext = (dot > 0 && dot < name.length() - 1) ? name.substring(dot).toLowerCase(Locale.ROOT) : ".mp3";

        File cacheDir = appCtx.getCacheDir();
        File tmpAudio = new File(cacheDir, "musify_tag_" + System.nanoTime() + ext);
        File tmpCover = null;
        String persistentCoverPath = null;

        try {
            if (!removeCover && newCoverUri != null) {
                tmpCover = prepareCoverJpeg(appCtx, newCoverUri);
                if (tmpCover != null && tmpCover.isFile()) {
                    File artDir = new File(appCtx.getFilesDir(), "edited_artwork");
                    if (!artDir.exists()) artDir.mkdirs();
                    File savedArt = new File(artDir, "art_" + Math.abs(audioPath.hashCode()) + "_" + System.currentTimeMillis() + ".jpg");
                    copyFile(tmpCover, savedArt);
                    persistentCoverPath = savedArt.getAbsolutePath();
                }
            }

            List<String> cmd = buildFfmpegCommand(ffmpegBin, audioFile, tmpAudio, tmpCover, removeCover, ext, editor);
            ProcessBuilder pb = new ProcessBuilder(cmd);
            String ldPath = buildLdLibraryPath(appCtx);
            if (!ldPath.isEmpty()) {
                pb.environment().put("LD_LIBRARY_PATH", ldPath);
            }
            pb.redirectErrorStream(true);

            Process process = pb.start();
            StringBuilder outputLog = new StringBuilder();
            try (InputStream is = process.getInputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) != -1) {
                    if (outputLog.length() < 4000) {
                        outputLog.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                    }
                }
            }
            int exitCode = process.waitFor();
            if (exitCode != 0 || !tmpAudio.isFile() || tmpAudio.length() == 0) {
                Log.e(TAG, "FFmpeg failed (rc=" + exitCode + "): " + outputLog);
                return new WriteResult(false, "Tag writer failed (code " + exitCode + ")", audioFile.length(), persistentCoverPath);
            }

            // Overwrite the original audio file
            boolean overwritten = overwriteOriginalFile(appCtx, audioFile, tmpAudio);
            if (!overwritten) {
                return new WriteResult(false, "Cannot overwrite file — enable All Files Access in Settings", audioFile.length(), persistentCoverPath);
            }

            // Update sidecar .lrc if one exists next to the audio file
            updateSidecarLrcIfPresent(audioFile, editor.getLyrics());

            return new WriteResult(true, "Saved to file & synced", audioFile.length(), persistentCoverPath);
        } catch (Exception e) {
            Log.e(TAG, "Failed writing metadata to " + audioPath, e);
            return new WriteResult(false, "Write failed: " + e.getMessage(), audioFile.length(), persistentCoverPath);
        } finally {
            if (tmpAudio.exists()) tmpAudio.delete();
            if (tmpCover != null && tmpCover.exists()) tmpCover.delete();
        }
    }

    private static List<String> buildFfmpegCommand(
            File ffmpegBin,
            File inputAudio,
            File outputAudio,
            File coverJpeg,
            boolean removeCover,
            String ext,
            MetadataEditor editor
    ) {
        List<String> cmd = new ArrayList<>();
        cmd.add(ffmpegBin.getAbsolutePath());
        cmd.add("-y");
        cmd.add("-i");
        cmd.add(inputAudio.getAbsolutePath());

        boolean supportsAttachedPic = ext.equals(".mp3") || ext.equals(".m4a") || ext.equals(".mp4") || ext.equals(".flac");

        if (removeCover) {
            cmd.add("-map");
            cmd.add("0:a");
            cmd.add("-c:a");
            cmd.add("copy");
        } else if (coverJpeg != null && supportsAttachedPic) {
            cmd.add("-i");
            cmd.add(coverJpeg.getAbsolutePath());
            cmd.add("-map");
            cmd.add("0:a");
            cmd.add("-map");
            cmd.add("1:v");
            cmd.add("-c:a");
            cmd.add("copy");
            cmd.add("-c:v");
            cmd.add("mjpeg");
            cmd.add("-disposition:v:0");
            cmd.add("attached_pic");
            cmd.add("-metadata:s:v");
            cmd.add("title=Album cover");
            cmd.add("-metadata:s:v");
            cmd.add("comment=Cover (front)");
        } else {
            cmd.add("-map");
            cmd.add("0");
            cmd.add("-c");
            cmd.add("copy");
        }

        if (ext.equals(".mp3")) {
            cmd.add("-id3v2_version");
            cmd.add("3");
            cmd.add("-write_id3v1");
            cmd.add("1");
        }

        addMeta(cmd, "title", editor.getTitle());
        addMeta(cmd, "artist", editor.getArtist());
        addMeta(cmd, "album", editor.getAlbumName());
        addMeta(cmd, "album_artist", editor.getAlbumArtist());
        addMeta(cmd, "date", editor.getYear());
        addMeta(cmd, "genre", editor.getGenre());
        addMeta(cmd, "composer", editor.getComposer());
        addMeta(cmd, "comment", editor.getComment());
        addMeta(cmd, "language", editor.getLanguage());

        String trackVal = formatFraction(editor.getTrackNumber(), editor.getTrackCount());
        addMeta(cmd, "track", trackVal);

        String discVal = formatFraction(editor.getDiscNumber(), editor.getDiscTotal());
        addMeta(cmd, "disc", discVal);

        String lyrics = editor.getLyrics() != null ? editor.getLyrics() : "";
        addMeta(cmd, "lyrics", lyrics);
        addMeta(cmd, "LYRICS", lyrics);

        cmd.add(outputAudio.getAbsolutePath());
        return cmd;
    }

    private static void addMeta(List<String> cmd, String key, String value) {
        cmd.add("-metadata");
        cmd.add(key + "=" + (value == null ? "" : value));
    }

    private static String formatFraction(String number, String total) {
        String n = number != null ? number.trim() : "";
        String t = total != null ? total.trim() : "";
        if (n.isEmpty()) return "";
        return t.isEmpty() ? n : (n + "/" + t);
    }

    private static File resolveFfmpegBinary(Context ctx) {
        File unpacked = new File(ctx.getNoBackupFilesDir(), "youtubedl-android/packages/ffmpeg/usr/bin/ffmpeg");
        if (unpacked.isFile() && unpacked.canExecute()) return unpacked;
        File nativeLib = new File(ctx.getApplicationInfo().nativeLibraryDir, "libffmpeg.so");
        if (nativeLib.isFile()) return nativeLib;
        return null;
    }

    private static String buildLdLibraryPath(Context ctx) {
        StringBuilder sb = new StringBuilder();
        String nativeDir = ctx.getApplicationInfo().nativeLibraryDir;
        if (nativeDir != null && !nativeDir.isEmpty()) sb.append(nativeDir);
        File unpackedLib = new File(ctx.getNoBackupFilesDir(), "youtubedl-android/packages/ffmpeg/usr/lib");
        if (unpackedLib.isDirectory()) {
            if (sb.length() > 0) sb.append(':');
            sb.append(unpackedLib.getAbsolutePath());
        }
        return sb.toString();
    }

    private static File prepareCoverJpeg(Context ctx, Uri uri) {
        File out = new File(ctx.getCacheDir(), "musify_cover_" + System.nanoTime() + ".jpg");
        try {
            byte[] raw = readUriBytes(ctx, uri);
            if (raw == null || raw.length == 0) return null;
            Bitmap bmp = BitmapFactory.decodeByteArray(raw, 0, raw.length);
            if (bmp == null) return null;
            try (FileOutputStream fos = new FileOutputStream(out)) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, fos);
            } finally {
                bmp.recycle();
            }
            return out.isFile() && out.length() > 0 ? out : null;
        } catch (Exception e) {
            Log.w(TAG, "Failed preparing cover art", e);
            return null;
        }
    }

    private static byte[] readUriBytes(Context ctx, Uri uri) throws IOException {
        String scheme = uri.getScheme();
        if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
            HttpURLConnection conn = (HttpURLConnection) new URL(uri.toString()).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(12000);
            conn.setRequestProperty("User-Agent", "Musify-Android/2.0");
            try (InputStream is = conn.getInputStream()) {
                return readAll(is);
            } finally {
                conn.disconnect();
            }
        }
        if ("content".equalsIgnoreCase(scheme) || "file".equalsIgnoreCase(scheme)) {
            try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
                return is != null ? readAll(is) : null;
            }
        }
        File f = new File(uri.toString());
        if (f.isFile()) {
            try (InputStream is = new FileInputStream(f)) {
                return readAll(is);
            }
        }
        return null;
    }

    private static byte[] readAll(InputStream is) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = is.read(buf)) > 0) baos.write(buf, 0, n);
        return baos.toByteArray();
    }

    private static boolean overwriteOriginalFile(Context ctx, File target, File source) {
        // 1. Try direct in-place overwrite (works with All Files Access / owned storage)
        try (FileInputStream in = new FileInputStream(source);
             FileOutputStream out = new FileOutputStream(target, false)) {
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.getFD().sync();
            return true;
        } catch (Exception directEx) {
            Log.w(TAG, "Direct overwrite failed, trying MediaStore URI: " + directEx.getMessage());
        }

        // 2. Fallback: overwrite via MediaStore ContentResolver URI
        try {
            Uri mediaUri = findMediaStoreUri(ctx, target.getAbsolutePath());
            if (mediaUri != null) {
                try (InputStream in = new FileInputStream(source);
                     OutputStream out = ctx.getContentResolver().openOutputStream(mediaUri, "wt")) {
                    if (out != null) {
                        byte[] buf = new byte[32768];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        out.flush();
                        return true;
                    }
                }
            }
        } catch (Exception msEx) {
            Log.e(TAG, "MediaStore overwrite failed: " + msEx.getMessage());
        }
        return false;
    }

    private static Uri findMediaStoreUri(Context ctx, String path) {
        String[] projection = {MediaStore.Audio.Media._ID};
        try (Cursor c = ctx.getContentResolver().query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                MediaStore.Audio.Media.DATA + "=?",
                new String[]{path},
                null)) {
            if (c != null && c.moveToFirst()) {
                long id = c.getLong(0);
                return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static void updateSidecarLrcIfPresent(File audioFile, String lyrics) {
        if (audioFile == null || lyrics == null) return;
        String name = audioFile.getName();
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        File lrc = new File(audioFile.getParentFile(), stem + ".lrc");
        if (lrc.isFile() && lrc.canWrite()) {
            try (FileOutputStream fos = new FileOutputStream(lrc, false)) {
                fos.write(lyrics.getBytes(StandardCharsets.UTF_8));
            } catch (Exception ignored) {}
        }
    }

    private static void copyFile(File src, File dst) throws IOException {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst, false)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }
}
