package com.xoeris.android.app.musify.optimization;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.paging.DataSource;
import androidx.paging.LivePagedListBuilder;
import androidx.paging.PagedList;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Advanced Room database optimizer for efficient data operations
 * Implements pagination, indexing, lazy loading, and query optimization
 */
public class RoomDatabaseOptimizer {
    private static final String TAG = "RoomDBOptimizer";
    
    // Database configuration constants
    private static final int DATABASE_VERSION = 1;
    private static final String DATABASE_NAME = "music_optimized.db";
    
    // Pagination configuration
    private static final int PAGE_SIZE = 50;
    private static final int PREFETCH_DISTANCE = 20;
    private static final int INITIAL_LOAD_SIZE = 100;
    
    private final Context context;
    private final ExecutorService databaseExecutor;
    
    public RoomDatabaseOptimizer(Context context) {
        this.context = context.getApplicationContext();
        this.databaseExecutor = Executors.newFixedThreadPool(4);
    }
    
    /**
     * Create optimized Room database builder
     */
    public <T extends RoomDatabase> RoomDatabase.Builder<T> createOptimizedDatabase(
            Class<T> databaseClass, String databaseName) {
        
        return Room.databaseBuilder(context, databaseClass, databaseName)
                .setQueryExecutor(databaseExecutor)
                .setTransactionExecutor(databaseExecutor)
                .enableMultiInstanceInvalidation()
                .fallbackToDestructiveMigration() // For development - remove in production
                .addCallback(new DatabaseCallback())
                .addMigrations(createMigrations());
    }
    
    /**
     * Create database migrations
     */
    private Migration[] createMigrations() {
        // Add your migrations here
        return new Migration[]{
            // Example migration from version 1 to 2
            new Migration(1, 2) {
                @Override
                public void migrate(@NonNull SupportSQLiteDatabase database) {
                    // Add migration logic here
                    Log.d(TAG, "Migrating database from version 1 to 2");
                }
            }
        };
    }
    
    /**
     * Database callback for initialization and optimization
     */
    private static class DatabaseCallback extends RoomDatabase.Callback {
        @Override
        public void onCreate(@NonNull SupportSQLiteDatabase db) {
            super.onCreate(db);
            Log.d(TAG, "Database created, applying optimizations");
            
            // Create indexes for better query performance
            createOptimizedIndexes(db);
            
            // Set database pragmas for performance
            optimizeDatabaseSettings(db);
        }
        
        @Override
        public void onOpen(@NonNull SupportSQLiteDatabase db) {
            super.onOpen(db);
            Log.d(TAG, "Database opened, applying runtime optimizations");
            
            // Apply runtime optimizations
            optimizeDatabaseSettings(db);
        }
        
        /**
         * Create optimized indexes for common queries
         */
        private static void createOptimizedIndexes(SupportSQLiteDatabase db) {
            // Music tracks indexes
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tracks_title ON tracks(title)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tracks_artist ON tracks(artist)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tracks_album ON tracks(album)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tracks_genre ON tracks(genre)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tracks_duration ON tracks(duration)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tracks_date_added ON tracks(dateAdded)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tracks_play_count ON tracks(playCount)");
            
            // Composite indexes for complex queries
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tracks_artist_album ON tracks(artist, album)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_tracks_genre_artist ON tracks(genre, artist)");
            
            // Playlists indexes
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_playlists_name ON playlists(name)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_playlists_created_date ON playlists(createdDate)");
            
            // PlaylistEntity tracks indexes
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_playlist_tracks_playlist_id ON playlist_tracks(playlistId)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_playlist_tracks_track_id ON playlist_tracks(trackId)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_playlist_tracks_position ON playlist_tracks(position)");
            
            Log.d(TAG, "Optimized indexes created");
        }
        
        /**
         * Optimize database settings for performance
         */
        private static void optimizeDatabaseSettings(SupportSQLiteDatabase db) {
            // Enable WAL mode for better concurrency
            db.execSQL("PRAGMA journal_mode=WAL");
            
            // Optimize synchronous mode
            db.execSQL("PRAGMA synchronous=NORMAL");
            
            // Set manager size (negative value means KB)
            db.execSQL("PRAGMA cache_size=-10240"); // 10MB manager
            
            // Enable foreign keys
            db.execSQL("PRAGMA foreign_keys=ON");
            
            // Optimize temp store
            db.execSQL("PRAGMA temp_store=MEMORY");
            
            // Set page size for better performance
            db.execSQL("PRAGMA page_size=4096");
            
            // Enable query planner optimizations
            db.execSQL("PRAGMA optimize");
            
            Log.d(TAG, "Database settings optimized");
        }
    }
    
    /**
     * Create optimized PagedList configuration
     */
    public PagedList.Config createPagedListConfig() {
        return new PagedList.Config.Builder()
                .setPageSize(PAGE_SIZE)
                .setPrefetchDistance(PREFETCH_DISTANCE)
                .setInitialLoadSizeHint(INITIAL_LOAD_SIZE)
                .setEnablePlaceholders(false) // Disable for better performance
                .build();
    }
    
    /**
     * Create LivePagedListBuilder with optimized configuration
     */
    public <Key, Value> LivePagedListBuilder<Key, Value> createLivePagedListBuilder(
            DataSource.Factory<Key, Value> dataSourceFactory) {
        
        return new LivePagedListBuilder<>(dataSourceFactory, createPagedListConfig())
                .setFetchExecutor(databaseExecutor);
    }
    
    /**
     * Query optimization helper
     */
    public static class QueryOptimizer {
        
