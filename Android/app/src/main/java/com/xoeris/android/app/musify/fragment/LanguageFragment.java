package com.xoeris.android.app.musify.fragment;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.manager.MusicManager;
import com.xoeris.android.app.musify.activity.MainActivity;
import com.xoeris.android.app.musify.viewmodel.MusicViewModel;
import com.xoeris.android.app.musify.viewmodel.TrackViewModel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import xime.media.entity.TrackEntity;
import xime.media.Metadata;
import xime.ui.menu.HeaderMenu;
import xime.ui.common.FloatingButton;
import xime.ui.common.TextField;
import xime.ui.fragment.Fragment;
import xime.system.optimization.zenith.CoreZenith;
import xime.ui.utils.Window;
import com.xoeris.android.app.musify.activity.AddToPlaylistActivity;
import com.xoeris.android.app.musify.utils.SelectionHeader;
import xime.media.ui.OrbitLayout;
import xime.ui.bar.SearchBar;
import xime.ui.common.Button;
import xime.ui.dialog.Dialog;
import xime.ui.menu.SubHeaderMenu;
import com.xoeris.android.app.musify.utils.GlobalMiniPlayerManager;

public class LanguageFragment extends Fragment implements SelectionBackHandler, SelectionActionHandler {
    private static final String TAG = "LanguageFragment";
    private OrbitLayout languagesRecyclerView;
    /** Ties the multi selection of the list to the header. */
    private SelectionHeader selectionHeader;
    private xime.ui.view.TextView tvTotalLanguages;
    private SearchBar searchControl;
    private Button shuffleAllButton;
    private String currentSearchQuery = "";
    private View headerView;
    private View footerView;
    private TrackViewModel trackViewModel;
    private MusicViewModel musicViewModel;
    private MusicManager musicManager;
    private List<TrackEntity> allTracks = new ArrayList<>();
    private final Map<String, List<TrackEntity>> groupedTracks = new TreeMap<>();
    
