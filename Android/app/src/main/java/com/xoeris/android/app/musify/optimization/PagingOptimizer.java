package com.xoeris.android.app.musify.optimization;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.paging.ExperimentalPagingApi;
import androidx.paging.LoadType;
import androidx.paging.Pager;
import androidx.paging.PagingConfig;
import androidx.paging.PagingSource;
import androidx.paging.PagingState;
import androidx.paging.RemoteMediator;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Advanced Paging 3 optimizer for efficient data loading
 * with network and database integration
 */
public class PagingOptimizer {
    private static final String TAG = "PagingOptimizer";
    
    // Paging configuration
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int DEFAULT_PREFETCH_DISTANCE = 5;
    private static final int DEFAULT_INITIAL_LOAD_SIZE = 40;
    private static final boolean DEFAULT_ENABLE_PLACEHOLDERS = false;
    
    private final Context context;
    private final ExecutorService executorService;
    private final PerformanceMonitor performanceMonitor;
    
    public PagingOptimizer(Context context) {
        this.context = context.getApplicationContext();
        this.executorService = Executors.newCachedThreadPool();
        this.performanceMonitor = new PerformanceMonitor();
        
        Log.d(TAG, "PagingOptimizer initialized");
    }
    
    /**
     * Create optimized paging configuration
     */
    public PagingConfig createOptimizedPagingConfig() {
        return createOptimizedPagingConfig(DEFAULT_PAGE_SIZE, DEFAULT_PREFETCH_DISTANCE);
    }
    
    /**
     * Create optimized paging configuration with custom parameters
     */
    public PagingConfig createOptimizedPagingConfig(int pageSize, int prefetchDistance) {
        return new PagingConfig(
                pageSize,
                prefetchDistance,
                DEFAULT_ENABLE_PLACEHOLDERS,
                DEFAULT_INITIAL_LOAD_SIZE,
                pageSize * 3 // maxSize
        );
    }
    
    /**
     * Create pager for database-only data
     */
    public <T> Pager<Integer, T> createDatabasePager(@NonNull DatabasePagingSource<T> pagingSource) {
        return createDatabasePager(pagingSource, createOptimizedPagingConfig());
    }
    
    /**
     * Create pager for database-only data with custom config
     */
    public <T> Pager<Integer, T> createDatabasePager(@NonNull DatabasePagingSource<T> pagingSource,
                                                    @NonNull PagingConfig config) {
        return new Pager<>(config, () -> pagingSource);
    }
    
    /**
     * Create pager for network-only data
     */
    public <T> Pager<Integer, T> createNetworkPager(@NonNull NetworkPagingSource<T> pagingSource) {
        return createNetworkPager(pagingSource, createOptimizedPagingConfig());
    }
    
    /**
     * Create pager for network-only data with custom config
     */
    public <T> Pager<Integer, T> createNetworkPager(@NonNull NetworkPagingSource<T> pagingSource,
                                                   @NonNull PagingConfig config) {
        return new Pager<>(config, () -> pagingSource);
    }
    
    /**
     * Create pager with remote mediator for network + database
     */
    @ExperimentalPagingApi
    public <T> Pager<Integer, T> createRemoteMediatorPager(
            @NonNull DatabasePagingSource<T> pagingSource,
            @NonNull OptimizedRemoteMediator<T> remoteMediator) {
        return createRemoteMediatorPager(pagingSource, remoteMediator, createOptimizedPagingConfig());
    }
    
    /**
     * Create pager with remote mediator for network + database with custom config
     */
    @ExperimentalPagingApi
    public <T> Pager<Integer, T> createRemoteMediatorPager(
            @NonNull DatabasePagingSource<T> pagingSource,
            @NonNull OptimizedRemoteMediator<T> remoteMediator,
            @NonNull PagingConfig config) {
        return new Pager<Integer, T>(config, null, remoteMediator, () -> pagingSource);
    }
    
    /**
     * Abstract database paging source
     */
    public abstract static class DatabasePagingSource<T> extends PagingSource<Integer, T> {
        private final PerformanceMonitor performanceMonitor;
        
        public DatabasePagingSource(PerformanceMonitor performanceMonitor) {
            this.performanceMonitor = performanceMonitor;
        }
        
        @NonNull
        public final LoadResult<Integer, T> load(@NonNull LoadParams<Integer> params) {
            long startTime = System.currentTimeMillis();
            
            try {
                performanceMonitor.recordLoadStart(LoadType.REFRESH);
                
                int page = params.getKey() != null ? params.getKey() : 0;
                int loadSize = params.getLoadSize();
                
                List<T> data = loadData(page, loadSize);
                
                Integer prevKey = page > 0 ? page - 1 : null;
                Integer nextKey = data.size() == loadSize ? page + 1 : null;
                
                PagingSource.LoadResult<Integer, T> result = new PagingSource.LoadResult.Page<>(data, prevKey, nextKey);
                
                long loadTime = System.currentTimeMillis() - startTime;
                performanceMonitor.recordLoadSuccess(LoadType.REFRESH, data.size(), loadTime);
                
                Log.d(TAG, "Database load successful: page=" + page + ", size=" + data.size() + 
                          " (" + loadTime + "ms)");
                
                return result;
                
            } catch (Exception e) {
                long loadTime = System.currentTimeMillis() - startTime;
                performanceMonitor.recordLoadError(LoadType.REFRESH, loadTime);
                
                Log.e(TAG, "Database load failed (" + loadTime + "ms)", e);
                return new PagingSource.LoadResult.Error<>(e);
            }
        }
        
