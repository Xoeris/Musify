package com.xoeris.android.app.musify.optimization;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Adaptive Quality Manager for optimizing audio quality based on network conditions
 * and device capabilities.
 */
public class AdaptiveQualityManager {
    
    private static final String TAG = "AdaptiveQualityManager";
    
    // Quality levels
    public static final int QUALITY_LOW = 128;      // 128 kbps
    public static final int QUALITY_MEDIUM = 256;   // 256 kbps
    public static final int QUALITY_HIGH = 320;     // 320 kbps
    public static final int QUALITY_LOSSLESS = 1411; // CD quality
    
    private final Context context;
    private final Handler mainHandler;
    private final AtomicInteger currentQuality;
    private final AtomicLong lastNetworkCheck;
    
    private QualityChangeListener qualityChangeListener;
    private boolean adaptiveMode = true;
    private int preferredQuality = QUALITY_HIGH;
    
    public AdaptiveQualityManager(@NonNull Context context) {
        this.context = context.getApplicationContext();
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.currentQuality = new AtomicInteger(QUALITY_MEDIUM);
        this.lastNetworkCheck = new AtomicLong(0);
    }
    
    /**
     * Get the current optimal quality based on network conditions
     */
    public int getCurrentQuality() {
        if (!adaptiveMode) {
            return preferredQuality;
        }
        
        long now = System.currentTimeMillis();
        if (now - lastNetworkCheck.get() > 5000) { // Check every 5 seconds
            updateQualityBasedOnNetwork();
            lastNetworkCheck.set(now);
        }
        
        return currentQuality.get();
    }
    
    /**
     * Set preferred quality when adaptive mode is disabled
     */
    public void setPreferredQuality(int quality) {
        this.preferredQuality = quality;
        if (!adaptiveMode) {
            setCurrentQuality(quality);
        }
    }
    
    /**
     * Enable or disable adaptive quality mode
     */
    public void setAdaptiveMode(boolean enabled) {
        this.adaptiveMode = enabled;
        if (!enabled) {
            setCurrentQuality(preferredQuality);
        } else {
            updateQualityBasedOnNetwork();
        }
    }
    
    /**
     * Check if adaptive mode is enabled
     */
    public boolean isAdaptiveMode() {
        return adaptiveMode;
    }
    
    /**
     * Set quality change listener
     */
    public void setQualityChangeListener(@Nullable QualityChangeListener listener) {
        this.qualityChangeListener = listener;
    }
    
    /**
     * Update quality based on current network conditions
     */
    private void updateQualityBasedOnNetwork() {
        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;
        
        NetworkInfo activeNetwork = cm.getActiveNetworkInfo();
        if (activeNetwork == null || !activeNetwork.isConnected()) {
            setCurrentQuality(QUALITY_LOW);
            return;
        }
        
        int newQuality;
        switch (activeNetwork.getType()) {
            case ConnectivityManager.TYPE_WIFI:
                newQuality = QUALITY_HIGH;
                break;
            case ConnectivityManager.TYPE_MOBILE:
                // Check mobile network subtype for better quality determination
                int subType = activeNetwork.getSubtype();
                if (subType >= 13) { // LTE and above
                    newQuality = QUALITY_HIGH;
                } else if (subType >= 3) { // 3G
                    newQuality = QUALITY_MEDIUM;
                } else { // 2G
                    newQuality = QUALITY_LOW;
                }
                break;
            default:
                newQuality = QUALITY_MEDIUM;
                break;
        }
        
        setCurrentQuality(newQuality);
    }
    
    /**
     * Set current quality and notify listener
     */
    private void setCurrentQuality(int quality) {
        int oldQuality = currentQuality.getAndSet(quality);
        if (oldQuality != quality && qualityChangeListener != null) {
            mainHandler.post(() -> qualityChangeListener.onQualityChanged(oldQuality, quality));
        }
    }
    
    /**
     * Get quality description string
     */
    public static String getQualityDescription(int quality) {
        switch (quality) {
            case QUALITY_LOW:
                return "Low (128 kbps)";
            case QUALITY_MEDIUM:
                return "Medium (256 kbps)";
            case QUALITY_HIGH:
                return "High (320 kbps)";
            case QUALITY_LOSSLESS:
                return "CD-rate PCM (1411 kbps, only as good as its source)";
            default:
                return "Custom (" + quality + " kbps)";
        }
    }
    
    /**
     * Interface for quality change notifications
     */
    public interface QualityChangeListener {
        void onQualityChanged(int oldQuality, int newQuality);
    }
}