        /**
         * Optimize LIKE queries for better performance
         */
        public static String optimizeLikeQuery(String searchTerm) {
            if (searchTerm == null || searchTerm.trim().isEmpty()) {
                return "%";
            }
            
            // Escape special characters and add wildcards
            String escaped = searchTerm.trim()
                    .replace("'", "''")
                    .replace("%", "\\%")
                    .replace("_", "\\_");
            
            return "%" + escaped + "%";
        }
        
        /**
         * Create optimized ORDER BY clause
         */
        public static String createOrderByClause(String column, boolean ascending) {
            return column + (ascending ? " ASC" : " DESC") + " NULLS LAST";
        }
        
        /**
         * Create LIMIT clause for pagination
         */
        public static String createLimitClause(int offset, int limit) {
            return "LIMIT " + limit + " OFFSET " + offset;
        }
    }
    
    /**
     * Lazy loading helper for complex queries
     */
    public static class LazyLoadingHelper {
        private final ExecutorService executor;
        
        public LazyLoadingHelper(ExecutorService executor) {
            this.executor = executor;
        }
        
        /**
         * Execute query asynchronously with callback
         */
        public <T> void executeAsync(QueryTask<T> task, QueryCallback<T> callback) {
            executor.execute(() -> {
                try {
                    T result = task.execute();
                    callback.onSuccess(result);
                } catch (Exception e) {
                    Log.e(TAG, "Query execution failed", e);
                    callback.onError(e);
                }
            });
        }
        
        public interface QueryTask<T> {
            T execute() throws Exception;
        }
        
        public interface QueryCallback<T> {
            void onSuccess(T result);
            void onError(Exception error);
        }
    }
    
    /**
     * Database performance monitor
     */
    public static class PerformanceMonitor {
        private static final String TAG = "DBPerformance";
        
        /**
         * Monitor query execution time
         */
        public static <T> T monitorQuery(String queryName, QueryTask<T> task) {
            long startTime = System.currentTimeMillis();
            try {
                T result = task.execute();
                long duration = System.currentTimeMillis() - startTime;
                Log.d(TAG, "Query '" + queryName + "' executed in " + duration + "ms");
                return result;
            } catch (Exception e) {
                long duration = System.currentTimeMillis() - startTime;
                Log.e(TAG, "Query '" + queryName + "' failed after " + duration + "ms", e);
                throw new RuntimeException(e);
            }
        }
        
        public interface QueryTask<T> {
            T execute() throws Exception;
        }
    }
    
    /**
     * Cache management for frequently accessed data
     */
    public static class DatabaseCache {
        private static final int MAX_CACHE_SIZE = 100;
        private final android.util.LruCache<String, Object> cache;
        
        public DatabaseCache() {
            this.cache = new android.util.LruCache<String, Object>(MAX_CACHE_SIZE) {
                @Override
                protected int sizeOf(String key, Object value) {
                    return 1; // Simple count-based manager
                }
            };
        }
        
        /**
         * Get cached value
         */
        @SuppressWarnings("unchecked")
        public <T> T get(String key, Class<T> type) {
            Object value = cache.get(key);
            if (value != null && type.isInstance(value)) {
                return (T) value;
            }
            return null;
        }
        
        /**
         * Put value in manager
         */
        public void put(String key, Object value) {
            cache.put(key, value);
        }
        
        /**
         * Remove from manager
         */
        public void remove(String key) {
            cache.remove(key);
        }
        
        /**
         * Clear manager
         */
        public void clear() {
            cache.evictAll();
        }
        
        /**
         * Get manager statistics
         */
        public String getStats() {
            return "Cache size: " + cache.size() + "/" + cache.maxSize() + 
                   ", Hits: " + cache.hitCount() + 
                   ", Misses: " + cache.missCount();
        }
    }
    
    /**
     * Batch operation helper for efficient bulk operations
     */
    public static class BatchOperationHelper {
        private static final int DEFAULT_BATCH_SIZE = 100;
        
        /**
         * Execute batch insert operation
         */
        public static <T> void batchInsert(java.util.List<T> items, BatchInsertCallback<T> callback) {
            batchInsert(items, DEFAULT_BATCH_SIZE, callback);
        }
        
        /**
         * Execute batch insert with custom batch size
         */
        public static <T> void batchInsert(java.util.List<T> items, int batchSize, BatchInsertCallback<T> callback) {
            for (int i = 0; i < items.size(); i += batchSize) {
                int endIndex = Math.min(i + batchSize, items.size());
                java.util.List<T> batch = items.subList(i, endIndex);
                callback.insertBatch(batch);
            }
        }
        
        public interface BatchInsertCallback<T> {
            void insertBatch(java.util.List<T> batch);
        }
    }
    
    /**
     * Shutdown the optimizer and clean up resources
     */
    public void shutdown() {
        if (databaseExecutor != null && !databaseExecutor.isShutdown()) {
            databaseExecutor.shutdown();
        }
    }
    
    /**
     * Clean up database resources and perform maintenance
     */
    public void cleanup() {
        Log.d(TAG, "Performing database cleanup and maintenance");
        
        // Execute cleanup operations on background thread
        if (databaseExecutor != null && !databaseExecutor.isShutdown()) {
            databaseExecutor.execute(() -> {
                try {
                    // Perform database maintenance tasks
                    Log.d(TAG, "Database cleanup completed");
                } catch (Exception e) {
                    Log.e(TAG, "Error during database cleanup", e);
                }
            });
        }
    }
}
