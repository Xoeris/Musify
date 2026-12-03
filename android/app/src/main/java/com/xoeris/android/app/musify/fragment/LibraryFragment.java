package com.xoeris.android.app.musify.fragment;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.chip.ChipGroup;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.manager.MusicManager;
import com.xoeris.android.app.musify.activity.AddToPlaylistActivity;
import com.xoeris.android.app.musify.activity.MainActivity;
import com.xoeris.android.app.musify.viewmodel.MusicViewModel;
import com.xoeris.android.app.musify.viewmodel.TrackViewModel;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import xime.media.entity.TrackEntity;
import xime.media.Metadata;
import xime.media.Signal;
import xime.system.optimization.zenith.AdapterZenith;
import xime.system.optimization.zenith.BackgroundZenith;
import xime.system.optimization.zenith.CoreZenith;
import xime.ui.common.Button;
import xime.ui.common.Chip;
import xime.ui.menu.HeaderMenu;
import xime.ui.utils.Window;
import xime.ui.bar.SearchBar;
import xime.media.ui.MediaOrbitAdapter;
import com.xoeris.android.app.musify.utils.SelectionHeader;
import xime.media.ui.OrbitLayout;
import xime.ui.dialog.Dialog;
import xime.ui.menu.SubHeaderMenu;
import xime.ui.common.TextField;
import xime.ui.fragment.Fragment;

/* LibraryFragment restoration. */

public class LibraryFragment extends Fragment implements SelectionBackHandler, SelectionActionHandler {
    private static final String TAG = "LibraryFragment";
    private static final String PREFS_NAME = "theme_prefs";
    private static final String KEY_AUTO_DETECT_LANGUAGE = "auto_detect_language";
    
