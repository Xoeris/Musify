package com.xoeris.android.app.musify.utils;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.activity.MainActivity;

/**
 * Posts and updates Android status-bar notifications for active and completed music downloads.
 */
public final class DownloadNotificationHelper {

    public static final String CHANNEL_ID = "musify_downloads";
    private static final int NOTIF_ID_PROGRESS = 4201;
    private static final int NOTIF_ID_DONE = 4202;

    private static volatile long lastUpdateMs = 0L;

    private DownloadNotificationHelper() { }

    private static NotificationManager ensureChannel(Context ctx) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID,
                        "Music Downloads",
                        NotificationManager.IMPORTANCE_LOW
                );
                ch.setDescription("Shows progress and completion status for music downloads");
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
        }
        return nm;
    }

    private static PendingIntent contentIntent(Context ctx) {
        Intent intent = new Intent(ctx, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getActivity(ctx, 4200, intent, flags);
    }

    public static void updateProgress(Context ctx, String activeTitle, String stage,
                                      int itemPercent, int completed, int failed, int total, boolean force) {
        if (ctx == null) return;
        long now = System.currentTimeMillis();
        if (!force && (now - lastUpdateMs) < 400L) return;
        lastUpdateMs = now;

        NotificationManager nm = ensureChannel(ctx);
        if (nm == null) return;

        int done = completed + failed;
        String title;
        int progressVal;
        if (total > 1) {
            title = "Downloading (" + done + "/" + total + ")";
            progressVal = Math.max(0, Math.min(100, (int) (((done + (itemPercent / 100f)) / total) * 100f)));
        } else {
            title = "Downloading " + (activeTitle != null ? activeTitle : "audio");
            progressVal = Math.max(0, Math.min(100, itemPercent));
        }

        String text = (activeTitle != null && total > 1 ? activeTitle + " · " : "")
                + (stage != null ? stage : "Downloading...")
                + " (" + progressVal + "%)";

        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_file_download)
                .setContentTitle(title)
                .setContentText(text)
                .setSubText(failed > 0 ? (failed + " failed") : null)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setProgress(100, progressVal, itemPercent <= 0 && done == 0)
                .setContentIntent(contentIntent(ctx));

        try {
            nm.notify(NOTIF_ID_PROGRESS, b.build());
        } catch (SecurityException ignored) { }
    }

    public static void showFinished(Context ctx, int completed, int failed, int total, String lastTitle) {
        if (ctx == null) return;
        NotificationManager nm = ensureChannel(ctx);
        if (nm == null) return;

        nm.cancel(NOTIF_ID_PROGRESS);

        String title;
        String text;
        if (failed == 0 && completed > 0) {
            title = completed == 1 ? "Download complete" : ("Downloaded " + completed + " tracks");
            text = completed == 1 && lastTitle != null ? lastTitle : "Saved to Music/Musify Downloads";
        } else if (completed > 0) {
            title = "Downloads finished";
            text = completed + " downloaded, " + failed + " failed";
        } else {
            title = "Download failed";
            text = (failed == 1 && lastTitle != null) ? lastTitle : (failed + " track(s) failed");
        }

        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_file_download)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(false)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(contentIntent(ctx));

        try {
            nm.notify(NOTIF_ID_DONE, b.build());
        } catch (SecurityException ignored) { }
    }
}
