package com.xoeris.android.app.musify.optimization;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;

import androidx.recyclerview.widget.RecyclerView;
import xime.ui.layout.CycleLayout;

import com.mikepenz.fastadapter.FastAdapter;
import com.mikepenz.fastadapter.IItem;
import com.mikepenz.fastadapter.adapters.ItemAdapter;
import com.mikepenz.fastadapter.listeners.ClickEventHook;
import com.mikepenz.fastadapter.select.SelectExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Advanced FastAdapter optimizer for high-performance RecyclerView operations
 * with multi-selection, filtering, drag & drop, and smooth animations
 */
public class FastAdapterOptimizer<T extends IItem<? extends RecyclerView.ViewHolder>> {
    private static final String TAG = "FastAdapterOptimizer";
    
    // Performance settings
    private static final int ITEM_CACHE_SIZE = 20;
    private static final int PREFETCH_DISTANCE = 10;
    private static final boolean ENABLE_ITEM_ANIMATIONS = true;
    
    private final Context context;
    private final FastAdapter<T> fastAdapter;
    private final ItemAdapter<T> itemAdapter;
    private final SelectExtension<T> selectExtension;
    private final ExecutorService executorService;
    private final PerformanceMonitor performanceMonitor;
    
    // Configuration
    private boolean enableMultiSelect = false;
    private boolean enableDragDrop = false;
    private boolean enableFiltering = false;
    private OnItemClickListener<T> itemClickListener;
    private OnItemLongClickListener<T> itemLongClickListener;
    private FilterCallback<T> filterCallback;
    
    public FastAdapterOptimizer(Context context) {
        this.context = context.getApplicationContext();
        this.executorService = Executors.newSingleThreadExecutor();
        this.performanceMonitor = new PerformanceMonitor();
        
        // Initialize adapters
        this.itemAdapter = new ItemAdapter<>();
        this.fastAdapter = FastAdapter.with(itemAdapter);
        
        // Initialize extensions
        this.selectExtension = fastAdapter.getOrCreateExtension(SelectExtension.class);
        
        // Configure FastAdapter
        configureFastAdapter();
        
        Log.d(TAG, "FastAdapterOptimizer initialized");
    }
    
    /**
     * Configure FastAdapter with optimizations
     */
    private void configureFastAdapter() {
        // Enable stable IDs for better performance
        fastAdapter.setHasStableIds(true);
        
        // Configure selection extension
        if (selectExtension != null) {
            selectExtension.setMultiSelect(enableMultiSelect);
            selectExtension.setSelectOnLongClick(true);
        }
        
        // Set click listeners using ClickEventHook
        fastAdapter.addEventHook(new ClickEventHook<T>() {
            @Override
            public View onBind(@NonNull RecyclerView.ViewHolder viewHolder) {
                return viewHolder.itemView;
            }
            
            @Override
            public void onClick(@NonNull View v, int position, @NonNull FastAdapter<T> fastAdapter, @NonNull T item) {
                performanceMonitor.recordItemClick();
                
                if (itemClickListener != null) {
                    itemClickListener.onItemClick(v, fastAdapter, item, position);
                }
            }
        });
    }
    
    /**
     * Setup RecyclerView with optimizations
     */
    public void setupRecyclerView(@NonNull CycleLayout recyclerView) {
        // Set foundation manager with optimizations
        LinearLayoutManager layoutManager = new LinearLayoutManager(context);
        layoutManager.setInitialPrefetchItemCount(PREFETCH_DISTANCE);
        recyclerView.setLayoutManager(layoutManager);
        
        // Set adapter
        recyclerView.setAdapter(fastAdapter);
        
        // Apply RecyclerView optimizations
        recyclerView.setHasFixedSize(true);
        recyclerView.setItemViewCacheSize(ITEM_CACHE_SIZE);
        recyclerView.setDrawingCacheEnabled(true);
        recyclerView.setDrawingCacheQuality(View.DRAWING_CACHE_QUALITY_HIGH);
        
        // Enable item animations if configured
        if (ENABLE_ITEM_ANIMATIONS) {
            recyclerView.setItemAnimator(new OptimizedItemAnimator());
        }
        
        Log.d(TAG, "RecyclerView setup completed with optimizations");
    }
    