        @Override
        public Integer getRefreshKey(@NonNull PagingState<Integer, T> state) {
            Integer anchorPosition = state.getAnchorPosition();
            if (anchorPosition == null) {
                return null;
            }
            
            PagingSource.LoadResult.Page<Integer, T> anchorPage = state.closestPageToPosition(anchorPosition);
            if (anchorPage == null) {
                return null;
            }
            
            Integer prevKey = anchorPage.getPrevKey();
            if (prevKey != null) {
                return prevKey + 1;
            }
            
            Integer nextKey = anchorPage.getNextKey();
            if (nextKey != null) {
                return nextKey - 1;
            }
            
            return null;
        }
        
        /**
         * Load data from database
         */
        protected abstract List<T> loadData(int page, int loadSize);
    }
    
    /**
     * Abstract network paging source
     */
    public abstract static class NetworkPagingSource<T> extends PagingSource<Integer, T> {
        private final PerformanceMonitor performanceMonitor;
        
        public NetworkPagingSource(PerformanceMonitor performanceMonitor) {
            this.performanceMonitor = performanceMonitor;
        }
        
        @NonNull
        public final LoadResult<Integer, T> load(@NonNull LoadParams<Integer> params) {
            long startTime = System.currentTimeMillis();
            
            try {
                performanceMonitor.recordLoadStart(LoadType.REFRESH);
                
                int page = params.getKey() != null ? params.getKey() : 0;
                int loadSize = params.getLoadSize();
                
                NetworkResponse<T> response = loadDataFromNetwork(page, loadSize);
                
                Integer prevKey = page > 0 ? page - 1 : null;
                Integer nextKey = response.hasNextPage ? page + 1 : null;
                
                PagingSource.LoadResult<Integer, T> result = new PagingSource.LoadResult.Page<>(response.data, prevKey, nextKey);
                
                long loadTime = System.currentTimeMillis() - startTime;
                performanceMonitor.recordLoadSuccess(LoadType.REFRESH, response.data.size(), loadTime);
                
                Log.d(TAG, "Network load successful: page=" + page + ", size=" + response.data.size() + 
                          " (" + loadTime + "ms)");
                
                return result;
                
            } catch (Exception e) {
                long loadTime = System.currentTimeMillis() - startTime;
                performanceMonitor.recordLoadError(LoadType.REFRESH, loadTime);
                
                Log.e(TAG, "Network load failed (" + loadTime + "ms)", e);
                return new PagingSource.LoadResult.Error<>(e);
            }
        }
        
        @Override
        public Integer getRefreshKey(@NonNull PagingState<Integer, T> state) {
            Integer anchorPosition = state.getAnchorPosition();
            if (anchorPosition == null) {
                return null;
            }
            
            PagingSource.LoadResult.Page<Integer, T> anchorPage = state.closestPageToPosition(anchorPosition);
            if (anchorPage == null) {
                return null;
            }
            
            Integer prevKey = anchorPage.getPrevKey();
            if (prevKey != null) {
                return prevKey + 1;
            }
            
            Integer nextKey = anchorPage.getNextKey();
            if (nextKey != null) {
                return nextKey - 1;
            }
            
            return null;
        }
        
        /**
         * Load data from network
         */
        protected abstract NetworkResponse<T> loadDataFromNetwork(int page, int loadSize) throws Exception;
    }
    
    /**
     * Optimized remote mediator for network + database
     */
    @ExperimentalPagingApi
    public abstract static class OptimizedRemoteMediator<T> extends RemoteMediator<Integer, T> {
        private final PerformanceMonitor performanceMonitor;
        
        public OptimizedRemoteMediator(PerformanceMonitor performanceMonitor) {
            this.performanceMonitor = performanceMonitor;
        }
        
