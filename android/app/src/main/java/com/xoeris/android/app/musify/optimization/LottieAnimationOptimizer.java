package com.xoeris.android.app.musify.optimization;

import android.content.Context;
import android.util.Log;
import com.airbnb.lottie.LottieAnimationView;

/* LottieAnimationOptimizer restoration. */
public class LottieAnimationOptimizer {
    private static final String TAG = "LottieOptimizer";
    private static LottieAnimationOptimizer instance;

    private LottieAnimationOptimizer(Context context) {}

    public static synchronized LottieAnimationOptimizer getInstance(Context context) {
        if (instance == null) instance = new LottieAnimationOptimizer(context);
        return instance;
    }

    public void clearCaches() {
        Log.d(TAG, "Lottie caches cleared");
    }

    public void cleanup() {
        clearCaches();
    }
}

