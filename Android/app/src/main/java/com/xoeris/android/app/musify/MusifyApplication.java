package com.xoeris.android.app.musify;

import android.app.Application;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.PowerManager;
import android.util.Log;

import com.xoeris.android.app.musify.optimization.AdvancedMemoryManager;
import com.xoeris.android.app.musify.optimization.NetworkOptimizer;
import com.xoeris.android.app.musify.optimization.BackgroundTaskManager;
import com.xoeris.android.app.musify.optimization.ReactiveStreamManager;
import com.xoeris.android.app.musify.optimization.LottieAnimationOptimizer;
import com.xoeris.android.app.musify.cloud.PlaylistCloudSync;
import com.xoeris.android.app.musify.fragment.SettingsFragment;

import xime.core.system.build.ConfigProjectBuild;
import xime.graphics.perf.DeviceProfile;
import xime.media.ui.PlayerActivityLifecycleCallbacks;
import com.xoeris.android.app.musify.utils.GlobalMiniPlayerManager;

@SuppressWarnings("all")
public class MusifyApplication extends Application {

    private static final String TAG = "MusifyApplication";
    
    // Global optimization components
    private AdvancedMemoryManager memoryManager;
    private NetworkOptimizer networkOptimizer;
    private BackgroundTaskManager backgroundTaskManager;
    private ReactiveStreamManager reactiveStreamManager;
    private LottieAnimationOptimizer lottieOptimizer;
    private static MusifyApplication instance;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        com.xoeris.android.app.musify.utils.TabletSplitManager.init(this);

        registerActivityLifecycleCallbacks(new PlayerActivityLifecycleCallbacks(
                new PlayerActivityLifecycleCallbacks.Host() {
                    @Override public boolean shouldShowPlayer(Activity activity) {
                        String name = activity.getClass().getSimpleName();
                        return !"SplashActivity".equals(name)
                                && !"PlayerOverlayActivity".equals(name);
                    }
                    @Override public void showPlayer(Activity activity) {
                        GlobalMiniPlayerManager.show(activity);
                    }
                    @Override public void hidePlayer(Activity activity) {
                        GlobalMiniPlayerManager.hide(activity);
                    }
                }));

        ConfigProjectBuild.init(BuildConfig.class); // BuildConfig dari app module

        // Calibrate what this device can afford (RAM class, core count, Android
        // version, thermal state, power saver). The render stack uses it to pick
        // the blur quality, the background animation rate and the spectrum rate,
        // so a weak device does less work instead of running hot.
        DeviceProfile.init(this);
        registerPowerSaveReceiver();

        Log.d(TAG, "Initializing Music Application with advanced optimizations");
        
        // Apply theme settings when app starts
        SettingsFragment.applyTheme(this);
        
        // Initialize global optimization components
        initializeOptimizationComponents();
        
        // Schedule background maintenance tasks
        scheduleBackgroundTasks();

        // Cloud playlist sync: restore on fresh install + backup immediately on every launch
        PlaylistCloudSync.syncOnStartup(this);

        // Keep playlists backed up automatically every 1 minute
        PlaylistCloudSync.startPeriodicSync(this);

