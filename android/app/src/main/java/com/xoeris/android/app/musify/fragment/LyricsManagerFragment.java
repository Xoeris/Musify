package com.xoeris.android.app.musify.fragment;

import android.content.Intent;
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
import com.xoeris.android.app.musify.manager.LyricsBulkController;
import com.xoeris.android.app.musify.manager.LyricsBulkOptions;
import com.xoeris.android.app.musify.manager.MusicManager;
import com.xoeris.android.app.musify.activity.LyricsManagerActivity;
import com.xoeris.android.app.musify.activity.MainActivity;
import com.xoeris.android.app.musify.utils.SelectionHeader;
import com.xoeris.android.app.musify.viewmodel.MusicViewModel;
import com.xoeris.android.app.musify.viewmodel.TrackViewModel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import xime.media.Metadata;
import xime.media.entity.TrackEntity;
import xime.media.ui.MediaOrbitAdapter;
import xime.media.ui.OrbitLayout;
import xime.ui.bar.SearchBar;
import xime.ui.common.Button;
import xime.ui.common.Chip;
import xime.ui.menu.SubHeaderMenu;
import xime.ui.view.TextView;
import xime.ui.fragment.Fragment;

/**
 * The lyrics manager: every song in the library, with the ones that already
 * have lyrics marked.
 *
 * <p>It is the library screen with the lyrics state on it. A long press on a
 * row starts the selection, and the batch button takes the selected songs to
 * the download screen.
 */
public class LyricsManagerFragment extends Fragment implements SelectionBackHandler {

    private static final String TAG = "LyricsManagerFragment";

    private OrbitLayout tracksRecyclerView;
    private View headerView;
    private View footerView;
    private MusicManager musicManager;
    private MusicViewModel musicViewModel;
    private TrackViewModel trackViewModel;
    private SearchBar searchControl;
    private ChipGroup filterChipGroup;
    private Button batchButton;
    /** Ties the multi selection of the list to the header. */
    private SelectionHeader selectionHeader;
    private TextView tvTotalSongs;

    private final List<TrackEntity> allTracks = new ArrayList<>();
    private final List<TrackEntity> shownTracks = new ArrayList<>();
    private String currentSearchQuery = "";
    private int currentFilter = R.id.chipLyricsAll;
    private LyricsBulkOptions bulkOptions;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_lyrics_manager, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        this.musicManager = MusicManager.getInstance(requireContext());
        this.trackViewModel = new ViewModelProvider(requireActivity()).get(TrackViewModel.class);
        try {
            this.musicViewModel = new ViewModelProvider(requireActivity()).get(MusicViewModel.class);
        } catch (Exception e) {
            Log.e(TAG, "could not get the music view model", e);
        }
        this.bulkOptions = new LyricsBulkOptions(requireContext());