    private TrackEntity selectedTrackForNewLanguage = null;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_language, container, false);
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

        this.languagesRecyclerView = view.findViewById(R.id.languagesRecyclerView);

        // Long pressing a row starts the selection. The header then says how
        // many rows are picked, the back button puts the list back, and the
        // bar at the bottom carries the actions for the picked rows.
        if (getActivity() instanceof MainActivity) {
            this.selectionHeader = new SelectionHeader(
                    ((MainActivity) getActivity()).getHeaderAction(),
                    this.languagesRecyclerView.getSelection(), "Languages")
                    .withFooter(((MainActivity) getActivity()).getBottomNavigation(),
                            R.menu.bottom_navigation_menu, R.menu.selection_language_menu);
        }
        
        // Inflate Header & Footer
        this.headerView = LayoutInflater.from(requireContext()).inflate(R.layout.item_languages_header, this.languagesRecyclerView, false);
        SubHeaderMenu mha = (SubHeaderMenu) this.headerView;
        mha.setTopSpacer(dpToPx(100));
        if (getActivity() instanceof MainActivity) {
            mha.setToolbarHeight(((MainActivity) getActivity()).getHeaderAction().getCollapsedHeight());
        }

        this.searchControl = mha.getSearchControl();

        this.shuffleAllButton = new Button(requireContext());
        this.shuffleAllButton.setText("Shuffle All");
        this.shuffleAllButton.setIconResource(R.drawable.ic_shuffle);
        mha.addActionView(this.shuffleAllButton);

        mha.addFlexibleSpacer();

        this.tvTotalLanguages = new xime.ui.view.TextView(requireContext());
        this.tvTotalLanguages.setText("0 Languages");
        this.tvTotalLanguages.setAlpha(0.7f);
        mha.addActionView(this.tvTotalLanguages);

        this.footerView = LayoutInflater.from(requireContext()).inflate(R.layout.item_library_footer, this.languagesRecyclerView, false);

        if (this.languagesRecyclerView != null) {
            this.languagesRecyclerView.setHeaderView(this.headerView);
            this.languagesRecyclerView.setFooterView(this.footerView);
            xime.system.optimization.zenith.AdapterZenith.setupSmoothScroll(this.languagesRecyclerView);

            if (getActivity() instanceof MainActivity) {
                MainActivity activity = (MainActivity) getActivity();
                this.languagesRecyclerView.applyTheme(activity.getPrimaryColor(), activity.getOnPrimaryColor(), activity.getCardColor(), activity.getOnSurfaceColor());
            }

            this.languagesRecyclerView.setOnItemClickListener((metadata, position) -> {
                String lang = metadata.getTitle();
                List<TrackEntity> tracks = groupedTracks.get(lang);
                if (tracks != null && !tracks.isEmpty()) {
                    LanguageTracksBottomSheet sheet = LanguageTracksBottomSheet.newInstance(lang, tracks);
                    sheet.show(getChildFragmentManager(), "LanguageTracks");
                }
            });
        }

        setupUI();
        setupHeader(view);
        setupFab();
        loadData();
    }

    /**
     * The actions for the picked languages.
     */
    @Override
    public boolean onSelectionAction(int itemId) {
        if (itemId == R.id.action_selection_play) {
            playPickedLanguages();
            return true;
        }
        if (itemId == R.id.action_selection_add_to_playlist) {
            addPickedLanguagesToPlaylist();
            return true;
        }
        return false;
    }

    /** The songs of the languages that are picked. */
    private List<TrackEntity> pickedLanguageTracks() {
        final List<TrackEntity> chosen = new ArrayList<>();
        if (this.languagesRecyclerView == null) return chosen;
        final java.util.Set<String> picked = this.languagesRecyclerView.getSelectedIds();
        if (picked.isEmpty()) return chosen;
        for (Map.Entry<String, List<TrackEntity>> entry : this.groupedTracks.entrySet()) {
            if (picked.contains(entry.getKey())) {
                chosen.addAll(entry.getValue());
            }
        }
        return chosen;
    }

    /** Plays the songs of the languages that are picked. */
    private void playPickedLanguages() {
        final List<TrackEntity> chosen = pickedLanguageTracks();
        if (chosen.isEmpty()) return;
        if (this.musicViewModel != null && this.musicViewModel.isServiceBound()) {
            this.musicViewModel.playTracks(chosen, 0);
        } else if (this.musicManager != null) {
            this.musicManager.play(chosen, 0);
        }
        this.languagesRecyclerView.setSelectionMode(false);
    }

    /** Puts the songs of the languages that are picked into a playlist. */
    private void addPickedLanguagesToPlaylist() {
        final List<TrackEntity> chosen = pickedLanguageTracks();
        if (chosen.isEmpty()) return;
        final Intent intent = new Intent(requireContext(), AddToPlaylistActivity.class);
        intent.putExtra("tracks", (java.io.Serializable) new ArrayList<>(chosen));
        startActivity(intent);
        this.languagesRecyclerView.setSelectionMode(false);
    }

    @Override
    public boolean onBackForSelection() {
        if (this.languagesRecyclerView != null && this.languagesRecyclerView.isSelectionMode()) {
            this.languagesRecyclerView.setSelectionMode(false);
            return true;
        }
        return false;
    }

    private void setupUI() {
        SearchBar.OnSearchListener sl = new SearchBar.OnSearchListener() {
            @Override
            public void onSearchChanged(String text) {
                currentSearchQuery = text;
                updateUI();
            }

            @Override
            public void onSearchCleared() {
                currentSearchQuery = "";
                updateUI();
            }
        };
        if (this.searchControl != null) {
            this.searchControl.setOnSearchListener(sl);
        }
        if (getActivity() instanceof MainActivity) {
            HeaderMenu header = ((MainActivity) getActivity()).getHeaderAction();
            if (header != null) {
                header.setOnSearchListener(sl);
            }
        }

        if (this.shuffleAllButton != null) {
            this.shuffleAllButton.setOnClickListener(v -> {
                if (allTracks != null && !allTracks.isEmpty()) {
                    if (musicViewModel != null && musicViewModel.isServiceBound()) {
                        musicViewModel.shuffleAll(allTracks);
                    } else {
                        musicManager.play(allTracks, 0, "Library", -1L);
                        if (!musicManager.getEngine().isShuffleEnabled()) {
                            musicManager.getEngine().setShuffleEnabled(true);
                        }
                    }
                }
            });
        }
    }

    private void setupHeader(View view) {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).onFragmentAttached("Languages", this.languagesRecyclerView, this.searchControl);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        updateFabVisibility();
    }

    private void updateFabVisibility() {
        if (getActivity() instanceof MainActivity) {
            MainActivity activity = (MainActivity) getActivity();
            View fab = activity.getFab();
            if (fab != null) {
                android.content.SharedPreferences prefs = requireContext().getSharedPreferences("theme_prefs", android.content.Context.MODE_PRIVATE);
                boolean isAutoDetectOn = prefs.getBoolean("auto_detect_language", true);
                fab.setVisibility(isAutoDetectOn ? View.GONE : View.VISIBLE);
            }
        }
    }

    private void setupFab() {
        if (getActivity() instanceof MainActivity) {
            MainActivity activity = (MainActivity) getActivity();
            View fab = activity.getFab();
            if (fab != null) {
                android.content.SharedPreferences prefs = requireContext().getSharedPreferences("theme_prefs", android.content.Context.MODE_PRIVATE);
                boolean isAutoDetectOn = prefs.getBoolean("auto_detect_language", true);
                fab.setVisibility(isAutoDetectOn ? View.GONE : View.VISIBLE);
                if (fab instanceof FloatingButton) {
                    ((FloatingButton) fab).setImageResource(R.drawable.ic_add);
                }
                fab.setOnClickListener(v -> showCreateLanguageDialog());
                activity.getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                    if (!isAdded() || fab == null) return;
                    int totalReservedHeight = GlobalMiniPlayerManager.getTotalReservedHeight(activity);
                    int defaultMargin = (int) (getResources().getDisplayMetrics().density * 8.0f);
                    int targetOffset = totalReservedHeight + defaultMargin;
                    ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) fab.getLayoutParams();
                    if (lp != null && lp.bottomMargin != targetOffset) {
                        lp.bottomMargin = targetOffset;
                        fab.setLayoutParams(lp);
                        fab.setElevation(getResources().getDisplayMetrics().density * 16.0f);
                    }
                });
            }
        }
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    private List<TrackEntity> selectedTracksForNewLanguage = new ArrayList<>();

    private void showCreateLanguageDialog() {
        this.selectedTracksForNewLanguage.clear();
        View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_create_language, null);
        
        final TextField nameInput = dialogView.findViewById(R.id.languageNameInput);
        final xime.ui.view.TextView tvSelectedTrackName = dialogView.findViewById(R.id.tvSelectedTrackName);
        Button btnSelectTrack = dialogView.findViewById(R.id.btnSelectTrack);
        Button btnCancel = dialogView.findViewById(R.id.btn_cancel);
        Button btnCreate = dialogView.findViewById(R.id.btn_create);

        final Dialog dialog = new Dialog(requireContext());
        dialog.setContentView(dialogView);
        dialog.setToken(requireActivity().getWindow().getDecorView().getWindowToken());
        android.view.WindowManager.LayoutParams params = dialog.getLayoutParams2();
        params.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

        if (btnSelectTrack != null) {
            btnSelectTrack.setOnClickListener(v -> {
                TrackSelectorBottomSheet sheet = TrackSelectorBottomSheet.newInstance(this.allTracks, tracks -> {
                    this.selectedTracksForNewLanguage = tracks;
                    if (tvSelectedTrackName != null) {
                        if (tracks.isEmpty()) {
                            tvSelectedTrackName.setText("Select songs to assign...");
                        } else {
                            tvSelectedTrackName.setText(tracks.size() + " songs selected");
                        }
                    }
                });
                sheet.show(getChildFragmentManager(), "TrackSelector");
            });
        }

        if (btnCancel != null) {
            btnCancel.setOnClickListener(v -> dialog.dismiss());
        }

        if (btnCreate != null) {
            btnCreate.setOnClickListener(v -> {
                String langName = nameInput.getText().trim();
                if (langName.isEmpty()) {
                    Toast.makeText(requireContext(), "Please enter a language name", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (this.selectedTracksForNewLanguage.isEmpty()) {
                    Toast.makeText(requireContext(), "Please choose at least one song to assign", Toast.LENGTH_SHORT).show();
                    return;
                }

                trackViewModel.updateTracksLanguage(this.selectedTracksForNewLanguage, langName);
                Toast.makeText(requireContext(), "Language created successfully!", Toast.LENGTH_SHORT).show();
                dialog.dismiss();
            });
        }

        dialog.show();
        Window.applyGlassToPanel(dialog, requireActivity().getWindow().getDecorView());
    }

    private void loadData() {
        this.trackViewModel.getFilteredTracks().observe(getViewLifecycleOwner(), tracks -> {
            if (tracks != null) {
                this.allTracks = tracks;
                groupTracksByLanguage();
                updateUI();
            }
        });
        this.trackViewModel.searchTracks("");
    }

    private void groupTracksByLanguage() {
        this.groupedTracks.clear();
        for (TrackEntity t : this.allTracks) {
            String lang = t.getLanguage();
            if (lang == null || lang.trim().isEmpty()) {
                lang = "Unknown";
            }
            this.groupedTracks.computeIfAbsent(lang.trim(), k -> new ArrayList<>()).add(t);
        }
    }

    private void updateUI() {
        List<Metadata> items = new ArrayList<>();
        int filteredCount = 0;
        for (Map.Entry<String, List<TrackEntity>> entry : this.groupedTracks.entrySet()) {
            String langName = entry.getKey();
            if (currentSearchQuery != null && !currentSearchQuery.isEmpty()) {
                if (!langName.toLowerCase().contains(currentSearchQuery.toLowerCase())) {
                    continue;
                }
            }
            filteredCount++;
            Metadata.Builder builder = new Metadata.Builder()
                .setTitle(langName)
                .setArtist(entry.getValue().size() + " songs")
                .setLanguage(languageCode(langName));
            items.add(builder.build());
        }

        if (this.tvTotalLanguages != null) {
            this.tvTotalLanguages.setText(filteredCount + " Languages");
        }

        if (this.languagesRecyclerView != null) {
            this.languagesRecyclerView.setMediaItems(items);
        }
    }

    /**
     * The two letter code of a language name, the way the player shows it.
     *
     * <p>Indonesian is the one that cannot be taken from the first two
     * letters, because those spell "in".
     */
    private static String languageCode(String language) {
        if (language == null) return "";
        final String name = language.trim();
        if (name.isEmpty()) return "";
        if (name.equalsIgnoreCase("Indonesian")) return "id";
        if (name.length() < 2) return name.toLowerCase(java.util.Locale.ROOT);
        return name.substring(0, 2).toLowerCase(java.util.Locale.ROOT);
    }

    public static class LanguageTracksBottomSheet extends BottomSheetDialogFragment {
        private String languageName;
        private List<TrackEntity> tracks;
        private MusicViewModel musicViewModel;
        private MusicManager musicManager;

        public static LanguageTracksBottomSheet newInstance(String language, List<TrackEntity> tracks) {
            LanguageTracksBottomSheet sheet = new LanguageTracksBottomSheet();
            sheet.languageName = language;
            sheet.tracks = tracks;
            return sheet;
        }

        @Override
        public void onCreate(@Nullable Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            setStyle(STYLE_NORMAL, R.style.CustomBottomSheetDialogTheme);
        }

        @Override
        public void onStart() {
            super.onStart();
            android.app.Dialog dialog = getDialog();
            if (dialog != null) {
                View bottomSheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
                if (bottomSheet != null) {
                    bottomSheet.setBackgroundResource(android.R.color.transparent);
                    bottomSheet.setElevation(0.0f);
                }
            }
        }

        @Nullable
        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
            return inflater.inflate(R.layout.dialog_language_tracks, container, false);
        }

        @Override
        public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
            super.onViewCreated(view, savedInstanceState);
            
            if (getDialog() != null && getDialog().getWindow() != null) {
                Window.applyGlassToPanel(getDialog().getWindow().getDecorView(), getActivity().getWindow().getDecorView());
            }

            this.musicManager = MusicManager.getInstance(requireContext());
            try {
                this.musicViewModel = new ViewModelProvider(requireActivity()).get(MusicViewModel.class);
            } catch (Exception e) {
                Log.e(TAG, "Error getting MusicViewModel in BottomSheet", e);
            }

            xime.ui.view.TextView tvLanguageTitle = view.findViewById(R.id.tvLanguageTitle);
            Button btnPlayAll = view.findViewById(R.id.btnPlayAll);
            OrbitLayout tracksRecyclerView = view.findViewById(R.id.tracksRecyclerView);

            if (tvLanguageTitle != null) {
                tvLanguageTitle.setText(languageName + " Songs");
            }

            if (btnPlayAll != null) {
                btnPlayAll.setOnClickListener(v -> {
                    if (tracks != null && !tracks.isEmpty()) {
                        if (musicViewModel != null && musicViewModel.isServiceBound()) {
                            musicViewModel.playTracks(tracks, 0, languageName, -1L);
                        } else {
                            musicManager.play(tracks, 0, languageName, -1L);
                        }
                        dismiss();
                    }
                });
            }

            if (tracksRecyclerView != null && tracks != null) {
                List<Metadata> metadataList = new ArrayList<>();
                for (TrackEntity t : tracks) {
                    Metadata converted = CoreZenith.getOrConvert(t);
                    if (converted != null) {
                        metadataList.add(converted);
                    }
                }
                tracksRecyclerView.setMediaItems(metadataList);
                tracksRecyclerView.setOnItemClickListener(new xime.media.ui.MediaOrbitAdapter.OnItemClickListener() {
                    @Override
                    public void onItemClick(Metadata metadata, int position) {
                        if (musicViewModel != null && musicViewModel.isServiceBound()) {
                            musicViewModel.playTracks(tracks, position, languageName, -1L);
                        } else {
                            musicManager.play(tracks, position, languageName, -1L);
                        }
                        dismiss();
                    }

                    @Override
                    public void onItemMoreClick(Metadata metadata, View view) {
                        showTrackOptions(metadata, view);
                    }
                });
            }
        }

        private void showTrackOptions(Metadata metadata, View anchor) {
            android.content.SharedPreferences prefs = requireContext().getSharedPreferences("theme_prefs", android.content.Context.MODE_PRIVATE);
            if (prefs.getBoolean("auto_detect_language", true)) {
                Toast.makeText(requireContext(), "Manual language assignment is disabled when Auto-detect is enabled", Toast.LENGTH_SHORT).show();
                return;
            }
            xime.ui.menu.BlurPopupMenu popup = new xime.ui.menu.BlurPopupMenu(requireContext(), anchor);
            popup.getMenu().add(0, 0, 0, "Change Language");
            popup.setOnMenuItemClickListener(item -> {
                if (item.getItemId() == 0) {
                    showEditLanguageDialog(metadata);
                }
                return true;
            });
            popup.show();
        }

        private void showEditLanguageDialog(Metadata metadata) {
            TrackEntity track = null;
            for (TrackEntity t : tracks) {
                String id = t.getPath() != null ? t.getPath() : t.getTitle();
                String metaId = metadata.getPath() != null ? metadata.getPath() : metadata.getTitle();
                if (java.util.Objects.equals(id, metaId)) {
                    track = t;
                    break;
                }
            }
            if (track == null) return;

            final TrackEntity finalTrack = track;
            View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_set_name, null);
            ViewGroup glass = (ViewGroup) ((ViewGroup) dialogView).getChildAt(0);
            ViewGroup content = (ViewGroup) glass.getChildAt(0);
            xime.ui.view.TextView titleView = (xime.ui.view.TextView) content.getChildAt(0);
            xime.ui.view.TextView messageView = (xime.ui.view.TextView) content.getChildAt(1);
            final TextField input = dialogView.findViewById(R.id.nameInput);
            View btnSave = dialogView.findViewById(R.id.btn_save);
            View btnCancel = dialogView.findViewById(R.id.btn_cancel);
            View btnSystem = dialogView.findViewById(R.id.btn_system);

            titleView.setText("Edit Language");
            messageView.setText("Enter a new language tag for \"" + metadata.getTitle() + "\"");
            input.setText(languageName.equals("Unknown") ? "" : languageName);
            btnSystem.setVisibility(View.GONE);

            final Dialog dialog = new Dialog(requireContext());
            dialog.setContentView(dialogView);
            dialog.setToken(getDialog().getWindow().getDecorView().getWindowToken());
            android.view.WindowManager.LayoutParams params = dialog.getLayoutParams2();
            params.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
            params.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

            btnSave.setOnClickListener(v -> {
                String newLangName = input.getText().trim();
                String updatedLang = newLangName.isEmpty() ? "" : newLangName;
                
                try {
                    TrackViewModel parentViewModel = new ViewModelProvider(requireActivity()).get(TrackViewModel.class);
                    parentViewModel.updateTrackLanguage(finalTrack, updatedLang);
                    Toast.makeText(requireContext(), "Language updated successfully!", Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    Log.e("LanguageFragment", "Error updating track language", e);
                }
                dialog.dismiss();
                dismiss();
            });
            btnCancel.setOnClickListener(v -> dialog.dismiss());

            dialog.show();
            Window.applyGlassToPanel(dialog, getActivity().getWindow().getDecorView());
        }
    }

    public static class TrackSelectorBottomSheet extends BottomSheetDialogFragment {
        public interface OnTracksSelectedListener {
            void onTracksSelected(List<TrackEntity> tracks);
        }

        private List<TrackEntity> tracks;
        private OnTracksSelectedListener listener;

        public static TrackSelectorBottomSheet newInstance(List<TrackEntity> tracks, OnTracksSelectedListener listener) {
            TrackSelectorBottomSheet sheet = new TrackSelectorBottomSheet();
            sheet.tracks = tracks;
            sheet.listener = listener;
            return sheet;
        }

        @Override
        public void onCreate(@Nullable Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            setStyle(STYLE_NORMAL, R.style.CustomBottomSheetDialogTheme);
        }

        @Override
        public void onStart() {
            super.onStart();
            android.app.Dialog dialog = getDialog();
            if (dialog != null) {
                View bottomSheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
                if (bottomSheet != null) {
                    bottomSheet.setBackgroundResource(android.R.color.transparent);
                    bottomSheet.setElevation(0.0f);
                }
            }
        }

        @Nullable
        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
            return inflater.inflate(R.layout.bottom_sheet_track_selector, container, false);
        }

        @Override
        public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
            super.onViewCreated(view, savedInstanceState);
            
            if (getDialog() != null && getDialog().getWindow() != null) {
                Window.applyGlassToPanel(getDialog().getWindow().getDecorView(), getActivity().getWindow().getDecorView());
            }

            Button btnSelectAll = view.findViewById(R.id.btnSelectAll);
            Button btnDone = view.findViewById(R.id.btnDone);
            OrbitLayout recyclerViewTracks = view.findViewById(R.id.recyclerViewTracks);

            if (recyclerViewTracks != null && tracks != null) {
                List<Metadata> metadataList = new ArrayList<>();
                for (TrackEntity t : tracks) {
                    metadataList.add(CoreZenith.getOrConvert(t));
                }
                recyclerViewTracks.setMediaItems(metadataList);
                recyclerViewTracks.setSelectionMode(true);
            }

            if (btnSelectAll != null) {
                btnSelectAll.setOnClickListener(v -> {
                    if (recyclerViewTracks != null) {
                        recyclerViewTracks.selectAll();
                    }
                });
            }

            if (btnDone != null) {
                btnDone.setOnClickListener(v -> {
                    if (recyclerViewTracks == null) return;
                    java.util.Set<String> selectedPaths = recyclerViewTracks.getSelectedIds();
                    List<TrackEntity> selected = new ArrayList<>();
                    for (TrackEntity t : tracks) {
                        if (selectedPaths.contains(t.getPath())) {
                            selected.add(t);
                        }
                    }
                    if (listener != null) {
                        listener.onTracksSelected(selected);
                    }
                    dismiss();
                });
            }
        }
    }
}
