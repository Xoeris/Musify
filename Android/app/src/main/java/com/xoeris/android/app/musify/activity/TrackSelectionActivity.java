package com.xoeris.android.app.musify.activity;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.databinding.ActivityTrackSelectionBinding;
import com.xoeris.android.app.musify.utils.GlobalMiniPlayerManager;
import com.xoeris.android.app.musify.viewmodel.PlaylistViewModel;
import com.xoeris.android.app.musify.viewmodel.TrackViewModel;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import xime.haptic.HapticSoundEffect;
import xime.media.entity.TrackEntity;
import xime.media.Metadata;
import xime.media.ui.MediaOrbitAdapter;
import xime.system.optimization.zenith.CoreZenith;
import xime.ui.menu.HeaderMenu;
import xime.ui.menu.SubHeaderMenu;
import xime.ui.bar.SearchBar;
import xime.ui.common.Button;

/* TrackSelectionActivity restoration. */
public class TrackSelectionActivity extends BaseActivity implements xime.media.ui.PlayerActivityLifecycleCallbacks.PlayerHost {
    public static final String EXTRA_PLAYLIST_ID = "playlist_id";
    public static final String EXTRA_PLAYLIST_NAME = "playlist_name";
    private static final String TAG = "TrackSelectionActivity";
    private ActivityTrackSelectionBinding binding;
    private PlaylistViewModel playlistViewModel;
    private HapticSoundEffect soundEffectHaptic;
    private TrackViewModel trackViewModel;
    private final ExecutorService displayExecutor = Executors.newSingleThreadExecutor();
    private long playlistId = -1;
    private String playlistName = "";
    private final List<TrackEntity> allTracksBase = new ArrayList<>();
    private boolean initialSelectionLoaded = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Log.d(TAG, "onCreate: TrackSelectionActivity started");
        this.binding = ActivityTrackSelectionBinding.inflate(getLayoutInflater());
        setContentView(this.binding.getRoot());
        getIntentData();
        initializeViewModels();
        setupUI();
        setupObservers();
        loadTracks();
    }

    private void getIntentData() {
        Intent intent = getIntent();
        this.playlistId = intent.getLongExtra(EXTRA_PLAYLIST_ID, -1L);
        this.playlistName = intent.getStringExtra(EXTRA_PLAYLIST_NAME);
        if (this.playlistName == null) this.playlistName = "Untitled Playlist";
    }

    private void initializeViewModels() {
        this.trackViewModel = new ViewModelProvider(this).get(TrackViewModel.class);
        this.playlistViewModel = new ViewModelProvider(this).get(PlaylistViewModel.class);
    }

    private void setupUI() {
        setupHeader();
        final HeaderMenu header = findViewById(R.id.headerAction);
        
        View headerView = LayoutInflater.from(this).inflate(R.layout.item_track_selection_header, (ViewGroup) this.binding.tracksRecyclerView, false);
        SubHeaderMenu mha = (SubHeaderMenu) headerView;
        mha.setTopSpacer(dpToPx(100));
        if (header != null) mha.setToolbarHeight(header.getCollapsedHeight());

        SearchBar searchControl = mha.getSearchControl();

        Button btnSelectAll = new Button(this);
        btnSelectAll.setId(R.id.selectAllButton);
        btnSelectAll.setText("Select All");
        mha.addActionView(btnSelectAll);

        Button btnClearSelection = new Button(this);
        btnClearSelection.setId(R.id.clearSelectionButton);
        btnClearSelection.setText("Clear Selection");
        mha.addActionView(btnClearSelection);

        View footerView = LayoutInflater.from(this).inflate(R.layout.item_track_selection_footer, (ViewGroup) this.binding.tracksRecyclerView, false);
        
        this.binding.tracksRecyclerView.setHeaderView(headerView);
        this.binding.tracksRecyclerView.setFooterView(footerView);
        this.binding.tracksRecyclerView.setSelectionMode(true);
        
        this.binding.tracksRecyclerView.setSelectionListener(new MediaOrbitAdapter.SelectionListener() {
            @Override public void onSelectionModeChanged(boolean mode) {}
            @Override public void onSelectionCountChanged(int count) { updateSelectedCount(); }
        });

        SearchBar.OnSearchListener sl = new SearchBar.OnSearchListener() {
            @Override public void onSearchChanged(String text) { filterTracks(text); }
            @Override public void onSearchCleared() { filterTracks(""); }
        };
        if (searchControl != null) searchControl.setOnSearchListener(sl);
        
        if (header != null) {
            header.useSearchControl(searchControl);
            header.setOnSearchListener(sl);
            header.setBlurRootView(findViewById(android.R.id.content));
            header.refreshImmediately();
        }
        
        if (btnSelectAll != null) btnSelectAll.setOnClickListener(v -> this.binding.tracksRecyclerView.selectAll());
        if (btnClearSelection != null) btnClearSelection.setOnClickListener(v -> this.binding.tracksRecyclerView.clearSelection());
        
        com.xoeris.android.app.musify.utils.FloatingActionBar.useAsMainNavigation(
                this, this.binding.bottomNavigation, R.id.nav_playlists);
        // This screen is for picking, so its option is on offer from the start.
        new com.xoeris.android.app.musify.utils.FloatingActionBar(this.binding.bottomNavigation)
                .show(R.menu.add_to_playlist_footer_menu, item -> {
                    if (item.getItemId() == R.id.action_apply) { addSelectedTracks(); return true; }
                    return false;
                });
        
        this.soundEffectHaptic = new HapticSoundEffect(this);
        this.soundEffectHaptic.attachTo(this.binding.tracksRecyclerView);
        
        updateSelectedCount();
    }

    private void filterTracks(String query) {
        List<Metadata> filtered = new ArrayList<>();
        String q = query.toLowerCase();
        for (TrackEntity t : allTracksBase) {
            if (t.getTitle().toLowerCase().contains(q) || (t.getArtist() != null && t.getArtist().toLowerCase().contains(q))) {
                filtered.add(CoreZenith.getOrConvert(t));
            }
        }
        this.binding.tracksRecyclerView.setMediaItems(filtered);
    }

    @Override
    protected void onResume() {
        super.onResume();
        GlobalMiniPlayerManager.setExtraBottomOffset(this, dpToPx(8));
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            if (this.binding == null || this.binding.tracksRecyclerView == null) return;
            View bottomBar = findViewById(R.id.staticBottomContainer);
            int bottomBarHeight = (bottomBar == null || bottomBar.getVisibility() != View.VISIBLE) ? 0 : bottomBar.getHeight();
            int totalReservedHeight = GlobalMiniPlayerManager.getTotalReservedHeight(this);
            int targetPadding = Math.max(bottomBarHeight, totalReservedHeight) + dpToPx(16);
            if (this.binding.tracksRecyclerView.getPaddingBottom() != targetPadding) {
                this.binding.tracksRecyclerView.setPadding(0, 0, 0, targetPadding);
            }
        });
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    private void setupHeader() {
        HeaderMenu headerAction = findViewById(R.id.headerAction);
        if (headerAction != null) {
            headerAction.setTitle("Add to " + this.playlistName);
            findViewById(R.id.navExitButton).setOnClickListener(v -> finish());
            headerAction.setBlurRootView(findViewById(android.R.id.content));
            headerAction.refreshImmediately();
        }
    }

    private void setupObservers() {
        this.trackViewModel.getAllTracks().observe(this, tracks -> {
            if (tracks != null) {
                this.allTracksBase.clear();
                this.allTracksBase.addAll(tracks);
                updateEmptyState(tracks);
                List<Metadata> metaList = new ArrayList<>();
                for (TrackEntity t : tracks) metaList.add(CoreZenith.getOrConvert(t));
                this.binding.tracksRecyclerView.setMediaItems(metaList);
            }
        });
        
        if (this.playlistId != -1) {
            this.playlistViewModel.getPlaylistTracks(this.playlistId).observe(this, existingTracks -> {
                if (existingTracks != null && !this.initialSelectionLoaded) {
                    for (TrackEntity t : existingTracks) {
                        this.binding.tracksRecyclerView.toggleSelection(t.getPath());
                    }
                    updateSelectedCount();
                    this.initialSelectionLoaded = true;
                }
            });
        }
    }

    private void loadTracks() {
        if (this.playlistId != -1) this.playlistViewModel.loadPlaylistTracks(this.playlistId);
    }

    private void updateEmptyState(List<TrackEntity> tracks) {
        boolean isEmpty = tracks == null || tracks.isEmpty();
        this.binding.emptyStateLayout.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        this.binding.tracksRecyclerView.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
    }

    private void updateSelectedCount() {
        View staticBottomContainer = findViewById(R.id.staticBottomContainer);
        if (staticBottomContainer != null) staticBottomContainer.setVisibility(View.VISIBLE);
    }

    private void addSelectedTracks() {
        if (this.playlistId == -1) return;
        Set<String> selectedPaths = this.binding.tracksRecyclerView.getSelectedIds();
        List<Long> selectedIds = new ArrayList<>();
        for (TrackEntity t : allTracksBase) {
            if (selectedPaths.contains(t.getPath())) {
                selectedIds.add(t.getId());
            }
        }
        this.playlistViewModel.syncPlaylistTracks(this.playlistId, selectedIds);
        Toast.makeText(this, "Playlist updated successfully", Toast.LENGTH_SHORT).show();
        finish();
    }

    @Override
    protected void onDestroy() {
        this.displayExecutor.shutdown();
        if (this.soundEffectHaptic != null) {
            this.soundEffectHaptic.release();
            this.soundEffectHaptic = null;
        }
        super.onDestroy();
        this.binding = null;
    }
    @Override public boolean isMediaPlayerVisible() { return true; }
}