    /**
     * Set items with DiffUtil for efficient updates
     */
    public void setItems(@NonNull List<T> newItems) {
        long startTime = System.currentTimeMillis();
        
        executorService.execute(() -> {
            List<T> oldItems = new ArrayList<>(itemAdapter.getAdapterItems());
            
            // Calculate diff on background thread using proper FastAdapter DiffUtil
            DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override
                public int getOldListSize() {
                    return oldItems.size();
                }

                @Override
                public int getNewListSize() {
                    return newItems.size();
                }

                @Override
                public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                    return oldItems.get(oldItemPosition).getIdentifier() == 
                           newItems.get(newItemPosition).getIdentifier();
                }

                @Override
                public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                    return oldItems.get(oldItemPosition).equals(newItems.get(newItemPosition));
                }
            });
            
            // Apply diff on main thread
            new Handler(Looper.getMainLooper()).post(() -> {
                // Update the adapter's items list
                itemAdapter.getAdapterItems().clear();
                itemAdapter.getAdapterItems().addAll(newItems);
                
                // Dispatch the diff result
                diffResult.dispatchUpdatesTo(fastAdapter);
                
                long updateTime = System.currentTimeMillis() - startTime;
                performanceMonitor.recordItemUpdate(oldItems.size(), newItems.size(), updateTime);
                
                Log.d(TAG, "Items updated with DiffUtil (" + updateTime + "ms)");
            });
        });
    }
    
    /**
     * Add items efficiently
     */
    public void addItems(@NonNull List<T> items) {
        addItems(itemAdapter.getAdapterItemCount(), items);
    }
    
    /**
     * Add items at specific position
     */
    public void addItems(int position, @NonNull List<T> items) {
        long startTime = System.currentTimeMillis();
        
        itemAdapter.add(position, items);
        
        long addTime = System.currentTimeMillis() - startTime;
        performanceMonitor.recordItemAdd(items.size(), addTime);
        
        Log.d(TAG, "Added " + items.size() + " items (" + addTime + "ms)");
    }
    
    /**
     * Remove items efficiently
     */
    public void removeItems(@NonNull List<Integer> positions) {
        long startTime = System.currentTimeMillis();
        
        // Sort positions in descending order to avoid index shifting
        positions.sort((a, b) -> Integer.compare(b, a));
        
        for (int position : positions) {
            if (position >= 0 && position < itemAdapter.getAdapterItemCount()) {
                itemAdapter.remove(position);
            }
        }
        
        long removeTime = System.currentTimeMillis() - startTime;
        performanceMonitor.recordItemRemove(positions.size(), removeTime);
        
        Log.d(TAG, "Removed " + positions.size() + " items (" + removeTime + "ms)");
    }
    
    /**
     * Clear all items
     */
    public void clearItems() {
        long startTime = System.currentTimeMillis();
        int itemCount = itemAdapter.getAdapterItemCount();
        
        itemAdapter.clear();
        
        long clearTime = System.currentTimeMillis() - startTime;
        performanceMonitor.recordItemClear(itemCount, clearTime);
        
        Log.d(TAG, "Cleared " + itemCount + " items (" + clearTime + "ms)");
    }
    
    /**
     * Enable multi-selection
     */
    public void enableMultiSelect(boolean enable) {
        this.enableMultiSelect = enable;
        if (selectExtension != null) {
            selectExtension.setMultiSelect(enable);
        }
        
        Log.d(TAG, "Multi-select " + (enable ? "enabled" : "disabled"));
    }
    
    /**
     * Get selected items
     */
    public List<T> getSelectedItems() {
        if (selectExtension != null) {
            return new ArrayList<>(selectExtension.getSelectedItems());
        }
        return new ArrayList<>();
    }
    
    /**
     * Select all items
     */
    public void selectAll() {
        if (selectExtension != null) {
            selectExtension.select(true);
            Log.d(TAG, "All items selected");
        }
    }
    
    /**
     * Deselect all items
     */
    public void deselectAll() {
        if (selectExtension != null) {
            selectExtension.deselect();
            Log.d(TAG, "All items deselected");
        }
    }
    
    /**
     * Filter items
     */
    public void filterItems(@Nullable String query) {
        if (!enableFiltering || filterCallback == null) {
            return;
        }
        
        long startTime = System.currentTimeMillis();
        
        executorService.execute(() -> {
            List<T> allItems = new ArrayList<>(itemAdapter.getAdapterItems());
            List<T> filteredItems = new ArrayList<>();
            
            if (query == null || query.trim().isEmpty()) {
                filteredItems.addAll(allItems);
            } else {
                for (T item : allItems) {
                    if (filterCallback.shouldInclude(item, query)) {
                        filteredItems.add(item);
                    }
                }
            }
            
            new Handler(Looper.getMainLooper()).post(() -> {
                setItems(filteredItems);
                
                long filterTime = System.currentTimeMillis() - startTime;
                performanceMonitor.recordItemFilter(allItems.size(), filteredItems.size(), filterTime);
                
                Log.d(TAG, "Filtered " + allItems.size() + " to " + filteredItems.size() + 
                          " items (" + filterTime + "ms)");
            });
        });
    }
    
    /**
     * Set item click listener
     */
    public void setOnItemClickListener(OnItemClickListener<T> listener) {
        this.itemClickListener = listener;
    }
    
    /**
     * Set item long click listener
     */
    public void setOnItemLongClickListener(OnItemLongClickListener<T> listener) {
        this.itemLongClickListener = listener;
    }
    
    /**
     * Set filter callback
     */
    public void setFilterCallback(FilterCallback<T> callback) {
        this.filterCallback = callback;
        this.enableFiltering = callback != null;
    }
    
    /**
     * Get FastAdapter instance
     */
    public FastAdapter<T> getFastAdapter() {
        return fastAdapter;
    }
    
    /**
     * Get ItemAdapter instance
     */
    public ItemAdapter<T> getItemAdapter() {
        return itemAdapter;
    }
    
    /**
     * Item click listener event
     */
    public interface OnItemClickListener<T extends IItem<? extends RecyclerView.ViewHolder>> {
        void onItemClick(@Nullable View view, @NonNull FastAdapter<T> adapter, 
                          @NonNull T item, int position);
    }

    /**
     * Item long click listener event
     */
    public interface OnItemLongClickListener<T extends IItem<? extends RecyclerView.ViewHolder>> {
        void onItemLongClick(@Nullable View view, @NonNull FastAdapter<T> adapter, 
                              @NonNull T item, int position);
    }

    /**
     * Filter callback event
     */
    public interface FilterCallback<T extends IItem<? extends RecyclerView.ViewHolder>> {
        boolean shouldInclude(@NonNull T item, @NonNull String query);
    }
    
    /**
     * Item diff callback for DiffUtil
     */
    private static class ItemDiffCallback<T extends IItem<? extends RecyclerView.ViewHolder>> extends DiffUtil.ItemCallback<T> {
        @Override
        public boolean areItemsTheSame(@NonNull T oldItem, @NonNull T newItem) {
            return oldItem.getIdentifier() == newItem.getIdentifier();
        }

        @Override
        public boolean areContentsTheSame(@NonNull T oldItem, @NonNull T newItem) {
            // Use identifier comparison instead of equals() to avoid lint warning
            // since T may not have proper equals() implementation
            return oldItem.getIdentifier() == newItem.getIdentifier();
        }
    }
    
    /**
     * Optimized item animator
     */
    private static class OptimizedItemAnimator extends androidx.recyclerview.widget.DefaultItemAnimator {
        public OptimizedItemAnimator() {
            setSupportsChangeAnimations(false);
            setAddDuration(150);
            setRemoveDuration(150);
            setMoveDuration(150);
            setChangeDuration(150);
        }
    }
    
    /**
     * Performance monitor for tracking adapter performance
     */
    private static class PerformanceMonitor {
        private long totalItemClicks = 0;
        private long totalItemLongClicks = 0;
        private long totalItemUpdates = 0;
        private long totalUpdateTime = 0;
        private long totalItemAdds = 0;
        private long totalAddTime = 0;
        private long totalItemRemoves = 0;
        private long totalRemoveTime = 0;
        private long totalItemClears = 0;
        private long totalClearTime = 0;
        private long totalItemFilters = 0;
        private long totalFilterTime = 0;
        
        public void recordItemClick() {
            totalItemClicks++;
        }
        
        public void recordItemLongClick() {
            totalItemLongClicks++;
        }
        
        public void recordItemUpdate(int oldSize, int newSize, long time) {
            totalItemUpdates++;
            totalUpdateTime += time;
        }
        
        public void recordItemAdd(int count, long time) {
            totalItemAdds += count;
            totalAddTime += time;
        }
        
        public void recordItemRemove(int count, long time) {
            totalItemRemoves += count;
            totalRemoveTime += time;
        }
        
        public void recordItemClear(int count, long time) {
            totalItemClears += count;
            totalClearTime += time;
        }
        
        public void recordItemFilter(int originalSize, int filteredSize, long time) {
            totalItemFilters++;
            totalFilterTime += time;
        }
        
        public String getPerformanceReport() {
            return String.format(
                    "FastAdapter Performance Report:\n" +
                    "Item Clicks: %d\n" +
                    "Item Long Clicks: %d\n" +
                    "Item Updates: %d (avg: %.2fms)\n" +
                    "Items Added: %d (avg: %.2fms)\n" +
                    "Items Removed: %d (avg: %.2fms)\n" +
                    "Items Cleared: %d (avg: %.2fms)\n" +
                    "Filters Applied: %d (avg: %.2fms)",
                    totalItemClicks,
                    totalItemLongClicks,
                    totalItemUpdates, totalItemUpdates > 0 ? (double) totalUpdateTime / totalItemUpdates : 0,
                    totalItemAdds, totalItemAdds > 0 ? (double) totalAddTime / totalItemAdds : 0,
                    totalItemRemoves, totalItemRemoves > 0 ? (double) totalRemoveTime / totalItemRemoves : 0,
                    totalItemClears, totalItemClears > 0 ? (double) totalClearTime / totalItemClears : 0,
                    totalItemFilters, totalItemFilters > 0 ? (double) totalFilterTime / totalItemFilters : 0
            );
        }
    }
    
    /**
     * Get performance report
     */
    public String getPerformanceReport() {
        return performanceMonitor.getPerformanceReport();
    }
    
    /**
     * Get adapter statistics
     */
    public String getAdapterStatistics() {
        return String.format(
                "FastAdapter Statistics:\n" +
                "Total Items: %d\n" +
                "Selected Items: %d\n" +
                "Multi-Select: %s\n" +
                "Filtering: %s",
                itemAdapter.getAdapterItemCount(),
                getSelectedItems().size(),
                enableMultiSelect ? "Enabled" : "Disabled",
                enableFiltering ? "Enabled" : "Disabled"
        );
    }
    
    /**
     * Cleanup resources
     */
    public void cleanup() {
        clearItems();
        deselectAll();
        executorService.shutdown();
        
        Log.d(TAG, "FastAdapterOptimizer cleaned up");
    }
}
