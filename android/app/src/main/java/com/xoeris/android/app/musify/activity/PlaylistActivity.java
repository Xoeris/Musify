package com.xoeris.android.app.musify.activity;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.chip.ChipGroup;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.utils.ActivityMorph;
import com.xoeris.android.app.musify.adapter.PlaylistTrackAdapter;
import com.xoeris.android.app.musify.databinding.ActivityPlaylistBinding;
import com.xoeris.android.app.musify.manager.MusicManager;
import com.xoeris.android.app.musify.utils.AsyncPlaylistExporter;
import com.xoeris.android.app.musify.utils.GlobalMiniPlayerManager;
import com.xoeris.android.app.musify.utils.SelectionHeader;
import com.xoeris.android.app.musify.viewmodel.MusicViewModel;
import com.xoeris.android.app.musify.viewmodel.PlaylistViewModel;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import xime.haptic.HapticSoundEffect;
import xime.media.entity.PlaylistEntity;
import xime.media.entity.TrackEntity;
import xime.media.ui.MediaPlayerView;
import xime.ui.common.Chip;
import xime.ui.common.IconButton;
import xime.ui.menu.HeaderMenu;
import xime.ui.menu.SubHeaderMenu;
import xime.ui.bar.SearchBar;
import xime.ui.common.Button;
import xime.ui.dialog.Dialog;
import xime.ui.common.TextField;
import xime.ui.utils.Window;

