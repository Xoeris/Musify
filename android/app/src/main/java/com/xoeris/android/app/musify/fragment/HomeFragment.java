package com.xoeris.android.app.musify.fragment;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.style.RelativeSizeSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.chip.ChipGroup;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.adapter.MediaSquareAdapter;
import com.xoeris.android.app.musify.utils.SelectionHeader;
import com.xoeris.android.app.musify.adapter.QuickAccessAdapter;
import com.xoeris.android.app.musify.manager.MusicManager;
import com.xoeris.android.app.musify.activity.MainActivity;
import com.xoeris.android.app.musify.activity.PlaylistActivity;
import com.xoeris.android.app.musify.viewmodel.MusicViewModel;
import com.xoeris.android.app.musify.viewmodel.PlaylistViewModel;
import com.xoeris.android.app.musify.viewmodel.TrackViewModel;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import xime.ui.common.Chip;
import xime.ui.layout.FlowLayout;
import xime.haptic.HapticSoundEffect;
import xime.media.entity.PlaylistEntity;
import xime.media.entity.TrackEntity;
import xime.media.Metadata;
import xime.media.ui.OrbitLayout;
import xime.ui.fragment.Fragment;
import xime.ui.bar.SearchBar;
import xime.ui.menu.SubHeaderMenu;

