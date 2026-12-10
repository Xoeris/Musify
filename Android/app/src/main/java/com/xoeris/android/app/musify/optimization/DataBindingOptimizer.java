package com.xoeris.android.app.musify.optimization;

import android.content.Context;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.databinding.DataBindingUtil;
import androidx.databinding.ViewDataBinding;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/* DataBindingOptimizer restoration. */
public class DataBindingOptimizer {
    private static final String TAG = "DataBindingOptimizer";
    private static DataBindingOptimizer instance;
    private final Context context;
    private final ExecutorService executorService = Executors.newCachedThreadPool();
    private final Map<String, WeakReference<ViewDataBinding>> bindingCache = new ConcurrentHashMap<>();

    private DataBindingOptimizer(Context context) {
        this.context = context.getApplicationContext();
    }

    public static synchronized DataBindingOptimizer getInstance(Context context) {
        if (instance == null) instance = new DataBindingOptimizer(context);
        return instance;
    }

    public <T extends ViewDataBinding> T createBinding(@NonNull LayoutInflater inflater, int layoutId, @Nullable ViewGroup parent) {
        try {
            T binding = DataBindingUtil.inflate(inflater, layoutId, parent, false);
            if (binding != null) {
                binding.executePendingBindings();
                bindingCache.put(layoutId + "_" + (parent != null ? parent.getId() : "null"), new WeakReference<>(binding));
            }
            return binding;
        } catch (Exception e) {
            Log.e(TAG, "Binding creation failed for: " + layoutId, e);
            return null;
        }
    }

    public void cleanup() {
        bindingCache.clear();
        executorService.shutdown();
    }
}

