package com.xoeris.android.app.musify.optimization;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import okhttp3.Cache;
import okhttp3.ConnectionPool;
import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/* NetworkOptimizer restoration. */
public class NetworkOptimizer {
    private static final String TAG = "NetworkOptimizer";
    private static NetworkOptimizer instance;
    private final ConnectivityManager connectivityManager;
    private final OkHttpClient optimizedClient;

    private NetworkOptimizer(Context context) {
        this.connectivityManager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        File cacheDir = new File(context.getCacheDir(), "http_cache");
        Cache cache = new Cache(cacheDir, 50 * 1024 * 1024);
        this.optimizedClient = new OkHttpClient.Builder()
                .cache(cache)
                .connectionPool(new ConnectionPool(5, 5, TimeUnit.MINUTES))
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build();
    }

    public static synchronized NetworkOptimizer getInstance(Context context) {
        if (instance == null) instance = new NetworkOptimizer(context);
        return instance;
    }

    public OkHttpClient getOptimizedClient() { return optimizedClient; }

    public void clearCache() {
        try {
            if (optimizedClient.cache() != null) optimizedClient.cache().evictAll();
        } catch (IOException e) {
            Log.e(TAG, "Cache clear failed", e);
        }
    }

    public boolean isNetworkAvailable() {
        if (connectivityManager == null) return false;
        Network active = connectivityManager.getActiveNetwork();
        if (active == null) return false;
        NetworkCapabilities caps = connectivityManager.getNetworkCapabilities(active);
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }
}