        initViews(view);
        setupRecyclerViewAdapter();
        setupHeader(view);
        setupUI();
        loadData();

        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(),
                new OnBackPressedCallback(true) {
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
    public boolean onBackForSelection() {
        if (this.tracksRecyclerView != null && this.tracksRecyclerView.isSelectionMode()) {
            this.tracksRecyclerView.setSelectionMode(false);
            return true;
        }
        return false;
    }

    private void initViews(View view) {
        this.tracksRecyclerView = view.findViewById(R.id.tracksRecyclerView);
        this.headerView = LayoutInflater.from(requireContext())
                .inflate(R.layout.item_lyrics_manager_header, LyricsManagerFragment.this.tracksRecyclerView, false);
        this.footerView = LayoutInflater.from(requireContext())
                .inflate(R.layout.item_library_footer, LyricsManagerFragment.this.tracksRecyclerView, false);

        // Long pressing a row starts the selection. The header then says how
        // many rows are picked, the same way the other lists do it.
        if (getActivity() instanceof MainActivity) {
            this.selectionHeader = new SelectionHeader(
                    ((MainActivity) getActivity()).getHeaderAction(),
                    this.tracksRecyclerView.getSelection(),
                    getString(R.string.lyrics_bulk_title));
        }

        final SubHeaderMenu mha = (SubHeaderMenu) this.headerView;
        mha.setTopSpacer(dpToPx(100));
        if (getActivity() instanceof MainActivity) {
            mha.setToolbarHeight(((MainActivity) getActivity()).getHeaderAction().getCollapsedHeight());
        }
        this.searchControl = mha.getSearchControl();

        this.filterChipGroup = new ChipGroup(requireContext());
        this.filterChipGroup.setId(R.id.lyricsFilterChipGroup);
        this.filterChipGroup.setSingleLine(true);
        this.filterChipGroup.setSelectionRequired(true);
        this.filterChipGroup.setSingleSelection(true);
        this.filterChipGroup.setChipSpacingHorizontal(dpToPx(8));
        addChip(this.filterChipGroup, R.id.chipLyricsAll, getString(R.string.lyrics_bulk_filter_all), true);
        addChip(this.filterChipGroup, R.id.chipLyricsHas, getString(R.string.lyrics_bulk_filter_has), false);
        addChip(this.filterChipGroup, R.id.chipLyricsNone, getString(R.string.lyrics_bulk_filter_none), false);
        mha.addChipGroup(this.filterChipGroup);

        this.batchButton = new Button(requireContext());
        this.batchButton.setId(R.id.btnBatchLyrics);
        this.batchButton.setText(getString(R.string.lyrics_bulk_batch_download));
        this.batchButton.setIconResource(R.drawable.ic_file_download);
        mha.addActionView(this.batchButton);

        mha.addFlexibleSpacer();

        this.tvTotalSongs = new TextView(requireContext());
        this.tvTotalSongs.setId(R.id.tvLyricsSongCount);
        this.tvTotalSongs.setText(getString(R.string.lyrics_bulk_song_count, 0));
        this.tvTotalSongs.setAlpha(0.7f);
        mha.addActionView(this.tvTotalSongs);
    }

    private void addChip(ChipGroup group, int id, String text, boolean checked) {
        final Chip chip = new Chip(requireContext());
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
        chip.setTextColor(getResources().getColorStateList(R.color.chip_text_color, null));
        chip.setChipIconTintResource(android.R.color.black);
        chip.setChipStrokeWidth(chip.isChecked() ? 0 : dpToPx(1));
        chip.setChipStrokeColorResource(R.color.musify_text_secondary);
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    private void setupRecyclerViewAdapter() {
        this.tracksRecyclerView.setSelectionListener(new MediaOrbitAdapter.SelectionListener() {
            @Override
            public void onSelectionModeChanged(boolean mode) {
                updateBatchButton();
            }

            @Override
            public void onSelectionCountChanged(int count) {
                updateBatchButton();
            }
        });

        this.tracksRecyclerView.setOnItemClickListener(new MediaOrbitAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(Metadata metadata, int position) {
                if (LyricsManagerFragment.this.tracksRecyclerView != null && LyricsManagerFragment.this.tracksRecyclerView.isSelectionMode()) {
                    return;
                }
                int index = -1;
                final String id = identifierOf(metadata.getPath(), metadata.getTitle(), metadata.getArtist());
                for (int i = 0; i < shownTracks.size(); i++) {
                    final TrackEntity t = shownTracks.get(i);
                    final String trackId = identifierOf(t.getPath(), t.getTitle(), t.getArtist());
                    if (trackId != null && trackId.equals(id)) {
                        index = i;
                        break;
                    }
                }
                if (index == -1) return;
                final List<TrackEntity> toPlay = new ArrayList<>(shownTracks);
                if (LyricsManagerFragment.this.musicViewModel != null && LyricsManagerFragment.this.musicViewModel.isServiceBound()) {
                    LyricsManagerFragment.this.musicViewModel.playTracks(toPlay, index, "Lyrics Manager", -1L);
                } else if (LyricsManagerFragment.this.musicManager != null) {
                    LyricsManagerFragment.this.musicManager.play(toPlay, index, "Lyrics Manager", -1L);
                }
            }

            @Override
            public void onItemMoreClick(Metadata metadata, View view) {
                // Nothing more to offer here.
            }

            @Override
            public void onItemLongClick(Metadata metadata, int position, View view) {
                // The long press starts the selection, which the orbit list
                // does on its own.
            }
        });

        if (getActivity() instanceof MainActivity) {
            final MainActivity activity = (MainActivity) getActivity();
            this.tracksRecyclerView.applyTheme(activity.getPrimaryColor(), activity.getOnPrimaryColor(),
                    activity.getCardColor(), activity.getOnSurfaceColor());
        }
    }

    private void setupHeader(View view) {
        this.tracksRecyclerView.setHeaderView(this.headerView);
        this.tracksRecyclerView.setFooterView(this.footerView);
        xime.system.optimization.zenith.AdapterZenith.setupSmoothScroll(LyricsManagerFragment.this.tracksRecyclerView);

        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).onFragmentAttached(
                    getString(R.string.lyrics_bulk_title), LyricsManagerFragment.this.tracksRecyclerView, this.searchControl);
        }
    }

    private void setupUI() {
        final SearchBar.OnSearchListener listener = new SearchBar.OnSearchListener() {
            @Override
            public void onSearchChanged(String text) {
                currentSearchQuery = text != null ? text : "";
                applyFilter();
            }

            @Override
            public void onSearchCleared() {
                currentSearchQuery = "";
                applyFilter();
            }
        };
        if (this.searchControl != null) this.searchControl.setOnSearchListener(listener);
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).getHeaderAction().setOnSearchListener(listener);
        }

        if (this.filterChipGroup != null) {
            this.filterChipGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
                if (checkedIds != null && !checkedIds.isEmpty()) {
                    currentFilter = checkedIds.get(0);
                }
                applyFilter();
            });
        }

        if (this.batchButton != null) {
            this.batchButton.setOnClickListener(v -> openBatchScreen());
        }
    }

    /**
     * The identity of a row, the same one the orbit list uses for the
     * selection, so the selected rows can be matched back to the songs.
     */
    private static String identifierOf(String path, String title, String artist) {
        if (path != null) return path;
        return (title != null ? title : "") + "|" + (artist != null ? artist : "");
    }
    private void updateBatchButton() {
        if (this.batchButton == null) return;
        final boolean selecting = LyricsManagerFragment.this.tracksRecyclerView != null && LyricsManagerFragment.this.tracksRecyclerView.isSelectionMode();
        final int selected = selecting ? LyricsManagerFragment.this.tracksRecyclerView.getSelectedIds().size() : 0;
        if (selecting) {
            this.batchButton.setText(getString(R.string.lyrics_bulk_download_selected, selected));
            this.batchButton.setIconResource(R.drawable.ic_file_download);
        } else {
            this.batchButton.setText(getString(R.string.lyrics_bulk_batch_download));
            this.batchButton.setIconResource(R.drawable.ic_file_download);
        }
    }

    private void openBatchScreen() {
        final List<TrackEntity> chosen = new ArrayList<>();
        if (LyricsManagerFragment.this.tracksRecyclerView != null && LyricsManagerFragment.this.tracksRecyclerView.isSelectionMode()) {
            final java.util.Set<String> selected = LyricsManagerFragment.this.tracksRecyclerView.getSelectedIds();
            for (TrackEntity t : LyricsManagerFragment.this.shownTracks) {
                final String id = identifierOf(t.getPath(), t.getTitle(), t.getArtist());
                if (selected.contains(id)) chosen.add(t);
            }
        } else {
            chosen.addAll(LyricsManagerFragment.this.shownTracks);
        }
        if (chosen.isEmpty()) {
            Toast.makeText(requireContext(), R.string.lyrics_bulk_nothing_selected, Toast.LENGTH_SHORT).show();
            return;
        }
        final Intent intent = new Intent(requireContext(), LyricsManagerActivity.class);
        intent.putExtra(LyricsManagerActivity.EXTRA_TRACK_PATHS, pathsOf(chosen));
        startActivity(intent);
    }

    private static ArrayList<String> pathsOf(List<TrackEntity> tracks) {
        final ArrayList<String> paths = new ArrayList<>();
        for (TrackEntity t : tracks) {
            if (t.getPath() != null) paths.add(t.getPath());
        }
        return paths;
    }

    private void loadData() {
        this.trackViewModel.getFilteredTracks().observe(getViewLifecycleOwner(), tracks -> {
            if (tracks == null) return;
            this.allTracks.clear();
            this.allTracks.addAll(tracks);
            applyFilter();
        });
        this.trackViewModel.searchTracks("");
    }

    private void applyFilter() {
        LyricsManagerFragment.this.shownTracks.clear();
        final String query = currentSearchQuery.toLowerCase(Locale.ROOT);
        int withLyrics = 0;
        for (TrackEntity t : this.allTracks) {
            final boolean has = LyricsBulkController.hasLyrics(t);
            if (has) withLyrics++;
            if (currentFilter == R.id.chipLyricsHas && !has) continue;
            if (currentFilter == R.id.chipLyricsNone && has) continue;
            if (!query.isEmpty()) {
                final String title = t.getTitle() != null ? t.getTitle().toLowerCase(Locale.ROOT) : "";
                final String artist = t.getArtist() != null ? t.getArtist().toLowerCase(Locale.ROOT) : "";
                if (!title.contains(query) && !artist.contains(query)) continue;
            }
            LyricsManagerFragment.this.shownTracks.add(t);
        }

        final List<Metadata> items = new ArrayList<>();
        for (TrackEntity t : LyricsManagerFragment.this.shownTracks) {
            final Metadata.Builder builder = new Metadata.Builder()
                    .setTitle(t.getTitle())
                    .setArtist(t.getArtist())
                    .setDurationMs(t.getDuration())
                    .setPath(t.getPath());
            if (t.getAlbumArt() != null) builder.setCoverImage(t.getAlbumArt());
            // The right hand slot of the row carries the state of the song.
            builder.setLanguage(LyricsBulkController.hasLyrics(t) ? "♪" : "");
            items.add(builder.build());
        }
        this.tracksRecyclerView.setMediaItems(items);

        if (this.tvTotalSongs != null) {
            this.tvTotalSongs.setText(getString(R.string.lyrics_bulk_song_count, LyricsManagerFragment.this.shownTracks.size()));
        }
        updateBatchButton();
    }
}
