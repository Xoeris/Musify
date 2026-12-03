package com.xoeris.android.app.musify.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.manager.LyricsBulkController;
import com.xoeris.android.app.musify.activity.LyricsManagerBulkActivity;

/**
 * Keeps the batch lyrics download alive while the user is somewhere else.
 *
 * <p>Without this, leaving the app would take the run down with it. The
 * service is a foreground one, so the download keeps going and the progress
 * can be followed from the notification.
 */
public class LyricsBulkService extends Service {

    private static final String TAG = "LyricsBulk";
    private static final String CHANNEL_ID = "lyrics_bulk_download";
    private static final int NOTIFICATION_ID = 0x1B7C;

    public static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        try {
            final NotificationManager manager =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) return;
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return;
            final NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    context.getString(R.string.lyrics_bulk_channel_name),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(context.getString(R.string.lyrics_bulk_channel_description));
            channel.setShowBadge(false);
            manager.createNotificationChannel(channel);
        } catch (Throwable t) {
            Log.w(TAG, "could not create the channel: " + t.getMessage());
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        ensureChannel(this);
        startForeground(NOTIFICATION_ID, buildNotification());
        // The service only has to keep the process alive. The run itself is
        // held by the controller, so it survives this service being stopped
        // and started again.
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        try {
            stopForeground(true);
        } catch (Throwable ignored) {}
        super.onDestroy();
    }

    private Notification buildNotification() {
        final LyricsBulkController controller = LyricsBulkController.get();
        final int done = controller.getProcessedCount();
        final int total = controller.getTotal();

        final Intent open = new Intent(this, LyricsManagerBulkActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        final PendingIntent pending = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        final String title = controller.isRunning()
                ? getString(R.string.lyrics_bulk_notification_running)
                : getString(R.string.lyrics_bulk_notification_done);

        final String text = controller.isRunning()
                ? getString(R.string.lyrics_bulk_notification_progress, done, total)
                : getString(R.string.lyrics_bulk_notification_summary,
                        controller.getSyncedCount(), controller.getUnsyncedCount(),
                        controller.getNotFoundCount(), controller.getFailedCount());

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_file_download)
                .setOngoing(controller.isRunning())
                .setOnlyAlertOnce(true)
                .setContentIntent(pending)
                .setProgress(Math.max(total, 1), done, false)
                .build();
    }
}
