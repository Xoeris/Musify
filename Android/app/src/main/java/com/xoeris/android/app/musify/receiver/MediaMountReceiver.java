package com.xoeris.android.app.musify.receiver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.xoeris.android.app.musify.service.MusicScannerService;

public class MediaMountReceiver extends BroadcastReceiver {
    
    private static final String TAG = "MediaMountReceiver";
    
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        
        if (action == null) return;
        
        Log.d(TAG, "Received media event: " + action);
        
        switch (action) {
            case Intent.ACTION_MEDIA_MOUNTED:
                Log.d(TAG, "External storage mounted");
                handleMediaMounted(context, intent);
                break;
                
            case Intent.ACTION_MEDIA_UNMOUNTED:
                Log.d(TAG, "External storage unmounted");
                handleMediaUnmounted(context, intent);
                break;
                
            case Intent.ACTION_MEDIA_EJECT:
                Log.d(TAG, "External storage ejected");
                handleMediaUnmounted(context, intent);
                break;
                
            case Intent.ACTION_MEDIA_REMOVED:
                Log.d(TAG, "External storage removed");
                handleMediaUnmounted(context, intent);
                break;
                
            case Intent.ACTION_MEDIA_SCANNER_STARTED:
                Log.d(TAG, "Media scanner started");
                handleMediaScannerStarted(context, intent);
                break;
                
            case Intent.ACTION_MEDIA_SCANNER_FINISHED:
                Log.d(TAG, "Media scanner finished");
                handleMediaScannerFinished(context, intent);
                break;
                
            default:
                Log.d(TAG, "Unhandled media action: " + action);
                break;
        }
    }
    
    private void handleMediaMounted(Context context, Intent intent) {
        // Start musify scanner service when new media is mounted
        Intent scannerIntent = new Intent(context, MusicScannerService.class);
        context.startService(scannerIntent);
        
        // Broadcast local update
        Intent updateIntent = new Intent(MusicScannerService.ACTION_MUSIC_UPDATED);
        updateIntent.putExtra("reason", "media_mounted");
        updateIntent.putExtra("path", intent.getData() != null ? intent.getData().getPath() : "unknown");
        LocalBroadcastManager.getInstance(context).sendBroadcast(updateIntent);
    }
    
    private void handleMediaUnmounted(Context context, Intent intent) {
        // Broadcast local update for media unmounted
        Intent updateIntent = new Intent(MusicScannerService.ACTION_MUSIC_UPDATED);
        updateIntent.putExtra("reason", "media_unmounted");
        updateIntent.putExtra("path", intent.getData() != null ? intent.getData().getPath() : "unknown");
        LocalBroadcastManager.getInstance(context).sendBroadcast(updateIntent);
    }
    
    private void handleMediaScannerStarted(Context context, Intent intent) {
        // Media scanner started - we can pause our own scanning to avoid conflicts
        Log.d(TAG, "System media scanner started, pausing our scanner");
        
        Intent updateIntent = new Intent(MusicScannerService.ACTION_MUSIC_UPDATED);
        updateIntent.putExtra("reason", "system_scan_started");
        LocalBroadcastManager.getInstance(context).sendBroadcast(updateIntent);
    }
    
    private void handleMediaScannerFinished(Context context, Intent intent) {
        // Media scanner finished - trigger our own scan to update database
        Log.d(TAG, "System media scanner finished, triggering our scan");
        
        Intent scannerIntent = new Intent(context, MusicScannerService.class);
        context.startService(scannerIntent);
        
        Intent updateIntent = new Intent(MusicScannerService.ACTION_MUSIC_UPDATED);
        updateIntent.putExtra("reason", "system_scan_finished");
        LocalBroadcastManager.getInstance(context).sendBroadcast(updateIntent);
    }
}

