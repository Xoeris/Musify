package com.xoeris.android.app.musify.optimization;

import android.app.ActivityManager;
import android.content.Context;
import android.util.Log;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/* AdvancedMemoryManager restoration. */
public class AdvancedMemoryManager {
    private static final String TAG = "MemoryManager";
    private static AdvancedMemoryManager instance;
    private final ActivityManager activityManager;
    private final Context context;
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);
    private final ConcurrentHashMap<String, WeakReference<Object>> trackedObjects = new ConcurrentHashMap<>();
    private final List<MemoryListener> memoryListeners = new ArrayList<>();

    public interface MemoryListener {
        void onLowMemory();
    }

    private AdvancedMemoryManager(Context context) {
        this.context = context.getApplicationContext();
        this.activityManager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
    }

    public static synchronized AdvancedMemoryManager getInstance(Context context) {
        if (instance == null) instance = new AdvancedMemoryManager(context);
        return instance;
    }

    public void startMemoryMonitoring() {
        this.scheduler.scheduleAtFixedRate(this::checkMemory, 30, 30, TimeUnit.SECONDS);
    }

    public void handleMemoryPressure(int level) {
        checkMemory();
    }

    public void handleCriticalMemory() {
        System.gc();
    }

    private void checkMemory() {
        ActivityManager.MemoryInfo memInfo = new ActivityManager.MemoryInfo();
        activityManager.getMemoryInfo(memInfo);
        if (memInfo.lowMemory) {
            Log.w(TAG, "Low memory detected!");
            synchronized (memoryListeners) {
                for (MemoryListener l : memoryListeners) l.onLowMemory();
            }
            System.gc();
        }
        cleanupTracked();
    }

    private void cleanupTracked() {
        trackedObjects.entrySet().removeIf(entry -> entry.getValue().get() == null);
    }

    public void track(String key, Object obj) { trackedObjects.put(key, new WeakReference<>(obj)); }
    public void addListener(MemoryListener l) { synchronized (memoryListeners) { memoryListeners.add(l); } }

    public void shutdown() {
        scheduler.shutdown();
        trackedObjects.clear();
        memoryListeners.clear();
    }
}

