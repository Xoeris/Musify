package com.xoeris.android.app.musify.activity;

import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.adapter.PlaylistSelectionAdapter;
import com.xoeris.android.app.musify.cloud.PlaylistCloudSync;
import com.xoeris.android.app.musify.utils.GlobalMiniPlayerManager;

import java.util.ArrayList;
import java.util.List;

import xime.media.database.MusicDatabase;
import xime.media.entity.PlaylistEntity;
import xime.media.entity.PlaylistTrackEntity;
import xime.media.entity.TrackEntity;
import xime.ui.view.TextView;
import xime.ui.menu.FooterMenu;
import xime.media.ui.OrbitLayout;
import xime.ui.menu.HeaderMenu;
import xime.ui.menu.SubHeaderMenu;
import xime.ui.dialog.Dialog;
import xime.ui.adapter.SingleAdapter;
import xime.ui.common.TextField;
import xime.ui.utils.Window;
import xime.ui.bar.SearchBar;

/* AddToPlaylistActivity restoration. */
public class AddToPlaylistActivity extends BaseActivity implements PlaylistSelectionAdapter.OnPlaylistClickListener, xime.media.ui.PlayerActivityLifecycleCallbacks.PlayerHost {
    private PlaylistSelectionAdapter adapter;
    private FooterMenu bottomNavigation;
    private com.xoeris.android.app.musify.utils.FloatingActionBar applyBar;
    private List<PlaylistEntity> playlists;
    private OrbitLayout recyclerView;
    private List<TrackEntity> selectedTracks;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_add_to_playlist);
        this.recyclerView = findViewById(R.id.recyclerViewPlaylists);
        this.playlists = new ArrayList<>();
        this.adapter = new PlaylistSelectionAdapter(this, this.playlists, this);
        setupUI();
        this.selectedTracks = new ArrayList<>();
        TrackEntity track = (TrackEntity) getIntent().getSerializableExtra("track");
        if (track != null) this.selectedTracks.add(track);
        
        try {
            @SuppressWarnings("unchecked")
            List<TrackEntity> tracks = (List<TrackEntity>) getIntent().getSerializableExtra("tracks");
            if (tracks != null) this.selectedTracks.addAll(tracks);
        } catch (Exception ignored) {}

        final View fab = findViewById(R.id.fabCreatePlaylist);
        if (fab != null) {
            fab.setOnClickListener(v -> showCreatePlaylistDialog());
            getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                int totalReservedHeight = GlobalMiniPlayerManager.getTotalReservedHeight(this);
                int defaultMargin = (int) (getResources().getDisplayMetrics().density * 16.0f);
                int targetOffset = totalReservedHeight + defaultMargin;
                android.view.ViewGroup.MarginLayoutParams lp = (android.view.ViewGroup.MarginLayoutParams) fab.getLayoutParams();
                if (lp != null && lp.bottomMargin != targetOffset) {
                    lp.bottomMargin = targetOffset;
                    fab.setLayoutParams(lp);
                }
            });
        }
        loadPlaylists();
        setupGlobalMiniPlayer();
    }

    private void setupUI() {
        setupHeader();
        setupFooter();
        if (this.recyclerView != null) {
            final HeaderMenu header = findViewById(R.id.headerAction);
            View headerView = LayoutInflater.from(this).inflate(R.layout.item_add_to_playlist_header, this.recyclerView, false);
            SubHeaderMenu mha = (SubHeaderMenu) headerView;
            mha.setTopSpacer(dpToPx(100));
            if (header != null) mha.setToolbarHeight(header.getCollapsedHeight());
            
            View footerView = LayoutInflater.from(this).inflate(R.layout.item_add_to_playlist_footer, this.recyclerView, false);
            ConcatAdapter.Config config = new ConcatAdapter.Config.Builder().setIsolateViewTypes(true).setStableIdMode(ConcatAdapter.Config.StableIdMode.ISOLATED_STABLE_IDS).build();
            this.recyclerView.setLayoutManager(new LinearLayoutManager(this));
            this.recyclerView.setAdapter(new ConcatAdapter(config, new SingleAdapter(headerView), this.adapter, new SingleAdapter(footerView)));
            
            SearchBar searchControl = mha.getSearchControl();
            SearchBar.OnSearchListener sl = new SearchBar.OnSearchListener() {
                @Override public void onSearchChanged(String text) { adapter.filter(text); }
                @Override public void onSearchCleared() { adapter.filter(""); }
            };
            if (searchControl != null) searchControl.setOnSearchListener(sl);
            
            if (header != null) {
                header.useSearchControl(searchControl);
                header.setOnSearchListener(sl);
            }

            this.recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                    int scrollY = recyclerView.computeVerticalScrollOffset();
                    if (header != null) {
                        header.updateScroll(scrollY);
                    }
                    if (mha != null) {
                        mha.updateScroll(scrollY);
                    }
                }
            });
            // Initial update
            int initialScroll = this.recyclerView.computeVerticalScrollOffset();
            if (header != null) header.updateScroll(initialScroll);
            if (mha != null) mha.updateScroll(initialScroll);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        GlobalMiniPlayerManager.setExtraBottomOffset(this, dpToPx(8));
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    private void setupHeader() {
        HeaderMenu headerAction = findViewById(R.id.headerAction);
        if (headerAction != null) {
            headerAction.setTitle("Add to Playlist");
            View navExitButton = findViewById(R.id.navExitButton);
            if (navExitButton != null) navExitButton.setOnClickListener(v -> finish());
            headerAction.setBlurRootView(findViewById(android.R.id.content));
            headerAction.refreshImmediately();
        }
    }

    private void setupFooter() {
        View staticBottomContainer = findViewById(R.id.staticBottomContainer);
        this.bottomNavigation = findViewById(R.id.bottom_navigation);
        if (staticBottomContainer != null) staticBottomContainer.setVisibility(View.VISIBLE);
        if (this.bottomNavigation != null) {
            com.xoeris.android.app.musify.utils.FloatingActionBar.useAsMainNavigation(
                    this, this.bottomNavigation, R.id.nav_playlists);
            this.applyBar = new com.xoeris.android.app.musify.utils.FloatingActionBar(this.bottomNavigation);
            this.bottomNavigation.refreshImmediately();
        }
    }

    private void applySelection() {
        List<PlaylistEntity> targetPlaylists = this.adapter.getSelectedPlaylists();
        if (targetPlaylists.isEmpty()) {
            Toast.makeText(this, "Select at least one playlist", Toast.LENGTH_SHORT).show();
            return;
        }
        for (PlaylistEntity playlist : targetPlaylists) {
            addTracksToPlaylist(this.selectedTracks, playlist);
        }
        finish();
    }

    private void loadPlaylists() {
        new Thread(() -> {
            try {
                final List<PlaylistEntity> loadedPlaylists = MusicDatabase.getDatabase(this).playlistDao().getAllPlaylistsSync();
                runOnUiThread(() -> {
                    adapter.setPlaylists(loadedPlaylists);
                    View emptyView = findViewById(R.id.emptyView);
                    if (emptyView != null)
                        emptyView.setVisibility(loadedPlaylists.isEmpty() ? View.VISIBLE : View.GONE);
                });
            } catch (Exception e) {
                Log.e("AddToPlaylistActivity", "Error loading playlists", e);
            }
        }).start();
    }

    private void showCreatePlaylistDialog() {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_create_playlist, this.recyclerView, false);
        final TextField nameInput = dialogView.findViewById(R.id.playlistNameInput);
        final TextField descInput = dialogView.findViewById(R.id.playlistDescriptionInput);
        final TextField langInput = dialogView.findViewById(R.id.playlistLanguageInput);
        if (langInput != null) {
            langInput.setText("English");
        }
        boolean autoDetect = getSharedPreferences("theme_prefs", MODE_PRIVATE).getBoolean("auto_detect_language", true);
        if (langInput != null) {
            langInput.setEnabled(!autoDetect);
            if (autoDetect) langInput.setHint("Auto-detected");
        }
        View btnSelectBackground = dialogView.findViewById(R.id.btn_select_background);
        final TextView textBackgroundPath = dialogView.findViewById(R.id.text_background_path);
        View btnCreate = dialogView.findViewById(R.id.btn_create);
        View btnCancel = dialogView.findViewById(R.id.btn_cancel);

        final Dialog dialog = new Dialog(this);
        dialog.setContentView(dialogView);
        dialog.setToken(getWindow().getDecorView().getWindowToken());
        android.view.WindowManager.LayoutParams params = dialog.getLayoutParams2();
        params.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
        params.softInputMode = android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;

        btnSelectBackground.setOnClickListener(v -> {
            android.widget.Toast.makeText(this, "Image picking not supported here yet", android.widget.Toast.LENGTH_SHORT).show();
        });
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnCreate.setOnClickListener(v -> {
            String name = nameInput.getText().trim();
            String lang = langInput != null && !langInput.getText().trim().isEmpty() ? langInput.getText().trim() : "English";
            if (!name.isEmpty()) {
                PlaylistEntity playlist = new PlaylistEntity(name, descInput.getText().trim(), lang);
                if (!autoDetect) com.xoeris.android.app.musify.utils.LanguageHelper.saveLanguage(this, lang);
                new Thread(() -> {
                    try {
                        playlist.setTrackCount(selectedTracks.size());
                        long newId = MusicDatabase.getDatabase(this).playlistDao().insertPlaylist(playlist);
                        if (!selectedTracks.isEmpty()) {
                            List<PlaylistTrackEntity> ptList = new ArrayList<>();
                            for (int i = 0; i < selectedTracks.size(); i++) {
                                ptList.add(new PlaylistTrackEntity(newId, selectedTracks.get(i).getId(), i));
                            }
                            MusicDatabase.getDatabase(this).playlistDao().insertPlaylistTracks(ptList);
                        }
                        PlaylistCloudSync.backupIfLoggedIn(getApplicationContext());
                        runOnUiThread(() -> {
                            loadPlaylists();
                            Toast.makeText(this, "Playlist created", Toast.LENGTH_SHORT).show();
                            if (!selectedTracks.isEmpty()) finish();
                        });
                    } catch (Exception e) {
                        Log.e("AddToPlaylistActivity", "Error creating playlist", e);
                    }
                }).start();
                dialog.dismiss();
            } else {
                Toast.makeText(this, "Please enter a playlist name", Toast.LENGTH_SHORT).show();
            }
        });
        dialog.show();
        Window.applyGlassToPanel(dialog, getWindow().getDecorView());
    }

    @Override
    public void onPlaylistClick(PlaylistEntity playlist) {
    }

    @Override
    public void onSelectionChanged(int count) {
        if (this.applyBar == null) return;
        if (count == 0) {
            this.applyBar.hide();
            return;
        }
        this.applyBar.show(R.menu.add_to_playlist_footer_menu, item -> {
            if (item.getItemId() == R.id.action_apply) {
                applySelection();
                return true;
            }
            return false;
        });
    }

    private void addTracksToPlaylist(final List<TrackEntity> tracks, final PlaylistEntity playlist) {
        new Thread(() -> {
            try {
                xime.media.dao.PlaylistDao dao = MusicDatabase.getDatabase(this).playlistDao();
                int startPos = dao.getMaxPositionInPlaylist(playlist.getId()) + 1;
                List<PlaylistTrackEntity> ptList = new ArrayList<>();
                for (int i = 0; i < tracks.size(); i++) {
                    ptList.add(new PlaylistTrackEntity(playlist.getId(), tracks.get(i).getId(), startPos + i));
                }
                dao.insertPlaylistTracks(ptList);
                
                // Sync trackCount
                PlaylistEntity p = dao.getPlaylistByIdSync(playlist.getId());
                if (p != null) {
                    p.setTrackCount(dao.getPlaylistTrackCountSync(playlist.getId()));
                    p.setUpdatedAt(System.currentTimeMillis());
                    dao.updatePlaylist(p);
                }
                PlaylistCloudSync.backupIfLoggedIn(getApplicationContext());

                runOnUiThread(() -> Toast.makeText(this, "Added to " + playlist.getName(), Toast.LENGTH_SHORT).show());
            } catch (Exception e) {
                Log.e("AddToPlaylistActivity", "Error adding tracks", e);
            }
        }).start();
    }
    @Override public boolean isMediaPlayerVisible() { return true; }
}