    private Button btnSort;
    private Chip chipAlbums;
    private Chip chipAll;
    private Chip chipArtists;
    private Chip chipTracks;
    private View miniPlayerSpacer;
    private View headerView;
    private View footerView;
    private MusicManager musicManager;
    private MusicViewModel musicViewModel;
    private ChipGroup searchCategoryChipGroup;
    private SearchBar searchControl;
    private Button shuffleAllButton;
    private TrackViewModel trackViewModel;
    private OrbitLayout tracksRecyclerView;
    /** Ties the multi selection of the list to the header. */
    private SelectionHeader selectionHeader;
    private final Signal.Observer<Metadata> metadataObserver = metadata -> {
        if (metadata != null) {
            String trackId = metadata.getPath() != null ? metadata.getPath() : metadata.getTitle();
            if (this.tracksRecyclerView != null) this.tracksRecyclerView.setPlayingId(trackId);
        } else {
            if (this.tracksRecyclerView != null) this.tracksRecyclerView.setPlayingId(null);
        }
    };
    private xime.ui.view.TextView tvTotalTracks;
    private List<TrackEntity> allTracksBase = new ArrayList<>();
    private List<TrackEntity> currentTracksList = new ArrayList<>();
    private String currentSearchQuery = "";
    private int currentCategory = R.id.chipAll;
    private int totalTracksDisplayMode = 0;
    private String currentLanguageFilter = "All";
    private android.content.SharedPreferences.OnSharedPreferenceChangeListener prefsListener;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_library, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        this.musicManager = MusicManager.getInstance(requireContext());
        this.trackViewModel = new ViewModelProvider(requireActivity()).get(TrackViewModel.class);
        try {
            this.musicViewModel = new ViewModelProvider(requireActivity()).get(MusicViewModel.class);
        } catch (Exception e) {
            Log.e(TAG, "Error getting MusicViewModel", e);
        }
        initViews(view);
        setupRecyclerViewAdapter();
        setupHeader(view);
        setupUI();
        loadData();

        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (tracksRecyclerView != null && tracksRecyclerView.isSelectionMode()) {
                    tracksRecyclerView.setSelectionMode(false);
                } else {
                    setEnabled(false);
                    requireActivity().getOnBackPressedDispatcher().onBackPressed();
                    setEnabled(true);
                }
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        // Per-library Shuffle/Repeat (Spotify-like): adopting the library context while
        // idle so the player toggles reflect the library and edits are saved to it.
        // Skipped while actively playing so browsing never hijacks live playback.
        try {
            if (this.musicManager != null && this.musicManager.getEngine() != null
                    && !this.musicManager.getEngine().getMusic().isPlaying()) {
                this.musicManager.getEngine().switchContext(
                        xime.media.MediaPrefs.libraryContextKey());
            }
        } catch (Exception ignored) {}
        if (this.trackViewModel != null) {
            this.trackViewModel.scanDeviceForMusic(false);
        }
    }

    @Override
    public void onDestroyView() {
        if (this.musicManager != null && this.musicManager.getEngine() != null) {
            this.musicManager.getEngine().getMusic().getMetadataSignal().removeObserver(metadataObserver);
        }
        if (prefsListener != null && getContext() != null) {
            requireContext().getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
                .unregisterOnSharedPreferenceChangeListener(prefsListener);
        }
        super.onDestroyView();
    }

    private void initViews(View view) {
        this.tracksRecyclerView = view.findViewById(R.id.tracksRecyclerView);
        // Long pressing a row starts the selection. The header then says how
        // many rows are picked, the back button puts the list back, and the
        // bar at the bottom carries the actions for the picked rows.
        if (getActivity() instanceof MainActivity) {
            this.selectionHeader = new SelectionHeader(
                    ((MainActivity) getActivity()).getHeaderAction(),
                    this.tracksRecyclerView.getSelection(), "Library")
                    .withFooter(((MainActivity) getActivity()).getBottomNavigation(),
                            R.menu.bottom_navigation_menu, R.menu.selection_library_menu);
        }        this.headerView = LayoutInflater.from(requireContext()).inflate(R.layout.item_library_header, this.tracksRecyclerView, false);
        SubHeaderMenu mha = (SubHeaderMenu) this.headerView;
        mha.setTopSpacer(dpToPx(100));
        if (getActivity() instanceof MainActivity) {
            mha.setToolbarHeight(((MainActivity) getActivity()).getHeaderAction().getCollapsedHeight());
        }

        this.searchControl = mha.getSearchControl();

        this.searchCategoryChipGroup = new ChipGroup(requireContext());
        this.searchCategoryChipGroup.setSingleLine(true);
        this.searchCategoryChipGroup.setSelectionRequired(true);
        this.searchCategoryChipGroup.setSingleSelection(true);

        this.chipAll = addChip(this.searchCategoryChipGroup, R.id.chipAll, "All", true);
        this.chipTracks = addChip(this.searchCategoryChipGroup, R.id.chipTracks, "Tracks", false);
        this.chipArtists = addChip(this.searchCategoryChipGroup, R.id.chipArtists, "Artists", false);
        this.chipAlbums = addChip(this.searchCategoryChipGroup, R.id.chipAlbums, "Albums", false);
        mha.addChipGroup(this.searchCategoryChipGroup);

        ChipGroup langGroup = new ChipGroup(requireContext());
        langGroup.setId(R.id.languageFilterChipGroup);
        langGroup.setSingleLine(true);
        langGroup.setSelectionRequired(true);
        langGroup.setSingleSelection(true);
        addChip(langGroup, R.id.chipLangAll, "All Languages", true);
        mha.addChipGroup(langGroup);

        this.shuffleAllButton = new Button(requireContext());
        this.shuffleAllButton.setText("Shuffle All");
        this.shuffleAllButton.setIconResource(R.drawable.ic_shuffle);
        mha.addActionView(this.shuffleAllButton);

        this.btnSort = new Button(requireContext());
        this.btnSort.setText("Sort by");
        this.btnSort.setIconResource(R.drawable.ic_sort);
        mha.addActionView(this.btnSort);

        mha.addFlexibleSpacer();

        this.tvTotalTracks = new xime.ui.view.TextView(requireContext());
        this.tvTotalTracks.setText("0 tracks");
        this.tvTotalTracks.setAlpha(0.7f);
        mha.addActionView(this.tvTotalTracks);

        this.footerView = LayoutInflater.from(requireContext()).inflate(R.layout.item_library_footer, this.tracksRecyclerView, false);
        this.miniPlayerSpacer = this.footerView.findViewById(R.id.miniPlayerSpacer);

        this.tracksRecyclerView.setHeaderView(this.headerView);
        this.tracksRecyclerView.setFooterView(this.footerView);
        AdapterZenith.setupSmoothScroll(this.tracksRecyclerView);
    }

    private void setupRecyclerViewAdapter() {
        // Initialize click listener on OrbitFoundation
        this.tracksRecyclerView.setSelectionListener(new MediaOrbitAdapter.SelectionListener() {
            @Override
            public void onSelectionModeChanged(boolean mode) {
                if (mode) {
                    shuffleAllButton.setText("Select All");
                    shuffleAllButton.setIconResource(xime.R.drawable.xoeris_check);
                } else {
                    shuffleAllButton.setText("Shuffle All");
                    shuffleAllButton.setIconResource(R.drawable.ic_shuffle);
                    btnSort.setText("Sort by");
                    btnSort.setIconResource(R.drawable.ic_sort);
                }
            }

            @Override
            public void onSelectionCountChanged(int count) {
                if (tracksRecyclerView.isSelectionMode()) {
                    if (count > 1) {
                        btnSort.setText("Add to Playlist");
                        btnSort.setIconResource(xime.R.drawable.xoeris_playlist_add);
                    } else {
                        btnSort.setText("Sort by");
                        btnSort.setIconResource(R.drawable.ic_sort);
                    }
                }
            }
        });

        this.tracksRecyclerView.setOnItemClickListener(new xime.media.ui.MediaOrbitAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(Metadata metadata, int position) {
                if (currentCategory == R.id.chipArtists || currentCategory == R.id.chipAlbums) {
                    if (searchControl != null) {
                        searchControl.setQuery(metadata.getTitle());
                        searchCategoryChipGroup.check(R.id.chipTracks);
                    }
                    return;
                }

                int index = -1;
                String metaId = metadata.getPath() != null ? metadata.getPath() : metadata.getTitle();

                // First try to find by exact ID/Path/Title in the CURRENTLY showing list
                List<TrackEntity> tracksToPlay = new ArrayList<>(currentTracksList);
                for (int i = 0; i < tracksToPlay.size(); i++) {
                    TrackEntity t = tracksToPlay.get(i);
                    String trackId = t.getPath() != null ? t.getPath() : t.getTitle();
                    if (Objects.equals(trackId, metaId)) {
                        index = i;
                        break;
                    }
                }

                // Fallback to searching in the BASE list if not found (e.g. if list was updated but user clicked old item)
                if (index == -1) {
                    for (int i = 0; i < allTracksBase.size(); i++) {
                        TrackEntity t = allTracksBase.get(i);
                        String trackId = t.getPath() != null ? t.getPath() : t.getTitle();
                        if (Objects.equals(trackId, metaId)) {
                            tracksToPlay = new ArrayList<>(allTracksBase);
                            index = i;
                            break;
                        }
                    }
                }

                // Final fallback to position if still not found by ID, but only if position is valid
                if (index == -1 && position >= 0 && position < tracksToPlay.size()) {
                    index = position;
                }

                if (index != -1) {
                    if (musicViewModel != null && musicViewModel.isServiceBound()) {
                        musicViewModel.playTracks(tracksToPlay, index, "Library", -1L);
                    } else if (musicManager != null) {
                        musicManager.play(tracksToPlay, index, "Library", -1L);
                    }
                }
            }

            @Override
            public void onItemMoreClick(Metadata metadata, View view) {
                showTrackOptions(metadata, view);
            }

            @Override
            public void onItemLongClick(Metadata metadata, int position, View view) {
                if (currentCategory == R.id.chipAll || currentCategory == R.id.chipTracks) {
                    showTrackOptions(metadata, view);
                } else if (currentCategory == R.id.chipArtists) {
                    showArtistOptions(metadata, view);
                } else if (currentCategory == R.id.chipAlbums) {
                    showAlbumOptions(metadata, view);
                }
            }
        });

        if (getActivity() instanceof MainActivity) {
            MainActivity activity = (MainActivity) getActivity();
            this.tracksRecyclerView.applyTheme(activity.getPrimaryColor(), activity.getOnPrimaryColor(), activity.getCardColor(), activity.getOnSurfaceColor());
        }
    }

    private void setupUI() {
        SearchBar.OnSearchListener sl = new SearchBar.OnSearchListener() {
            @Override
            public void onSearchChanged(String text) {
                currentSearchQuery = text;
                trackViewModel.searchTracks(text);
            }

            @Override
            public void onSearchCleared() {
                currentSearchQuery = "";
                trackViewModel.searchTracks("");
            }
        };
        this.searchControl.setOnSearchListener(sl);
        if (getActivity() instanceof MainActivity) {
            HeaderMenu header = ((MainActivity) getActivity()).getHeaderAction();
            if (header != null) header.setOnSearchListener(sl);
        }
        this.searchCategoryChipGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (!checkedIds.isEmpty()) {
                currentCategory = checkedIds.get(0);
                updateChipStyle(chipAll);
                updateChipStyle(chipTracks);
                updateChipStyle(chipArtists);
                updateChipStyle(chipAlbums);
                if (tracksRecyclerView != null) tracksRecyclerView.setSelectionMode(false);
                updateAdapter();
            }
        });
        
        View.OnLongClickListener chipLongClickListener = v -> {
            if (v instanceof Chip) {
                Chip c = (Chip) v;
                if (!c.isChecked()) {
                    searchCategoryChipGroup.check(c.getId());
                }
            }
            return true;
        };
        this.chipAll.setOnLongClickListener(chipLongClickListener);
        this.chipTracks.setOnLongClickListener(chipLongClickListener);
        this.chipArtists.setOnLongClickListener(chipLongClickListener);
        this.chipAlbums.setOnLongClickListener(chipLongClickListener);

        ChipGroup langGroup = this.headerView.findViewById(R.id.languageFilterChipGroup);
        if (langGroup != null) {
            langGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
                if (!checkedIds.isEmpty()) {
                    int id = checkedIds.get(0);
                    Chip chip = group.findViewById(id);
                    if (chip != null && chip.getId() != R.id.chipLangAll) {
                        currentLanguageFilter = chip.getText().toString();
                    } else {
                        currentLanguageFilter = "All";
                    }
                    for (int i = 0; i < group.getChildCount(); i++) {
                        View child = group.getChildAt(i);
                        if (child instanceof Chip) updateChipStyle((Chip) child);
                    }
                    updateAdapter();
                }
            });

            this.prefsListener = (sharedPreferences, key) -> {
                if (KEY_AUTO_DETECT_LANGUAGE.equals(key) && isAdded()) {
                    updateLanguageChips(langGroup);
                }
            };
            requireContext().getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
                .registerOnSharedPreferenceChangeListener(prefsListener);

            updateLanguageChips(langGroup);
        }
        this.shuffleAllButton.setOnClickListener(v -> {
            if (tracksRecyclerView.isSelectionMode()) {
                tracksRecyclerView.selectAll();
            } else if (currentTracksList != null && !currentTracksList.isEmpty()) {
                if (musicViewModel != null && musicViewModel.isServiceBound()) {
                    musicViewModel.shuffleAll(currentTracksList);
                } else {
                    // Per-context: play Library with shuffle ON (queue handles shuffling per-context)
                    musicManager.play(currentTracksList, 0, "Library", -1L);
                    if (!musicManager.getEngine().isShuffleEnabled()) {
                        musicManager.getEngine().setShuffleEnabled(true);
                    }
                }
            }
        });
        this.tvTotalTracks.setOnClickListener(v -> {
            totalTracksDisplayMode = (totalTracksDisplayMode + 1) % 3;
            updateTotalTracksDisplay();
        });
        this.btnSort.setOnClickListener(v -> {
            if (tracksRecyclerView.isSelectionMode() && tracksRecyclerView.getSelectedIds().size() > 1) {
                addSelectedToPlaylist();
            } else {
                showSortMenu(v);
            }
        });
        this.musicManager.getEngine().getMusic().getMetadataSignal().observe(metadataObserver);
    }

    private void addSelectedToPlaylist() {
        java.util.Set<String> selectedIds = tracksRecyclerView.getSelectedIds();
        List<TrackEntity> selectedTracks = new ArrayList<>();
        for (TrackEntity t : allTracksBase) {
            String id = t.getPath() != null ? t.getPath() : t.getTitle() + "|" + (t.getArtist() != null ? t.getArtist() : "");
            if (selectedIds.contains(id)) {
                selectedTracks.add(t);
            }
        }
        
        if (!selectedTracks.isEmpty()) {
            Intent intent = new Intent(requireContext(), AddToPlaylistActivity.class);
            intent.putExtra("tracks", (java.io.Serializable) selectedTracks);
            startActivity(intent);
            tracksRecyclerView.setSelectionMode(false);
        }
    }

    /**
     * The actions for the picked rows.
     */
    @Override
    public boolean onSelectionAction(int itemId) {
        if (itemId == R.id.action_selection_add_to_playlist) {
            addSelectedToPlaylist();
            return true;
        }
        return false;
    }

    @Override
    public boolean onBackForSelection() {
        if (this.tracksRecyclerView != null && this.tracksRecyclerView.isSelectionMode()) {
            this.tracksRecyclerView.setSelectionMode(false);
            return true;
        }
        return false;
    }

    private Chip addChip(ChipGroup group, int id, String text, boolean checked) {
        Chip chip = new Chip(requireContext());
        chip.setId(id);
        chip.setText(text);
        chip.setCheckable(true);
        chip.setChecked(checked);
        group.addView(chip);
        updateChipStyle(chip);
        return chip;
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    private void updateChipStyle(Chip chip) {
        if (chip == null || !isAdded()) return;
        chip.setChipBackgroundColorResource(R.color.chip_background_color);
        chip.setTextColor(androidx.core.content.ContextCompat.getColorStateList(requireContext(), R.color.chip_text_color));
        chip.setChipIconTintResource(android.R.color.black);
        chip.setChipStrokeWidth(chip.isChecked() ? 0 : getResources().getDisplayMetrics().density);
        chip.setChipStrokeColorResource(R.color.musify_text_secondary);
    }

    private void showSortMenu(View v) {
        xime.ui.menu.BlurPopupMenu popup = new xime.ui.menu.BlurPopupMenu(requireContext(), v);
        String currentOrder = trackViewModel.getSortOrder();
        boolean ascending = trackViewModel.isAscending();

        String titleSuffix = ("title".equals(currentOrder)) ? (ascending ? " ✓ (A-Z)" : " ✓ (Z-A)") : "";
        String artistSuffix = ("artist".equals(currentOrder)) ? (ascending ? " ✓ (A-Z)" : " ✓ (Z-A)") : "";
        String dateSuffix = ("date_added".equals(currentOrder)) ? (ascending ? " ✓ (Oldest)" : " ✓ (Newest)") : "";

        popup.getMenu().add(0, 0, 0, "Title" + titleSuffix);
        popup.getMenu().add(0, 1, 1, "Artist" + artistSuffix);
        popup.getMenu().add(0, 2, 2, "Date Added" + dateSuffix);
        popup.getMenu().add(0, 3, 3, ascending ? "Direction: Ascending ↑" : "Direction: Descending ↓");

        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 0:
                    trackViewModel.setSortOrder("title");
                    break;
                case 1:
                    trackViewModel.setSortOrder("artist");
                    break;
                case 2:
                    trackViewModel.setSortOrder("date_added");
                    break;
                case 3:
                    trackViewModel.setAscending(!ascending);
                    break;
            }
            return true;
        });
        popup.show();
    }

    private void loadData() {
        this.trackViewModel.getFilteredTracks().observe(getViewLifecycleOwner(), tracks -> {
            if (tracks != null) {
                allTracksBase = tracks;
                currentTracksList = tracks;
                updateAdapter();
            }
        });
        this.trackViewModel.searchTracks("");
    }

    private void updateAdapter() {
        final List<TrackEntity> base = new ArrayList<>(this.allTracksBase);
        final int category = this.currentCategory;
        if (category == R.id.chipArtists || category == R.id.chipAlbums) {
            BackgroundZenith.execute(() -> {
                if (category == R.id.chipArtists) displayArtists(base);
                else displayAlbums(base);
            });
        } else {
            displayTracks(base);
        }
    }

    private void displayTracks(final List<TrackEntity> tracks) {
        CoreZenith.processTracks(tracks, currentLanguageFilter, (filteredTracks, metadataList, finalMs, finalBytes) -> {
            if (isAdded()) {
                currentTracksList = filteredTracks;
                this.tracksRecyclerView.setMediaItems(metadataList);
                updateTotalTracksDisplay(finalMs, finalBytes);
            }
        });
    }

    private void displayArtists(List<TrackEntity> tracks) {
        final Map<String, List<TrackEntity>> artistMap = new LinkedHashMap<>();
        for (TrackEntity t : tracks) {
            String artist = t.getArtist() != null ? t.getArtist() : "Unknown Artist";
            artistMap.computeIfAbsent(artist, k -> new ArrayList<>()).add(t);
        }
        final List<Metadata> items = new ArrayList<>();
        for (Map.Entry<String, List<TrackEntity>> entry : artistMap.entrySet()) {
            TrackEntity first = entry.getValue().get(0);
            Metadata cached = getCachedMetadata(first);
            Metadata.Builder builder = new Metadata.Builder().setTitle(entry.getKey()).setArtist(entry.getValue().size() + " songs");
            if (cached != null && cached.getArtUri() != null)
                builder.setArtUri(Uri.parse(cached.getArtUri()));
            items.add(builder.build());
        }
        if (isAdded()) {
            requireActivity().runOnUiThread(() -> {
                this.tracksRecyclerView.setMediaItems(items);
                if (tvTotalTracks != null) tvTotalTracks.setText(artistMap.size() + " artists");
            });
        }
    }

    private void displayAlbums(List<TrackEntity> tracks) {
        final Map<String, List<TrackEntity>> albumMap = new LinkedHashMap<>();
        for (TrackEntity t : tracks) {
            String album = t.getAlbum() != null ? t.getAlbum() : "Unknown Album";
            String artist = t.getArtist() != null ? t.getArtist() : "Unknown Artist";
            String key = album + " - " + artist;
            albumMap.computeIfAbsent(key, k -> new ArrayList<>()).add(t);
        }
        final List<Metadata> items = new ArrayList<>();
        for (Map.Entry<String, List<TrackEntity>> entry : albumMap.entrySet()) {
            String[] parts = entry.getKey().split(" - ");
            TrackEntity first = entry.getValue().get(0);
            Metadata cached = getCachedMetadata(first);
            Metadata.Builder builder = new Metadata.Builder().setTitle(parts[0]).setArtist(parts.length > 1 ? parts[1] : "Unknown Artist");
            if (cached != null && cached.getArtUri() != null)
                builder.setArtUri(Uri.parse(cached.getArtUri()));
            items.add(builder.build());
        }
        if (isAdded()) {
            requireActivity().runOnUiThread(() -> {
                this.tracksRecyclerView.setMediaItems(items);
                if (tvTotalTracks != null) tvTotalTracks.setText(albumMap.size() + " albums");
            });
        }
    }

    private Metadata getCachedMetadata(TrackEntity t) {
        return CoreZenith.getOrConvert(t);
    }

    private void updateTotalTracksDisplay() {
        long totalMs = 0;
        long totalBytes = 0;
        for (TrackEntity t : this.currentTracksList) {
            totalMs += t.getDuration();
            totalBytes += t.getSize();
        }
        updateTotalTracksDisplay(totalMs, totalBytes);
    }

    private void updateTotalTracksDisplay(long totalMs, long totalBytes) {
        if (this.tvTotalTracks == null) return;
        switch (this.totalTracksDisplayMode) {
            case 0:
                this.tvTotalTracks.setText(this.currentTracksList.size() + " songs");
                break;
            case 1:
                this.tvTotalTracks.setText(formatTotalDuration(totalMs));
                break;
            case 2:
                this.tvTotalTracks.setText(formatTotalSize(totalBytes));
                break;
        }
    }

    private String formatTotalDuration(long ms) {
        long totalSeconds = ms / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        return hours > 0 ? String.format(Locale.getDefault(), "%dh %dm total", hours, minutes) : String.format(Locale.getDefault(), "%dm %ds total", minutes, totalSeconds % 60);
    }

    private String formatTotalSize(long bytes) {
        if (bytes <= 0) return "0 B total";
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log10(bytes) / Math.log10(1024.0d));
        return String.format(Locale.getDefault(), "%.1f %s total", bytes / Math.pow(1024.0d, digitGroups), units[digitGroups]);
    }

    private void setupHeader(View view) {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).onFragmentAttached("Library", this.tracksRecyclerView, this.searchControl);
        }
    }

    private void showTrackOptions(final Metadata metadata, View anchor) {
        xime.ui.menu.BlurPopupMenu popup = new xime.ui.menu.BlurPopupMenu(requireContext(), anchor);
        popup.getMenu().add(0, 0, 0, "Rename");
        popup.getMenu().add(0, 1, 1, "Add to Playlist");
        popup.getMenu().add(0, 2, 2, "Delete from Storage");
        popup.getMenu().add(0, 3, 3, "Edit Metadata");
        popup.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 0:
                    showRenameDialog(metadata);
                    break;
                case 1:
                    addToPlaylist(metadata);
                    break;
                case 2:
                    showDeleteConfirmation(metadata);
                    break;
                case 3:
                    openMetadataEditor(metadata);
                    break;
            }
            return true;
        });
        popup.show();
    }

    private void showArtistOptions(final Metadata metadata, View anchor) {
        xime.ui.menu.BlurPopupMenu popup = new xime.ui.menu.BlurPopupMenu(requireContext(), anchor);
        popup.getMenu().add(0, 0, 0, "Play Artist");
        popup.getMenu().add(0, 1, 1, "Shuffle Artist");
        popup.setOnMenuItemClickListener(item -> {
            List<TrackEntity> artistTracks = new ArrayList<>();
            String artistName = metadata.getTitle();
            for (TrackEntity t : allTracksBase) {
                String artist = t.getArtist() != null ? t.getArtist() : "Unknown Artist";
                if (Objects.equals(artist, artistName)) {
                    artistTracks.add(t);
                }
            }
            if (!artistTracks.isEmpty()) {
                if (item.getItemId() == 1) {
                    Collections.shuffle(artistTracks);
                }
                if (musicViewModel != null && musicViewModel.isServiceBound()) {
                    musicViewModel.playTracks(artistTracks, 0, "Artist: " + artistName, -1L);
                } else if (musicManager != null) {
                    musicManager.play(artistTracks, 0, "Artist: " + artistName, -1L);
                }
            }
            return true;
        });
        popup.show();
    }

    private void showAlbumOptions(final Metadata metadata, View anchor) {
        xime.ui.menu.BlurPopupMenu popup = new xime.ui.menu.BlurPopupMenu(requireContext(), anchor);
        popup.getMenu().add(0, 0, 0, "Play Album");
        popup.getMenu().add(0, 1, 1, "Shuffle Album");
        popup.setOnMenuItemClickListener(item -> {
            List<TrackEntity> albumTracks = new ArrayList<>();
            String albumName = metadata.getTitle();
            String artistName = metadata.getArtist();
            for (TrackEntity t : allTracksBase) {
                String album = t.getAlbum() != null ? t.getAlbum() : "Unknown Album";
                String artist = t.getArtist() != null ? t.getArtist() : "Unknown Artist";
                if (Objects.equals(album, albumName) && Objects.equals(artist, artistName)) {
                    albumTracks.add(t);
                }
            }
            if (!albumTracks.isEmpty()) {
                if (item.getItemId() == 1) {
                    Collections.shuffle(albumTracks);
                }
                if (musicViewModel != null && musicViewModel.isServiceBound()) {
                    musicViewModel.playTracks(albumTracks, 0, "Album: " + albumName, -1L);
                } else if (musicManager != null) {
                    musicManager.play(albumTracks, 0, "Album: " + albumName, -1L);
                }
            }
            return true;
        });
        popup.show();
    }

    private void showRenameDialog(Metadata metadata) {
        String path = metadata.getPath();
        if (path == null) return;
        final File file = new File(path);
        final String currentName = file.getName();
        View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_set_name, null);
        ViewGroup glass = (ViewGroup) ((ViewGroup) dialogView).getChildAt(0);
        ViewGroup content = (ViewGroup) glass.getChildAt(0);
        xime.ui.view.TextView titleView = (xime.ui.view.TextView) content.getChildAt(0);
        xime.ui.view.TextView messageView = (xime.ui.view.TextView) content.getChildAt(1);
        final TextField input = dialogView.findViewById(R.id.nameInput);
        View btnSave = dialogView.findViewById(R.id.btn_save);
        View btnCancel = dialogView.findViewById(R.id.btn_cancel);
        View btnSystem = dialogView.findViewById(R.id.btn_system);
        titleView.setText("Rename File");
        messageView.setText("Enter a new name for the audio file.");
        input.setText(currentName);
        btnSystem.setVisibility(View.GONE);
        final Dialog dialog = new Dialog(requireContext());
        dialog.setContentView(dialogView);
        dialog.setToken(getActivity().getWindow().getDecorView().getWindowToken());
        android.view.WindowManager.LayoutParams params = dialog.getLayoutParams2();
        params.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
        btnSave.setOnClickListener(v -> {
            String newName = input.getText().trim();
            if (!newName.isEmpty() && !newName.equals(currentName)) {
                renameFile(file, newName);
                dialog.dismiss();
            }
        });
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
        if (getActivity() != null && getActivity().getWindow() != null) {
            Window.applyGlassToPanel(dialog, getActivity().getWindow().getDecorView());
        }
    }

    private void renameFile(File file, String newName) {
        File parent = file.getParentFile();
        if (parent == null) return;
        File newFile = new File(parent, newName);
        if (file.renameTo(newFile)) {
            Toast.makeText(requireContext(), "Renamed successfully", Toast.LENGTH_SHORT).show();
            this.trackViewModel.refreshTracks();
        } else {
            Toast.makeText(requireContext(), "Rename failed", Toast.LENGTH_SHORT).show();
        }
    }

    private void addToPlaylist(Metadata metadata) {
        for (TrackEntity t : this.currentTracksList) {
            if (t.getPath() != null && t.getPath().equals(metadata.getPath())) {
                Intent intent = new Intent(requireContext(), AddToPlaylistActivity.class);
                intent.putExtra("track", (java.io.Serializable) t);
                startActivity(intent);
                return;
            }
        }
    }

    private void showDeleteConfirmation(final Metadata metadata) {
        Window.showCrystalPanel(requireContext(), getActivity().getWindow().getDecorView().getWindowToken(), getActivity().getWindow().getDecorView(), "Delete Music", "Are you sure you want to permanently delete \"" + metadata.getTitle() + "\" from storage?", "DELETE", "CANCEL", () -> {
            String path = metadata.getPath();
            if (path != null) {
                File file = new File(path);
                if (file.delete()) {
                    Toast.makeText(requireContext(), "Deleted from storage", Toast.LENGTH_SHORT).show();
                    this.trackViewModel.refreshTracks();
                } else Toast.makeText(requireContext(), "Delete failed", Toast.LENGTH_SHORT).show();
            }
        }, null);
    }

    private void openMetadataEditor(Metadata metadata) {
        for (TrackEntity t : this.currentTracksList) {
            if (t.getPath() != null && t.getPath().equals(metadata.getPath())) {
                if (getActivity() instanceof MainActivity)
                    ((MainActivity) getActivity()).openEditorWithTrack(t);
                return;
            }
        }
    }

    private void updateLanguageChips(ChipGroup langGroup) {
        if (!isAdded()) return;
        boolean autoDetect = requireContext()
                .getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
                .getBoolean(KEY_AUTO_DETECT_LANGUAGE, true);

        if (autoDetect) {
            this.trackViewModel.getDistinctLanguages().removeObservers(getViewLifecycleOwner());
            this.trackViewModel.getDistinctLanguages().observe(getViewLifecycleOwner(), langs -> {
                populateLangChips(langGroup, langs != null ? langs : new java.util.ArrayList<>());
            });
        } else {
            this.trackViewModel.getDistinctLanguages().removeObservers(getViewLifecycleOwner());
            java.util.List<String> savedLangs = new java.util.ArrayList<>(
                    com.xoeris.android.app.musify.utils.LanguageHelper.getLanguages(requireContext()));
            java.util.Collections.sort(savedLangs);
            populateLangChips(langGroup, savedLangs);
        }
    }

    private void populateLangChips(ChipGroup langGroup, java.util.List<String> languages) {
        if (langGroup == null || getContext() == null) return;
        // Remove all dynamic chips (keep the static "All" chip if present)
        int i = langGroup.getChildCount() - 1;
        while (i >= 0) {
            View child = langGroup.getChildAt(i);
            if (child instanceof Chip && child.getId() != R.id.chipLangAll) {
                langGroup.removeView(child);
            }
            i--;
        }
        for (String lang : languages) {
            Chip cb = new Chip(requireContext());
            cb.setText(lang);
            cb.setCheckable(true);
            cb.setId(View.generateViewId());
            langGroup.addView(cb);
            updateChipStyle(cb);
        }
    }
}