/* HomeFragment restoration. */
public class HomeFragment extends Fragment implements SelectionBackHandler, SelectionActionHandler {
    private final Map<Long, String> warmedPlaylistArtwork = new HashMap<>();
    private final Map<Long, List<android.widget.ImageView>> artworkWarmupTargets = new HashMap<>();
    private Chip chipAll;
    private Chip chipMusic;
    private Chip chipPlaylists;
    private MusicManager musicManager;
    private MusicViewModel musicViewModel;
    private MediaSquareAdapter newMusicAdapter;
    /** Ties the multi selection of the list to the header. */
    private SelectionHeader selectionHeader;
    private PlaylistViewModel playlistViewModel;
    private QuickAccessAdapter quickAccessAdapter;
    private OrbitLayout recyclerViewNewMusic;
    private OrbitLayout recyclerViewQuickAccess;
    private OrbitLayout recyclerViewStations;
    private SearchBar searchControl;
    private HapticSoundEffect soundEffectHaptic;
    private MediaSquareAdapter stationsAdapter;
    private TrackViewModel trackViewModel;
    private List<Metadata> allMetadataList = new ArrayList<>();
    private List<TrackEntity> allTracksList = new ArrayList<>();
    private List<TrackEntity> newMusicTrackEntityEntities = new ArrayList<>();
    private List<TrackEntity> stationTrackEntityEntities = new ArrayList<>();

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        this.musicManager = MusicManager.getInstance(requireContext());
        this.playlistViewModel = new ViewModelProvider(requireActivity()).get(PlaylistViewModel.class);
        this.trackViewModel = new ViewModelProvider(requireActivity()).get(TrackViewModel.class);
        try {
            this.musicViewModel = new ViewModelProvider(requireActivity()).get(MusicViewModel.class);
        } catch (Exception e) {
            e.printStackTrace();
        }
        initViews(view);
        setupRecyclerViews();
        setupHeader(view);
        this.musicManager.getEngine().getMusic().getMetadataSignal().observe(this::updatePlayingState);
        loadData();
    }

    private void updatePlayingState(Metadata metadata) {
        if (metadata != null) {
            String trackId = metadata.getPath() != null ? metadata.getPath() : metadata.getTitle();
            if (this.newMusicAdapter != null) this.newMusicAdapter.setPlayingId(trackId);
            if (this.stationsAdapter != null) this.stationsAdapter.setPlayingId(trackId);
        } else {
            if (this.newMusicAdapter != null) this.newMusicAdapter.setPlayingId(null);
            if (this.stationsAdapter != null) this.stationsAdapter.setPlayingId(null);
        }
    }

    private void initViews(View view) {
        this.recyclerViewQuickAccess = view.findViewById(R.id.recyclerViewQuickAccess);
        this.recyclerViewNewMusic = view.findViewById(R.id.recyclerViewNewMusic);
        this.recyclerViewStations = view.findViewById(R.id.recyclerViewStations);

        SubHeaderMenu mha = view.findViewById(R.id.homeSubHeader);
        if (mha != null) {
            mha.setTopSpacer(dpToPx(100));
            if (getActivity() instanceof MainActivity) {
                mha.setToolbarHeight(((MainActivity) getActivity()).getHeaderAction().getCollapsedHeight());
            }
            this.searchControl = mha.getSearchControl();

            ChipGroup categoryGroup = new ChipGroup(requireContext());
            categoryGroup.setSingleLine(true);
            categoryGroup.setSelectionRequired(true);
            categoryGroup.setSingleSelection(true);

            this.chipAll = addChip(categoryGroup, R.id.chipAll, "All", true);
            this.chipMusic = addChip(categoryGroup, R.id.chipMusic, "Music", false);
            this.chipPlaylists = addChip(categoryGroup, R.id.chipPlaylists, "Playlists", false);
            mha.addChipGroup(categoryGroup);

            categoryGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
                if (!checkedIds.isEmpty()) {
                    int id = checkedIds.get(0);
                    updateChipStyle(this.chipAll);
                    updateChipStyle(this.chipMusic);
                    updateChipStyle(this.chipPlaylists);
                    applyCategoryFilter(id);
                }
            });
        }
        
        applyCategoryFilter(R.id.chipAll);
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

    private void applyCategoryFilter(int checkedId) {
        View layoutQuickAccess = getView().findViewById(R.id.layoutQuickAccess);
        View headerNewMusic = getView().findViewById(R.id.headerNewMusic);
        View layoutNewMusic = getView().findViewById(R.id.layoutNewMusic);
        View headerStations = getView().findViewById(R.id.headerStations);
        View layoutStations = getView().findViewById(R.id.layoutStations);
        
        int qaVis = checkedId == R.id.chipMusic ? View.GONE : View.VISIBLE;
        int mVis = checkedId == R.id.chipPlaylists ? View.GONE : View.VISIBLE;
        
        if (layoutQuickAccess != null) layoutQuickAccess.setVisibility(qaVis);
        if (headerNewMusic != null) headerNewMusic.setVisibility(mVis);
        if (layoutNewMusic != null) layoutNewMusic.setVisibility(mVis);
        if (headerStations != null) headerStations.setVisibility(mVis);
        if (layoutStations != null) layoutStations.setVisibility(mVis);
    }

    private void updateChipStyle(Chip chip) {
        if (chip == null) return;
        chip.setChipBackgroundColorResource(R.color.chip_background_color);
        chip.setTextColor(androidx.core.content.ContextCompat.getColorStateList(requireContext(), R.color.chip_text_color));
        chip.setChipIconTintResource(android.R.color.black);
        chip.setChipStrokeWidth(chip.isChecked() ? 0 : getResources().getDisplayMetrics().density);
        chip.setChipStrokeColorResource(R.color.musify_text_secondary);
    }

    @Override
    public boolean onBackForSelection() {
        return this.selectionHeader != null && this.selectionHeader.leave();
    }

    /**
     * Plays the tiles that are picked.
     */
    @Override
    public boolean onSelectionAction(int itemId) {
        if (itemId != R.id.action_selection_play) return false;
        if (this.newMusicAdapter == null) return true;
        final java.util.Set<String> picked = this.newMusicAdapter.getSelection().getSelectedIds();
        if (picked.isEmpty()) return true;

        final java.util.List<TrackEntity> chosen = new java.util.ArrayList<>();
        for (TrackEntity track : this.newMusicTrackEntityEntities) {
            if (picked.contains(track.getPath())) chosen.add(track);
        }
        if (chosen.isEmpty()) return true;

        if (this.musicViewModel != null && this.musicViewModel.isServiceBound()) {
            this.musicViewModel.playTracks(chosen, 0);
        } else if (this.musicManager != null) {
            this.musicManager.play(chosen, 0);
        }
        this.newMusicAdapter.getSelection().stop();
        return true;
    }

    private void setupRecyclerViews() {
        this.soundEffectHaptic = new HapticSoundEffect(requireContext());
        
        this.quickAccessAdapter = new QuickAccessAdapter((playlist, title, artwork, card) -> {
            if (playlist != null) {
                Intent intent = new Intent(requireContext(), PlaylistActivity.class);
                intent.putExtra("playlist_id", playlist.getId());
                intent.putExtra("playlist_name", playlist.getName());
                com.xoeris.android.app.musify.utils.ActivityMorph.open(
                        requireActivity(), title, artwork, card, intent);
            }
        });
        this.recyclerViewQuickAccess.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        this.recyclerViewQuickAccess.setAdapter(this.quickAccessAdapter);
        this.soundEffectHaptic.attachTo(this.recyclerViewQuickAccess);

        this.newMusicAdapter = new MediaSquareAdapter((song, position) -> {
            if (!this.newMusicTrackEntityEntities.isEmpty()) {
                int clampedPos = Math.max(0, Math.min(position, this.newMusicTrackEntityEntities.size() - 1));
                if (this.musicViewModel != null && this.musicViewModel.isServiceBound()) {
                    this.musicViewModel.playTracks(this.newMusicTrackEntityEntities, clampedPos);
                } else if (this.musicManager != null) {
                    this.musicManager.play(this.newMusicTrackEntityEntities, clampedPos);
                }
            }
        });
        this.recyclerViewNewMusic.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        this.recyclerViewNewMusic.setAdapter(this.newMusicAdapter);
        this.soundEffectHaptic.attachTo(this.recyclerViewNewMusic);

        // Long pressing a tile starts the selection, the same way it does in
        // the other lists. The header then says how many are picked, and the
        // bar at the bottom carries the actions for the picked tiles.
        if (getActivity() instanceof MainActivity) {
            this.selectionHeader = new SelectionHeader(
                    ((MainActivity) getActivity()).getHeaderAction(),
                    this.newMusicAdapter.getSelection(), "Home")
                    .withFooter(((MainActivity) getActivity()).getBottomNavigation(),
                            R.menu.bottom_navigation_menu, R.menu.selection_media_menu);
        }

        this.stationsAdapter = new MediaSquareAdapter((song, position) -> {
            if (!this.stationTrackEntityEntities.isEmpty()) {
                int clampedPos = Math.max(0, Math.min(position, this.stationTrackEntityEntities.size() - 1));
                if (this.musicViewModel != null && this.musicViewModel.isServiceBound()) {
                    this.musicViewModel.playTracks(this.stationTrackEntityEntities, clampedPos);
                } else if (this.musicManager != null) {
                    this.musicManager.play(this.stationTrackEntityEntities, clampedPos);
                }
            }
        });
        this.recyclerViewStations.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        this.recyclerViewStations.setAdapter(this.stationsAdapter);
        this.soundEffectHaptic.attachTo(this.recyclerViewStations);
        
        if (getActivity() instanceof MainActivity) {
            MainActivity activity = (MainActivity) getActivity();
            this.newMusicAdapter.applyTheme(activity.getPrimaryColor(), activity.getOnPrimaryColor(), activity.getSurfaceColor(), activity.getOnSurfaceColor());
            this.stationsAdapter.applyTheme(activity.getPrimaryColor(), activity.getOnPrimaryColor(), activity.getSurfaceColor(), activity.getOnSurfaceColor());
        }
    }

    private void setupHeader(View view) {
        if (getActivity() instanceof MainActivity) {
            FlowLayout nestedScrollView = view.findViewById(R.id.nestedScrollView);
            ((MainActivity) getActivity()).onFragmentAttached("Home", nestedScrollView, this.searchControl, MainActivity.NavType.EXIT);
        }
    }

    private CharSequence getGreeting() {
        String greeting;
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (hour >= 5 && hour < 12) greeting = "Good morning";
        else if (hour >= 12 && hour < 18) greeting = "Good afternoon";
        else greeting = "Good evening";
        
        try {
            SharedPreferences prefs = requireContext().getSharedPreferences("xoeris_user_prefs", 0);
            String name = prefs.getString("user_display_name", "User");
            if (name != null && !name.isEmpty()) {
                String fullText = greeting + ", " + name;
                SpannableString spannable = new SpannableString(fullText);
                int start = greeting.length() + 2;
                if (start < fullText.length()) spannable.setSpan(new RelativeSizeSpan(0.75f), start, fullText.length(), 33);
                return spannable;
            }
        } catch (Exception ignored) {}
        return greeting;
    }

    // Warm only the first visible rows of the leading Home playlists. The exact
    // request matches PlaylistTrackAdapter so its initial binds hit memory cache.
    private void warmPlaylistArtwork(long playlistId, List<TrackEntity> tracks) {
        StringBuilder signature = new StringBuilder();
        int count = Math.min(6, tracks.size());
        for (int i = 0; i < count; i++) {
            signature.append(tracks.get(i).getId()).append(':')
                    .append(tracks.get(i).getAlbumArt()).append(';');
        }
        String key = signature.toString();
        if (key.equals(warmedPlaylistArtwork.get(playlistId))) return;
        warmedPlaylistArtwork.put(playlistId, key);
        List<android.widget.ImageView> targets = new ArrayList<>();
        artworkWarmupTargets.put(playlistId, targets);
        for (int i = 0; i < count; i++) {
            String art = tracks.get(i).getAlbumArt();
            if (art == null || art.isEmpty()) continue;
            android.widget.ImageView target = new android.widget.ImageView(requireContext());
            targets.add(target);
            xime.imaging.Prism.with(requireContext()).load(art)
                    .apply(new xime.imaging.PrismOptions().preferRgb565().centerCrop())
                    .override(200, 200).crossFade(false).into(target);
        }
    }

    private void loadData() {
        this.playlistViewModel.getAllPlaylists().observe(getViewLifecycleOwner(), playlists -> {
            if (playlists != null && !playlists.isEmpty()) {
                this.quickAccessAdapter.setPlaylists(playlists);
                View layoutQuickAccess = getView().findViewById(R.id.layoutQuickAccess);
                if (layoutQuickAccess != null) layoutQuickAccess.setVisibility(View.VISIBLE);
                
                final Map<Long, String> thumbnails = new HashMap<>();
                for (PlaylistEntity p : playlists) {
                    if (playlists.indexOf(p) < 4 || p.getBackgroundImageUri() == null
                            || p.getBackgroundImageUri().isEmpty()) {
                        final boolean warmArtwork = playlists.indexOf(p) < 4;
                        this.playlistViewModel.getPlaylistTracks(p.getId()).observe(getViewLifecycleOwner(), tracks -> {
                            if (tracks != null && !tracks.isEmpty()) {
                                if (warmArtwork) warmPlaylistArtwork(p.getId(), tracks);
                                if (p.getBackgroundImageUri() == null
                                        || p.getBackgroundImageUri().isEmpty()) {
                                    thumbnails.put(p.getId(), tracks.get(0).getAlbumArt());
                                    this.quickAccessAdapter.setPlaylistThumbnails(thumbnails);
                                }
                            }
                        });
                    }
                }
            } else {
                View layoutQuickAccess = getView().findViewById(R.id.layoutQuickAccess);
                if (layoutQuickAccess != null) layoutQuickAccess.setVisibility(View.GONE);
            }
        });
        
        this.trackViewModel.getAllTracks().observe(getViewLifecycleOwner(), tracks -> {
            if (tracks != null && !tracks.isEmpty()) {
                this.allTracksList = tracks;
                this.allMetadataList.clear();
                for (TrackEntity t : tracks) this.allMetadataList.add(this.musicManager.convertToMetadata(t));
                
                int newMusicCount = Math.min(10, tracks.size());
                this.newMusicTrackEntityEntities.clear();
                this.newMusicTrackEntityEntities.addAll(tracks.subList(0, newMusicCount));
                this.newMusicAdapter.setItems(this.allMetadataList.subList(0, newMusicCount));
                
                List<Integer> indices = new ArrayList<>();
                for (int i = 0; i < tracks.size(); i++) indices.add(i);
                Collections.shuffle(indices);
                
                int stationCount = Math.min(5, indices.size());
                this.stationTrackEntityEntities.clear();
                List<Metadata> stations = new ArrayList<>();
                for (int i = 0; i < stationCount; i++) {
                    int idx = indices.get(i);
                    this.stationTrackEntityEntities.add(tracks.get(idx));
                    stations.add(this.allMetadataList.get(idx));
                }
                this.stationsAdapter.setItems(stations);
            }
        });
    }

    @Override
    public void onDestroyView() {
        artworkWarmupTargets.clear();
        warmedPlaylistArtwork.clear();
        if (this.soundEffectHaptic != null) {
            this.soundEffectHaptic.release();
            this.soundEffectHaptic = null;
        }
        super.onDestroyView();
    }
}