/* PlaylistActivity restoration. */
public class PlaylistActivity extends BaseActivity implements PlaylistTrackAdapter.OnPlaylistTrackClickListener, xime.media.ui.PlayerActivityLifecycleCallbacks.PlayerHost {
    public static final String EXTRA_PLAYLIST_ID = "playlist_id";
    public static final String EXTRA_PLAYLIST_NAME = "playlist_name";
    private static final String TAG = "PlaylistActivity";
    private final ExecutorService displayExecutor = Executors.newSingleThreadExecutor();
    private ActivityPlaylistBinding binding;
    private PlaylistEntity currentPlaylistEntity;
    private HeaderMenu headerAction;
    private MusicManager musicManager;
    private MusicViewModel musicViewModel;
    private PlaylistViewModel playlistViewModel;
    private HapticSoundEffect soundEffectHaptic;
    private PlaylistTrackAdapter trackAdapter;
    /** Ties the multi selection of the list to the header. */
    private SelectionHeader selectionHeader;
    private xime.ui.view.TextView trackCountText;
    private long playlistId = -1;
    private String playlistName = "";
    private boolean morphStartPending;
    private boolean morphStarted;
    private boolean playerStageInitialized;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        this.binding = ActivityPlaylistBinding.inflate(getLayoutInflater());
        setContentView(this.binding.getRoot());
        // The name, the artwork and the card of the row grow into this screen.
        ActivityMorph.prepareEnter(this, this::headerTitle, this::firstTrackArtwork,
                () -> this.binding != null ? this.binding.getRoot() : null);
        getIntentData();
        initializeViewModels();
        adoptPlaylistContext();
        setupUI();
        setupObservers();
        loadPlaylistData();
    }

    /**
     * Per-playlist Shuffle/Repeat (Spotify-like): opening this playlist adopts its
     * saved context so the player toggles immediately reflect this playlist and any
     * toggle is saved to it. Skipped while music is actively playing so browsing
     * never hijacks the live playback context.
     */
    private void adoptPlaylistContext() {
        try {
            if (this.musicManager != null && this.musicManager.getEngine() != null
                    && !this.musicManager.getEngine().getMusic().isPlaying()) {
                String key = xime.media.MediaPrefs.contextKeyFor(this.playlistId, this.playlistName);
                this.musicManager.getEngine().switchContext(key);
            }
        } catch (Exception ignored) {}
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!this.playerStageInitialized) {
            MediaPlayerView player = GlobalMiniPlayerManager.getMiniPlayer(this);
            if (player != null) {
                player.setPausedCompactEnabled(true);
                this.playerStageInitialized = true;
            }
        }
        adoptPlaylistContext();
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

    private void getIntentData() {
        Intent intent = getIntent();
        this.playlistId = intent.getLongExtra(EXTRA_PLAYLIST_ID, -1L);
        this.playlistName = intent.getStringExtra(EXTRA_PLAYLIST_NAME);
        if (this.playlistName == null) this.playlistName = "Playlist";
    }

    private void initializeViewModels() {
        this.playlistViewModel = new ViewModelProvider(this).get(PlaylistViewModel.class);
        this.musicViewModel = new ViewModelProvider(this).get(MusicViewModel.class);
        this.musicManager = MusicManager.getInstance(this);
    }

    /**
     * Takes the picked tracks out of the playlist.
     */
    private void removePickedTracksFromPlaylist() {
        if (this.trackAdapter == null) return;
        final java.util.Set<String> picked = this.trackAdapter.getSelection().getSelectedIds();
        if (picked.isEmpty()) return;
        for (TrackEntity track : this.trackAdapter.getTracks()) {
            if (picked.contains(track.getPath())) {
                this.playlistViewModel.removeTrackFromPlaylist(this.playlistId, track.getId());
            }
        }
        this.trackAdapter.getSelection().stop();
    }

    /**
     * Puts the picked tracks into a playlist.
     */
    private void addPickedTracksToPlaylist() {
        if (this.trackAdapter == null) return;
        final java.util.Set<String> picked = this.trackAdapter.getSelection().getSelectedIds();
        if (picked.isEmpty()) return;

        final java.util.List<TrackEntity> tracks = new java.util.ArrayList<>();
        for (TrackEntity track : this.trackAdapter.getTracks()) {
            if (picked.contains(track.getPath())) tracks.add(track);
        }
        if (tracks.isEmpty()) return;

        final Intent intent = new Intent(this, AddToPlaylistActivity.class);
        intent.putExtra("tracks", new java.util.ArrayList<>(tracks));
        startActivity(intent);
    }

    @Override
    protected boolean leaveOwnSelection() {
        return this.selectionHeader != null && this.selectionHeader.leave();
    }

    @Override
    public void onBackPressed() {
        // The back button leaves the selection first, and the screen after
        // that. The screen then shrinks back into the row it came from.
        if (this.selectionHeader != null && this.selectionHeader.leave()) return;
        // Let BaseActivity's dispatcher handle the player stages before it
        // finishes the activity morph. Finishing directly here skips the
        // Very Compact -> Compact back action and exits the playlist instead.
        super.onBackPressed();
    }

    /**
     * The title of the header, which the title of the row grows into.
     */
    @Override
    public void finishAfterTransition() {
        if (!ActivityMorph.finish(this)) super.finishAfterTransition();
    }

    private View headerTitle() {
        return this.headerAction != null ? this.headerAction.getSmallTitle() : null;
    }

    /**
     * The artwork of the first song, which the artwork of the row grows into.
     *
     * <p>It is asked for when the morph starts, because the list may not have
     * drawn its first row yet.
     *
     * <p>The list carries a header and a footer of its own, so the first
     * child of the list is not a song. The first row that actually holds a
     * picture is the one the artwork belongs to.
     */
    private View firstTrackArtwork() {
        if (this.binding == null || this.binding.tracksRecyclerView == null) return null;
        final RecyclerView list = this.binding.tracksRecyclerView;
        for (int i = 0; i < list.getChildCount(); i++) {
            final View child = list.getChildAt(i);
            if (child == null) continue;
            final View art = child.findViewById(R.id.albumArtImageView);
            if (art != null) return art;
        }
        return null;
    }

    /**
     * Starts the morph once the screen has what it grows into.
     *
     * <p>The artwork of the first song is only there once the list has drawn
     * its first row, so the morph waits for it - but not forever, or a
     * playlist with no songs would never appear.
     */
    private void startMorphWhenReady(int initialTrackCount) {
        if (this.morphStarted || this.morphStartPending) return;
        this.morphStartPending = true;
        final View content = this.binding != null ? this.binding.getRoot() : null;
        if (content == null) {
            this.morphStarted = true;
            ActivityMorph.startEnter(this, null);
            return;
        }
        content.getViewTreeObserver().addOnPreDrawListener(
                new android.view.ViewTreeObserver.OnPreDrawListener() {
                    @Override public boolean onPreDraw() {
                        // The adapter diffs on a background executor. Keep the
                        // captured source over the Activity until its first row
                        // is attached, so the enter snapshot includes the real
                        // track list instead of the temporary empty state.
                        if (initialTrackCount > 0 && firstTrackArtwork() == null) return true;
                        content.getViewTreeObserver().removeOnPreDrawListener(this);
                        if (!isFinishing() && !isDestroyed()) {
                            morphStarted = true;
                            ActivityMorph.setArtworkTarget(PlaylistActivity.this, firstTrackArtwork());
                            beginBlurDuringMorph();
                            ActivityMorph.startEnter(PlaylistActivity.this, content,
                                    PlaylistActivity.this::endBlurDuringMorph);
                        }
                        return true;
                    }
                });
    }

    /**
     * Freezes the glass panels on the picture of the screen taken just before
     * the morph, so they blur the same thing during the transition as they do
     * after it.
     */
    private void beginBlurDuringMorph() {
        refreshBlurPanels();
        setBlurPanelsPaused(true);
    }

    private void endBlurDuringMorph() {
        setBlurPanelsPaused(false);
    }

    private void refreshBlurPanels() {
        visitBlurPanels(getWindow().getDecorView(), true, false);
    }

    private void setBlurPanelsPaused(boolean paused) {
        visitBlurPanels(getWindow().getDecorView(), false, paused);
    }

    private void visitBlurPanels(View view, boolean refresh, boolean paused) {
        if (view instanceof xime.ui.layout.BlurLayout) {
            xime.ui.layout.BlurLayout panel = (xime.ui.layout.BlurLayout) view;
            if (refresh) {
                panel.refreshImmediately();
                panel.refreshBevelImmediately();
            } else {
                panel.setPauseUpdates(paused);
            }
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                visitBlurPanels(group.getChildAt(i), refresh, paused);
            }
        }
    }

    private void setupUI() {
        this.headerAction = findViewById(R.id.headerAction);
        this.headerAction.setTitle(this.playlistName);
        // Wire the glass panels to the activity backdrop so they blur what is
        // behind them instead of drawing solid. setupAllBlurViews in BaseActivity
        // walks the tree on resume too, but wire explicitly here so the blur is
        // present from the first frame, and refresh immediately so the panels
        // have a backdrop before the first draw rather than after it. Every
        // other scene does the same pair of calls.
        final View blurRoot = findViewById(android.R.id.content);
        this.headerAction.setBlurRootView(blurRoot);
        this.headerAction.refreshImmediately();
        if (this.binding.playlistFooter != null) {
            this.binding.playlistFooter.setBlurRootView(blurRoot);
            this.binding.playlistFooter.refreshImmediately();
        }
        // Header and system back share selection, player-stage and morph handling.
        findViewById(R.id.backButton).setOnClickListener(
                v -> getOnBackPressedDispatcher().onBackPressed());

        SubHeaderMenu mha = (SubHeaderMenu) LayoutInflater.from(this)
                .inflate(R.layout.item_playlist_header, this.binding.tracksRecyclerView, false);
        mha.setTopSpacer(dpToPx(100));
        mha.setToolbarHeight(this.headerAction.getCollapsedHeight());
        SearchBar searchControl = mha.getSearchControl();

        // Language Chips
        ChipGroup langGroup = new ChipGroup(this);
        langGroup.setId(R.id.languageFilterChipGroup);
        langGroup.setSingleLine(true);
        langGroup.setSelectionRequired(true);
        langGroup.setSingleSelection(true);
        langGroup.setChipSpacingHorizontal(dpToPx(8));
        addChip(langGroup, R.id.chipLangAll, "All", true);
        mha.addChipGroup(langGroup);

        // Actions
        Button btnPlayAll = new Button(this);
        btnPlayAll.setId(R.id.btnPlayAll);
        btnPlayAll.setText("Play All");
        btnPlayAll.setIconResource(R.drawable.ic_play);
        mha.addActionView(btnPlayAll);

        Button btnShuffle = new Button(this);
        btnShuffle.setId(R.id.btnShuffle);
        btnShuffle.setText("Shuffle");
        btnShuffle.setIconResource(R.drawable.ic_shuffle);
        mha.addActionView(btnShuffle);

        mha.addFlexibleSpacer();

        this.trackCountText = new xime.ui.view.TextView(this);
        this.trackCountText.setId(R.id.trackCountText);
        this.trackCountText.setText("0 tracks");
        this.trackCountText.setAlpha(0.7f);
        mha.addActionView(this.trackCountText);

        this.trackAdapter = new PlaylistTrackAdapter(this);
        this.trackAdapter.setOnPlaylistTrackClickListener(this);
        this.trackAdapter.setAdapterPlaylistId(this.playlistId);

        // Long pressing a row starts the selection. The header then says how
        // many rows are picked, the back button puts the list back, and the
        // bar at the bottom carries the actions for the picked rows.
        this.selectionHeader = new SelectionHeader(this.headerAction,
                this.trackAdapter.getSelection(), this.playlistName)
                .withFooter(this.binding.playlistFooter,
                        R.menu.playlist_footer_menu, R.menu.selection_tracks_menu);

        final ItemTouchHelper itemTouchHelper = setupDragAndDrop();
        this.trackAdapter.setOnStartDragListener(itemTouchHelper::startDrag);

        // The list owns the header, the footer and the scroll handling, the
        // same way the library screen does it. Setting the adapter straight
        // on the recycler replaced the whole adapter chain and left the list
        // without the smooth scroll handling.
        View footerView = LayoutInflater.from(this).inflate(R.layout.item_track_selection_footer, this.binding.tracksRecyclerView, false);
        this.binding.tracksRecyclerView.setContentAdapter(this.trackAdapter);
        this.binding.tracksRecyclerView.setHeaderView(mha);
        this.binding.tracksRecyclerView.setFooterView(footerView);

        SearchBar.OnSearchListener sl = new SearchBar.OnSearchListener() {
            @Override
            public void onSearchChanged(String text) {
                trackAdapter.filter(text);
            }

            @Override
            public void onSearchCleared() {
                trackAdapter.filter("");
            }
        };
        if (searchControl != null) searchControl.setOnSearchListener(sl);
        this.headerAction.useSearchControl(searchControl);
        this.headerAction.setOnSearchListener(sl);

        if (btnPlayAll != null) btnPlayAll.setOnClickListener(v -> {
            List<TrackEntity> tracks = trackAdapter.getTracks();
            if (!tracks.isEmpty()) {
                if (musicViewModel.isServiceBound())
                    musicViewModel.playTracks(tracks, 0, playlistName, playlistId);
                else musicManager.play(tracks, 0, playlistName, playlistId);
            }
        });
        if (btnShuffle != null) btnShuffle.setOnClickListener(v -> {
            List<TrackEntity> tracks = trackAdapter.getTracks();
            if (!tracks.isEmpty()) {
                if (musicViewModel.isServiceBound()) {
                    musicViewModel.shuffleAll(tracks, playlistName, playlistId);
                } else {
                    musicManager.play(tracks, 0, playlistName, playlistId);
                    if (!musicManager.getEngine().isShuffleEnabled()) {
                        musicManager.getEngine().setShuffleEnabled(true);
                    }
                }
            }
        });

        this.soundEffectHaptic = new HapticSoundEffect(this);
        this.soundEffectHaptic.attachTo(this.binding.tracksRecyclerView);
        this.binding.tracksRecyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            private long lastUpdateTime = 0;

            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                long now = System.currentTimeMillis();
                if (now - this.lastUpdateTime >= 16) {
                    final int scrollY = recyclerView.getScrollY();
                    headerAction.updateScroll(scrollY);
                    if (mha != null) mha.updateScroll(scrollY);
                    this.lastUpdateTime = now;
                }
            }
        });
        headerAction.updateScroll(this.binding.tracksRecyclerView.getScrollY());
        if (mha != null) mha.updateScroll(this.binding.tracksRecyclerView.getScrollY());
        // Keep the header collapsed so the playlist name lives in the pill -
        // that pill is the morph target (the title of the row grows into it)
        // and it must be visible with real bounds when the transition starts.
        this.headerAction.setFixedCollapsed(true);

        if (this.binding.playlistFooter != null) {
            com.xoeris.android.app.musify.utils.FloatingActionBar.useAsMainNavigation(
                    this, this.binding.playlistFooter, R.id.nav_playlists);
            this.selectionHeader.withScreenActions(item -> {
                int itemId = item.getItemId();
                List<TrackEntity> tracks = trackAdapter.getTracks();
                if (itemId == R.id.action_selection_add_to_playlist) {
                    addPickedTracksToPlaylist();
                    return true;
                }
                if (itemId == R.id.action_selection_remove) {
                    removePickedTracksFromPlaylist();
                    return true;
                }
                if (itemId == R.id.nav_shuffle) {
                    if (tracks.isEmpty()) return false;
                    if (musicViewModel.isServiceBound()) {
                        musicViewModel.shuffleAll(tracks, playlistName, playlistId);
                    } else {
                        musicManager.play(tracks, 0, playlistName, playlistId);
                        if (!musicManager.getEngine().isShuffleEnabled()) {
                            musicManager.getEngine().setShuffleEnabled(true);
                        }
                    }
                } else if (itemId == R.id.nav_add_songs) {
                    showAddTracksActivity();
                } else if (itemId == R.id.nav_play) {
                    if (tracks.isEmpty()) return false;
                    if (musicViewModel.isServiceBound()) {
                        if (musicViewModel.getCurrentPlaylistIdValue() == playlistId)
                            musicViewModel.playPause();
                        else musicViewModel.playTracks(tracks, 0, playlistName, playlistId);
                    } else musicManager.play(tracks, 0, playlistName, playlistId);
                }
                return false;
            });
        }
    }

    private void showOptionsMenu(View v) {
        xime.ui.menu.BlurPopupMenu popup = new xime.ui.menu.BlurPopupMenu(this, v);
        popup.getMenuInflater().inflate(R.menu.playlist_menu, popup.getMenu());
        popup.setOnMenuItemClickListener(this::onOptionsItemSelected);
        popup.show();
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    private void setupObservers() {
        this.playlistViewModel.getPlaylistById(this.playlistId).observe(this, playlist -> {
            if (playlist != null) {
                this.currentPlaylistEntity = playlist;
                this.playlistName = playlist.getName();
                this.headerAction.setTitle(this.playlistName);
            }
        });

        // Initialize with last played track for immediate highlight on relaunch
        String lastPath = new xime.media.MediaPrefs(this).getLastSongUri();
        if (lastPath != null) {
            this.trackAdapter.setCurrentTrackPath(lastPath);
        }

        this.playlistViewModel.getPlaylistTracks(this.playlistId).observe(this, tracks -> {
            if (tracks != null) {
                final List<TrackEntity> tracksCopy = new ArrayList<>(tracks);
                this.trackAdapter.setTracks(tracksCopy);
                updateEmptyState(tracksCopy);
                updateTrackCount(tracksCopy.size());
                startMorphWhenReady(tracksCopy.size());
            }
        });
        this.musicViewModel.getIsPlaying().observe(this, isPlaying -> {
            updatePlayButton(isPlaying);
            this.trackAdapter.setIsPlaying(isPlaying);
        });
        this.musicViewModel.getCurrentTrack().observe(this, track -> {
            if (track != null) {
                this.trackAdapter.setCurrentTrackId(track.getId());
                this.trackAdapter.setCurrentTrackPath(track.getPath());
            } else {
                this.trackAdapter.setCurrentTrackId(-1);
                this.trackAdapter.setCurrentTrackPath(null);
            }
        });
        this.musicViewModel.getCurrentTrackIndex().observe(this, index -> {
            this.trackAdapter.setCurrentTrackIndex(index != null ? index : -1);
        });
        this.musicViewModel.getCurrentPlaylistId().observe(this, id -> {
            this.trackAdapter.setCurrentPlaylistId(id != null ? id : -1L);
        });
    }

    private ItemTouchHelper setupDragAndDrop() {
        ItemTouchHelper.SimpleCallback callback = new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder, @NonNull RecyclerView.ViewHolder target) {
                if (trackAdapter.isFiltered()) return false; // Disable reorder while searching to avoid random indices
                // The header and the footer are not tracks, so they must not
                // be dragged into the list.
                if (viewHolder.getBindingAdapter() != trackAdapter || target.getBindingAdapter() != trackAdapter) {
                    return false;
                }
                int from = viewHolder.getBindingAdapterPosition();
                int to = target.getBindingAdapterPosition();
                if (from != -1 && to != -1 && from < trackAdapter.getItemCount() && to < trackAdapter.getItemCount()) {
                    trackAdapter.moveItem(from, to);
                    return true;
                }
                return false;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            }

            // A long press starts the selection; only the drag handle reorders.
            @Override
            public boolean isLongPressDragEnabled() {
                return false;
            }

            @Override
            public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                super.clearView(recyclerView, viewHolder);
                List<TrackEntity> tracks = trackAdapter.getTracks(); // Current visible list
                List<Long> trackIds = new ArrayList<>();
                for (TrackEntity track : tracks) {
                    trackIds.add(track.getId());
                }
                playlistViewModel.syncPlaylistTracks(playlistId, trackIds);
            }
        };
        ItemTouchHelper helper = new ItemTouchHelper(callback);
        helper.attachToRecyclerView(this.binding.tracksRecyclerView);
        return helper;
    }

    private void loadPlaylistData() {
        Log.d(TAG, "loadPlaylistData: Observing LiveData for ID " + this.playlistId);
    }

    private void updateEmptyState(List<TrackEntity> tracks) {
        boolean isEmpty = tracks == null || tracks.isEmpty();
        this.binding.emptyStateLayout.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        // The list is not hidden when it is empty: the header with the search
        // and the actions lives in the list now, so hiding it would take the
        // whole toolbar away with it.
    }

    private void updateTrackCount(int count) {
        if (this.trackCountText != null) {
            this.trackCountText.setText(count + (count == 1 ? " track" : " tracks"));
        }
    }

    private void addChip(ChipGroup group, int id, String text, boolean checked) {
        Chip chip = new Chip(this);
        chip.setId(id);
        chip.setText(text);
        chip.setCheckable(true);
        chip.setChecked(checked);
        group.addView(chip);
        updateChipStyle(chip);
    }

    private void updateChipStyle(Chip chip) {
        if (chip == null) return;
        chip.setChipBackgroundColorResource(R.color.chip_background_color);
        chip.setTextColor(androidx.core.content.ContextCompat.getColorStateList(this, R.color.chip_text_color));
        chip.setChipIconTintResource(android.R.color.black);
        chip.setChipStrokeWidth(chip.isChecked() ? 0 : getResources().getDisplayMetrics().density);
        chip.setChipStrokeColorResource(R.color.musify_text_secondary);
    }

    private void updatePlayButton(boolean isPlaying) {
        if (this.selectionHeader != null) {
            this.selectionHeader.setActionItem(R.id.nav_play,
                    isPlaying ? R.drawable.ic_pause : R.drawable.ic_play, isPlaying ? "Pause" : "Play");
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_edit_playlist) {
            showEditPlaylistDialog();
            return true;
        }
        if (id == R.id.action_delete_playlist) {
            showDeletePlaylistDialog();
            return true;
        }
        if (id == R.id.action_share_playlist) {
            sharePlaylist();
            return true;
        }
        if (id == R.id.action_add_tracks) {
            showAddTracksActivity();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void showEditPlaylistDialog() {
        if (this.currentPlaylistEntity == null) return;
        final String currentBgUri = this.currentPlaylistEntity.getBackgroundImageUri();
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_create_playlist, this.binding.tracksRecyclerView, false);
        xime.ui.view.TextView dialogTitle = dialogView.findViewById(R.id.dialogTitle);
        if (dialogTitle != null) dialogTitle.setText("Edit Playlist");

        final TextField nameInput = dialogView.findViewById(R.id.playlistNameInput);
        nameInput.setText(this.currentPlaylistEntity.getName());
        final TextField descInput = dialogView.findViewById(R.id.playlistDescriptionInput);
        if (this.currentPlaylistEntity.getDescription() != null)
            descInput.setText(this.currentPlaylistEntity.getDescription());
        final TextField langInput = dialogView.findViewById(R.id.playlistLanguageInput);
        if (langInput != null && this.currentPlaylistEntity.getLanguage() != null) {
            langInput.setText(this.currentPlaylistEntity.getLanguage());
        }

        View btnSelectBackground = dialogView.findViewById(R.id.btn_select_background);
        final xime.ui.view.TextView textBackgroundPath = dialogView.findViewById(R.id.text_background_path);
        if (currentBgUri != null && textBackgroundPath != null) {
            textBackgroundPath.setText(currentBgUri);
            textBackgroundPath.setVisibility(View.VISIBLE);
        }
        View btnCreate = dialogView.findViewById(R.id.btn_create);
        if (btnCreate instanceof xime.ui.view.TextView) ((xime.ui.view.TextView) btnCreate).setText("SAVE");
        View btnCancel = dialogView.findViewById(R.id.btn_cancel);

        final Dialog dialog = new Dialog(this);
        dialog.setContentView(dialogView);
        dialog.setToken(getWindow().getDecorView().getWindowToken());
        android.view.WindowManager.LayoutParams params = dialog.getLayoutParams2();
        params.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

        btnSelectBackground.setOnClickListener(v -> {
            android.widget.Toast.makeText(this, "Image picking not supported in Edit yet", android.widget.Toast.LENGTH_SHORT).show();
        });
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnCreate.setOnClickListener(v -> {
            String name = nameInput.getText().trim();
            String desc = descInput.getText().trim();
            String lang = langInput != null && !langInput.getText().trim().isEmpty() ? langInput.getText().trim() : "English";
            if (!name.isEmpty()) {
                this.currentPlaylistEntity.setName(name);
                this.currentPlaylistEntity.setDescription(desc);
                this.currentPlaylistEntity.setLanguage(lang);
                this.playlistViewModel.updatePlaylist(this.currentPlaylistEntity);
                dialog.dismiss();
            } else {
                android.widget.Toast.makeText(this, "Please enter a playlist name", android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        dialog.show();
        Window.applyGlassToPanel(dialog, getWindow().getDecorView());
    }

    private void showAddTracksActivity() {
        Intent intent = new Intent(this, TrackSelectionActivity.class);
        intent.putExtra("playlist_id", this.playlistId);
        intent.putExtra("playlist_name", this.playlistName);
        startActivity(intent);
    }

    private void sharePlaylist() {
        List<TrackEntity> tracks = this.trackAdapter.getTracks();
        if (tracks.isEmpty() || this.currentPlaylistEntity == null) return;
        AsyncPlaylistExporter.exportPlaylistAsync(this, this.currentPlaylistEntity, tracks, AsyncPlaylistExporter.ExportFormat.M3U).thenAccept(result -> {
            if (result.success && result.exportedFile != null) {
                Intent intent = new Intent(Intent.ACTION_SEND);
                intent.setType("text/plain");
                intent.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(result.exportedFile));
                startActivity(Intent.createChooser(intent, "Share Playlist"));
            }
        });
    }

    private void showDeletePlaylistDialog() {
        if (this.currentPlaylistEntity == null) return;
        xime.ui.dialog.BlurPopup.show(new android.app.AlertDialog.Builder(this)
                .setTitle("Delete Playlist")
                .setMessage("Are you sure you want to delete '" + this.currentPlaylistEntity.getName() + "'?")
                .setPositiveButton("Delete", (d, w) -> {
                    this.playlistViewModel.deletePlaylist(this.currentPlaylistEntity);
                    finishAfterTransition();
                })
                .setNegativeButton("Cancel", null)
                .create());
    }

    @Override
    public void onTrackClick(TrackEntity track, int position) {
        List<TrackEntity> tracks = this.trackAdapter.getTracks();
        if (this.musicViewModel.isServiceBound()) {
            this.musicViewModel.playTracks(tracks, position, this.playlistName, this.playlistId);
        } else {
            this.musicManager.play(tracks, position, this.playlistName, this.playlistId);
        }
    }

    @Override
    public void onTrackMoreClick(final TrackEntity track, int position, View view) {
        xime.ui.menu.BlurPopupMenu popup = new xime.ui.menu.BlurPopupMenu(this, view);
        popup.getMenu().add("Remove from Playlist");
        popup.getMenu().add("Share Track");
        popup.setOnMenuItemClickListener(item -> {
            if (item.getTitle() != null) {
                if (item.getTitle().toString().equals("Remove from Playlist")) {
                    this.playlistViewModel.removeTrackFromPlaylist(this.playlistId, track.getId());
                    return true;
                }
                if (item.getTitle().toString().equals("Share Track")) {
                    shareTrack(track);
                    return true;
                }
            }
            return true;
        });
        popup.show();
    }

    private void shareTrack(TrackEntity track) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("audio/*");
        intent.putExtra(Intent.EXTRA_STREAM, Uri.parse(track.getPath()));
        startActivity(Intent.createChooser(intent, "Share Track"));
    }

    @Override
    protected void onDestroy() {
        ActivityMorph.release(this);
        this.displayExecutor.shutdown();
        if (this.soundEffectHaptic != null) {
            this.soundEffectHaptic.release();
            this.soundEffectHaptic = null;
        }
        if (this.trackAdapter != null) this.trackAdapter.shutdown();
        super.onDestroy();
        this.binding = null;
    }
    @Override public boolean isMediaPlayerVisible() { return true; }
}