        @NonNull
        public final RemoteMediator.MediatorResult load(@NonNull LoadType loadType, @NonNull PagingState<Integer, T> state) {
            long startTime = System.currentTimeMillis();
            
            try {
                performanceMonitor.recordLoadStart(loadType);
                
                int page = getPageForLoadType(loadType, state);
                
                NetworkResponse<T> response = loadDataFromNetwork(page, state.getConfig().pageSize);
                
                // Save to database
                saveToDatabase(response.data, loadType, page);
                
                boolean endOfPaginationReached = !response.hasNextPage;
                RemoteMediator.MediatorResult result = new RemoteMediator.MediatorResult.Success(endOfPaginationReached);
                
                long loadTime = System.currentTimeMillis() - startTime;
                performanceMonitor.recordLoadSuccess(loadType, response.data.size(), loadTime);
                
                Log.d(TAG, "Remote mediator load successful: type=" + loadType + ", page=" + page + 
                          ", size=" + response.data.size() + " (" + loadTime + "ms)");
                
                return result;
                
            } catch (Exception e) {
                long loadTime = System.currentTimeMillis() - startTime;
                performanceMonitor.recordLoadError(loadType, loadTime);
                
                Log.e(TAG, "Remote mediator load failed: type=" + loadType + " (" + loadTime + "ms)", e);
                return new RemoteMediator.MediatorResult.Error(e);
            }
        }
        
        /**
         * Get page number for load type
         */
        private int getPageForLoadType(@NonNull LoadType loadType, @NonNull PagingState<Integer, T> state) {
            switch (loadType) {
                case REFRESH:
                    Integer anchorPosition = state.getAnchorPosition();
                    if (anchorPosition == null) {
                        return 0;
                    }
                    
                    PagingSource.LoadResult.Page<Integer, T> anchorPage = state.closestPageToPosition(anchorPosition);
                    if (anchorPage == null) {
                        return 0;
                    }
                    
                    Integer refreshKey = anchorPage.getPrevKey();
                    if (refreshKey != null) {
                        return refreshKey + 1;
                    }
                    
                    Integer nextKey = anchorPage.getNextKey();
                    if (nextKey != null) {
                        return nextKey - 1;
                    }
                    
                    return 0;
                    
                case PREPEND:
                    PagingSource.LoadResult.Page<Integer, T> firstPage = state.firstItemOrNull() != null ? 
                            state.closestPageToPosition(0) : null;
                    if (firstPage == null || firstPage.getPrevKey() == null) {
                        return 0;
                    }
                    return firstPage.getPrevKey();
                    
                case APPEND:
                    PagingSource.LoadResult.Page<Integer, T> lastPage = state.lastItemOrNull() != null ? 
                            state.closestPageToPosition(state.getAnchorPosition() != null ? 
                                    state.getAnchorPosition() : 0) : null;
                    if (lastPage == null || lastPage.getNextKey() == null) {
                        return 0;
                    }
                    return lastPage.getNextKey();
                    
                default:
                    return 0;
            }
        }
        
        /**
         * Load data from network
         */
        protected abstract NetworkResponse<T> loadDataFromNetwork(int page, int pageSize) throws Exception;
        
        /**
         * Save data to database
         */
        protected abstract void saveToDatabase(@NonNull List<T> data, @NonNull LoadType loadType, int page);
    }
    
    /**
     * Network response wrapper
     */
    public static class NetworkResponse<T> {
        public final List<T> data;
        public final boolean hasNextPage;
        public final int totalCount;
        
        public NetworkResponse(@NonNull List<T> data, boolean hasNextPage, int totalCount) {
            this.data = data;
            this.hasNextPage = hasNextPage;
            this.totalCount = totalCount;
        }
    }
    
    /**
     * Performance monitor for tracking paging performance
     */
    private static class PerformanceMonitor {
        private long totalLoads = 0;
        private long successfulLoads = 0;
        private long failedLoads = 0;
        private long totalLoadTime = 0;
        private long refreshLoads = 0;
        private long prependLoads = 0;
        private long appendLoads = 0;
        
        public void recordLoadStart(@NonNull LoadType loadType) {
            totalLoads++;
            
            switch (loadType) {
                case REFRESH:
                    refreshLoads++;
                    break;
                case PREPEND:
                    prependLoads++;
                    break;
                case APPEND:
                    appendLoads++;
                    break;
            }
        }
        
        public void recordLoadSuccess(@NonNull LoadType loadType, int itemCount, long loadTime) {
            successfulLoads++;
            totalLoadTime += loadTime;
        }
        
        public void recordLoadError(@NonNull LoadType loadType, long loadTime) {
            failedLoads++;
            totalLoadTime += loadTime;
        }
        
        public String getPerformanceReport() {
            return String.format(
                    "Paging Performance Report:\n" +
                    "Total Loads: %d (Success: %d, Failed: %d)\n" +
                    "Average Load Time: %.2fms\n" +
                    "Success Rate: %.1f%%\n" +
                    "Load Types - Refresh: %d, Prepend: %d, Append: %d",
                    totalLoads, successfulLoads, failedLoads,
                    totalLoads > 0 ? (double) totalLoadTime / totalLoads : 0,
                    totalLoads > 0 ? (double) successfulLoads / totalLoads * 100 : 0,
                    refreshLoads, prependLoads, appendLoads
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
     * Get performance monitor for custom paging sources
     */
    public PerformanceMonitor getPerformanceMonitor() {
        return performanceMonitor;
    }
    
    /**
     * Cleanup resources
     */
    public void cleanup() {
        executorService.shutdown();
        
        Log.d(TAG, "PagingOptimizer cleaned up");
    }
}