        Log.d(TAG, "Application initialization completed successfully");
    }
    
    private static IntentFilter powerSaveFilter() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        filter.addAction(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(Intent.ACTION_POWER_CONNECTED);
        filter.addAction(Intent.ACTION_POWER_DISCONNECTED);
        return filter;
    }

    /**
     * Power saver mode can be switched on at any time, so the render stack has to
     * be told about it. Without this the device keeps the full effect pipeline
     * while the system is already asking for less.
     */
    private void registerPowerSaveReceiver() {
        try {
            registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (intent == null) return;
                    String action = intent.getAction();
                    if (PowerManager.ACTION_POWER_SAVE_MODE_CHANGED.equals(action)
                            || Intent.ACTION_BATTERY_CHANGED.equals(action)
                            || Intent.ACTION_POWER_CONNECTED.equals(action)
                            || Intent.ACTION_POWER_DISCONNECTED.equals(action)) {
                        DeviceProfile.refreshPowerSave(context);
                    }
                }
            }, powerSaveFilter());
        } catch (Throwable ignored) {
        }
    }

    protected void initializeOptimizationComponents() {
        try {
            // Initialize memory manager for optimization
            memoryManager = AdvancedMemoryManager.getInstance(this);
            memoryManager.startMemoryMonitoring();
            Log.d(TAG, "Memory manager initialized");
            
            // Initialize network optimizer with intelligent caching
            networkOptimizer = NetworkOptimizer.getInstance(this);
            Log.d(TAG, "Network optimizer initialized");
            
            // Initialize background task manager
            backgroundTaskManager = BackgroundTaskManager.getInstance(this);
            Log.d(TAG, "Background task manager initialized");
            
            // Initialize reactive stream manager
            reactiveStreamManager = ReactiveStreamManager.getInstance();
            Log.d(TAG, "Reactive stream manager initialized");
            
            // Initialize Lottie animation optimizer
            lottieOptimizer = LottieAnimationOptimizer.getInstance(this);
            Log.d(TAG, "Lottie animation optimizer initialized");
            
        } catch (Exception e) {
            Log.e(TAG, "Error initializing optimization components", e);
        }
    }
    
    private void scheduleBackgroundTasks() {
        if (backgroundTaskManager != null) {
            try {
                // Schedule periodic maintenance tasks
                backgroundTaskManager.scheduleMusicScan(false);
                backgroundTaskManager.scheduleCacheCleanup();
                backgroundTaskManager.scheduleDatabaseMaintenance();
                Log.d(TAG, "Background maintenance tasks scheduled");
            } catch (Exception e) {
                Log.e(TAG, "Error scheduling background tasks", e);
            }
        }
    }
    
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        
        // Handle memory pressure using advanced memory manager
        if (memoryManager != null) {
            memoryManager.handleMemoryPressure(level);
        }
        
        // Clear animation caches if needed
        if (lottieOptimizer != null && level >= TRIM_MEMORY_MODERATE) {
            lottieOptimizer.clearCaches();
        }
        
        Log.d(TAG, "Memory trimmed at level: " + level);
    }
    
    @Override
    public void onLowMemory() {
        super.onLowMemory();
        
        // Handle critical memory situation
        if (memoryManager != null) {
            memoryManager.handleCriticalMemory();
        }
        
        // Clear all caches
        if (lottieOptimizer != null) {
            lottieOptimizer.clearCaches();
        }
        
        if (networkOptimizer != null) {
            networkOptimizer.clearCache();
        }
        
        Log.w(TAG, "Low memory situation handled");
    }
    
    // Getter methods for global access
    public static AdvancedMemoryManager getMemoryManager(Application app) {
        if (app instanceof MusifyApplication) {
            return ((MusifyApplication) app).memoryManager;
        }
        return null;
    }
    
    public static NetworkOptimizer getNetworkOptimizer(Application app) {
        if (app instanceof MusifyApplication) {
            return ((MusifyApplication) app).networkOptimizer;
        }
        return null;
    }
    
    public static BackgroundTaskManager getBackgroundTaskManager(Application app) {
        if (app instanceof MusifyApplication) {
            return ((MusifyApplication) app).backgroundTaskManager;
        }
        return null;
    }
    
    public static ReactiveStreamManager getReactiveStreamManager(Application app) {
        if (app instanceof MusifyApplication) {
            return ((MusifyApplication) app).reactiveStreamManager;
        }
        return null;
    }
    
    public static LottieAnimationOptimizer getLottieOptimizer(Application app) {
        if (app instanceof MusifyApplication) {
            return ((MusifyApplication) app).lottieOptimizer;
        }
        return null;
    }

    public static MusifyApplication getInstance() {
        return instance;
    }
}

