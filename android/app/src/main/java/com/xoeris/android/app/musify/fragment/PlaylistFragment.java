package com.xoeris.android.app.musify.fragment;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.chip.ChipGroup;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.utils.ActivityMorph;
import com.xoeris.android.app.musify.adapter.PlaylistListAdapter;
import com.xoeris.android.app.musify.dialog.PlaylistImporterBottomSheetDialog;
import com.xoeris.android.app.musify.activity.MainActivity;
import com.xoeris.android.app.musify.activity.PlaylistActivity;
import com.xoeris.android.app.musify.utils.SelectionHeader;
import com.xoeris.android.app.musify.viewmodel.PlaylistViewModel;
import com.xoeris.android.app.musify.viewmodel.TrackViewModel;
import com.xoeris.android.app.musify.dialog.PlaylistImageCoverImporterBottomSheetDialog;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

import xime.media.entity.PlaylistEntity;
import xime.media.entity.PlaylistWithArt;
import xime.media.ui.OrbitLayout;
import xime.ui.common.Chip;
import xime.ui.menu.FloatingMenu;
import xime.ui.fragment.Fragment;
import xime.ui.bar.SearchBar;
import xime.ui.common.Button;
import xime.ui.dialog.Dialog;
import xime.ui.menu.SubHeaderMenu;
import xime.ui.common.TextField;
import xime.ui.utils.Window;

/* PlaylistFragment restoration. */
public class PlaylistFragment extends Fragment implements PlaylistListAdapter.OnPlaylistClickListener, SelectionBackHandler, SelectionActionHandler {
    private static final String PREFS_NAME = "theme_prefs";
    private static final String KEY_AUTO_DETECT_LANGUAGE = "auto_detect_language";
    
    private View emptyView;
    private PlaylistListAdapter playlistAdapter;
    private PlaylistViewModel playlistViewModel;
    private TrackViewModel trackViewModel;
    private OrbitLayout recyclerView;
    private xime.ui.view.TextView textBackgroundPath;
    private String selectedBackgroundImageUri = null;
    private List<PlaylistWithArt> allPlaylists = new ArrayList<>();
    private String currentSearchQuery = "";
    private String currentLanguageFilter = "All";
    private android.content.SharedPreferences.OnSharedPreferenceChangeListener prefsListener;
    /** Ties the multi selection of the list to the header. */
    private SelectionHeader selectionHeader;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_playlist, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        this.recyclerView = view.findViewById(R.id.recyclerViewPlaylists);
        this.emptyView = view.findViewById(R.id.emptyView);
        this.trackViewModel = new ViewModelProvider(requireActivity()).get(TrackViewModel.class);
        setupRecyclerView();
        setupViewModel();
        setupFab();
    }

    private void setupRecyclerView() {
        this.playlistAdapter = new PlaylistListAdapter(this);

        // Long pressing a playlist starts the selection. The header then says
        // how many are picked, the back button puts the list back, and the
        // bar at the bottom carries the actions for the picked playlists.
        this.selectionHeader = new SelectionHeader(
                ((MainActivity) requireActivity()).getHeaderAction(),
                this.playlistAdapter.getSelection(), "Playlists")
                .withFooter(((MainActivity) requireActivity()).getBottomNavigation(),
                        R.menu.bottom_navigation_menu, R.menu.selection_playlists_menu);

        // Use item_playlist_header which contains search and actions, similar to Library
        View headerView = LayoutInflater.from(requireContext()).inflate(R.layout.item_playlist_header, this.recyclerView, false);
        View footerSpacer = LayoutInflater.from(requireContext()).inflate(R.layout.item_track_selection_footer, this.recyclerView, false);

        // Ensure emptyView stays in its original parent (SineReflectFoundation) as an overlay
        // and is not part of the scrolling content to avoid extra gaps
        if (this.emptyView != null && this.emptyView.getParent() != null) {
            // Keep it where it is in XML
        }

        // The list owns the header, the footer and the scroll handling, the
        // same way the library screen does it. Setting the adapter straight
        // on the recycler replaced the whole adapter chain and left the list
        // without the smooth scroll handling.
        this.recyclerView.setContentAdapter(this.playlistAdapter);
        this.recyclerView.setHeaderView(headerView);
        this.recyclerView.setFooterView(footerSpacer);

        SearchBar searchControl = setupHeader(headerView);
    }

    private SearchBar setupHeader(View headerView) {
        SubHeaderMenu mha = (SubHeaderMenu) headerView;
        mha.setTopSpacer(dpToPx(100));
        if (getActivity() instanceof MainActivity) {
            mha.setToolbarHeight(((MainActivity) getActivity()).getHeaderAction().getCollapsedHeight());
        }

        SearchBar searchControl = mha.getSearchControl();
        if (searchControl != null) {
            searchControl.setOnSearchListener(new SearchBar.OnSearchListener() {
                @Override
                public void onSearchChanged(String text) {
                    currentSearchQuery = text;
                    applyFilter();
                }

                @Override
                public void onSearchCleared() {
                    currentSearchQuery = "";
                    applyFilter();
                }
            });

            int[] radialIcons = new int[]{R.drawable.ic_add, R.drawable.ic_file_download, R.drawable.ic_file_upload};
            FloatingMenu.OnLayerSelectedListener listener = layer -> {
                if (layer == 0) showCreatePlaylistDialog();
                else if (layer == 1) exportAllPlaylists();
                else if (layer == 2) importPlaylist();
            };

            mha.setupFloatingLogic(R.drawable.ic_playlist_music, radialIcons, 0, listener);

            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).onFragmentAttached("Playlists", this.recyclerView, searchControl, R.drawable.ic_playlist_music, radialIcons, listener);
            }
        }

        ChipGroup langGroup = new ChipGroup(requireContext());
        langGroup.setId(R.id.languageFilterChipGroup);
        langGroup.setSingleLine(true);
        langGroup.setSelectionRequired(true);
        langGroup.setSingleSelection(true);
        addChip(langGroup, R.id.chipLangAll, "All", true);
        mha.addChipGroup(langGroup);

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
                    // Update chip styles
                    for (int i = 0; i < group.getChildCount(); i++) {
                        View child = group.getChildAt(i);
                        if (child instanceof Chip) updateChipStyle((Chip) child);
                    }
                    applyFilter();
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

        Button btnPlayAll = new Button(requireContext());
        btnPlayAll.setId(R.id.btnPlayAll);
        btnPlayAll.setText("Play All");
        btnPlayAll.setIconResource(R.drawable.ic_play);
        mha.addActionView(btnPlayAll);

        if (btnPlayAll != null) btnPlayAll.setOnClickListener(v -> {
            if (this.playlistAdapter.getItemCount() > 0) {
                // Play all logic
            }
        });

        Button btnShuffle = new Button(requireContext());
        btnShuffle.setId(R.id.btnShuffle);
        btnShuffle.setText("Shuffle");
        btnShuffle.setIconResource(R.drawable.ic_shuffle);
        mha.addActionView(btnShuffle);

        mha.addFlexibleSpacer();

        xime.ui.view.TextView trackCountText = new xime.ui.view.TextView(requireContext());
        trackCountText.setId(R.id.trackCountText);
        trackCountText.setText("0 tracks");
        trackCountText.setAlpha(0.7f);
        mha.addActionView(trackCountText);

        return searchControl;
    }

    /**
     * The actions for the picked playlists.
     *
     * <p>They sit in the bar at the bottom while the list is picking
     * playlists, and the bar goes back to the navigation afterwards.
     */
    @Override
    public boolean onSelectionAction(int itemId) {
        if (itemId == R.id.action_selection_delete) {
            deletePickedPlaylists();
            return true;
        }
        if (itemId == R.id.action_selection_edit) {
            final PlaylistEntity playlist = firstPickedPlaylist();
            if (playlist != null) onPlaylistEdit(playlist);
            return true;
        }
        if (itemId == R.id.action_selection_share) {
            final PlaylistEntity playlist = firstPickedPlaylist();
            if (playlist != null) onPlaylistShare(playlist);
            return true;
        }
        return false;
    }

    /** The first playlist that is picked, if there is one. */
    private PlaylistEntity firstPickedPlaylist() {
        if (this.playlistAdapter == null) return null;
        final java.util.Set<String> picked = this.playlistAdapter.getSelection().getSelectedIds();
        if (picked.isEmpty()) return null;
        for (PlaylistWithArt pArt : this.allPlaylists) {
            if (picked.contains(String.valueOf(pArt.getPlaylist().getId()))) {
                return pArt.getPlaylist();
            }
        }
        return null;
    }

    /** Deletes the picked playlists, after asking. */
    private void deletePickedPlaylists() {
        if (this.playlistAdapter == null) return;
        final java.util.Set<String> picked = this.playlistAdapter.getSelection().getSelectedIds();
        if (picked.isEmpty()) return;

        final java.util.List<PlaylistEntity> doomed = new java.util.ArrayList<>();
        for (PlaylistWithArt pArt : this.allPlaylists) {
            if (picked.contains(String.valueOf(pArt.getPlaylist().getId()))) {
                doomed.add(pArt.getPlaylist());
            }
        }
        if (doomed.isEmpty()) return;

        xime.ui.dialog.BlurPopup.show(new android.app.AlertDialog.Builder(requireContext())
                .setTitle("Delete " + doomed.size() + (doomed.size() == 1 ? " playlist" : " playlists"))
                .setMessage("Are you sure you want to delete them?")
                .setPositiveButton("Delete", (d, w) -> {
                    for (PlaylistEntity playlist : doomed) {
                        this.playlistViewModel.deletePlaylist(playlist);
                    }
                    this.playlistAdapter.getSelection().stop();
                })
                .setNegativeButton("Cancel", null)
                .create());
    }

    @Override
    public boolean onBackForSelection() {
        return this.selectionHeader != null && this.selectionHeader.leave();
    }

    private void addChip(ChipGroup group, int id, String text, boolean checked) {
        Chip chip = new Chip(requireContext());
        chip.setId(id);
        chip.setText(text);
        chip.setCheckable(true);
        chip.setChecked(checked);
        group.addView(chip);
        updateChipStyle(chip);
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    private void updateChipStyle(Chip chip) {
        if (chip == null) return;
        chip.setChipBackgroundColorResource(R.color.chip_background_color);
        chip.setTextColor(androidx.core.content.ContextCompat.getColorStateList(requireContext(), R.color.chip_text_color));
        chip.setChipIconTintResource(android.R.color.black);
        chip.setChipStrokeWidth(chip.isChecked() ? 0 : getResources().getDisplayMetrics().density);
        chip.setChipStrokeColorResource(R.color.musify_text_secondary);
    }

    private void applyFilter() {
        List<PlaylistWithArt> filtered = new ArrayList<>();
        String query = currentSearchQuery.toLowerCase();
        for (PlaylistWithArt pArt : allPlaylists) {
            PlaylistEntity p = pArt.getPlaylist();
            boolean matchesSearch = query.isEmpty() || p.getName().toLowerCase().contains(query) || (p.getDescription() != null && p.getDescription().toLowerCase().contains(query));
            boolean matchesLang = currentLanguageFilter.equals("All") || currentLanguageFilter.equals(p.getLanguage());
            if (matchesSearch && matchesLang) {
                filtered.add(pArt);
            }
        }
        this.playlistAdapter.setPlaylists(filtered);
        updateEmptyState(filtered.isEmpty());
    }

    private void setupViewModel() {
        this.playlistViewModel = new ViewModelProvider(requireActivity()).get(PlaylistViewModel.class);
        this.playlistViewModel.getAllPlaylistsWithArt().observe(getViewLifecycleOwner(), playlists -> {
            if (playlists != null) {
                this.allPlaylists = playlists;
                applyFilter();
            }
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (prefsListener != null && getContext() != null) {
            requireContext().getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
                .unregisterOnSharedPreferenceChangeListener(prefsListener);
        }
        this.recyclerView = null;
        this.emptyView = null;
    }

    private void setupFab() {
        if (getActivity() instanceof MainActivity) {
            View fab = ((MainActivity) getActivity()).getFab();
            if (fab != null) fab.setVisibility(View.GONE);
        }
    }

    private void updateEmptyState(boolean isEmpty) {
        if (this.emptyView != null)
            this.emptyView.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        if (this.recyclerView != null) this.recyclerView.setVisibility(View.VISIBLE);
    }

    private void showCreatePlaylistDialog() {
        if (getContext() == null || getActivity() == null) return;
        this.selectedBackgroundImageUri = null;
        View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.dialog_create_playlist, this.recyclerView, false);
        final TextField nameInput = dialogView.findViewById(R.id.playlistNameInput);
        final TextField descInput = dialogView.findViewById(R.id.playlistDescriptionInput);
        final TextField langInput = dialogView.findViewById(R.id.playlistLanguageInput);
        if (langInput != null) {
            langInput.setText("English");
        }
        boolean autoDetectCreate = requireContext().getSharedPreferences("theme_prefs", android.content.Context.MODE_PRIVATE).getBoolean("auto_detect_language", true);
        if (langInput != null) {
            langInput.setEnabled(!autoDetectCreate);
            if (autoDetectCreate) langInput.setHint("Auto-detected");
        }

        View btnSelectBackground = dialogView.findViewById(R.id.btn_select_background);
        View btnRemoveBackground = dialogView.findViewById(R.id.btn_remove_background);
        this.textBackgroundPath = dialogView.findViewById(R.id.text_background_path);
        View btnCreate = dialogView.findViewById(R.id.btn_create);
        View btnCancel = dialogView.findViewById(R.id.btn_cancel);

        final Dialog dialog = new Dialog(requireContext());
        dialog.setContentView(dialogView);
        dialog.setToken(getActivity().getWindow().getDecorView().getWindowToken());

        btnSelectBackground.setOnClickListener(v -> {
            PlaylistImageCoverImporterBottomSheetDialog.newInstance(file -> {
                selectedBackgroundImageUri = Uri.fromFile(file).toString();
                if (textBackgroundPath != null) {
                    textBackgroundPath.setText(selectedBackgroundImageUri);
                    textBackgroundPath.setVisibility(View.VISIBLE);
                }
                if (btnRemoveBackground != null) btnRemoveBackground.setVisibility(View.VISIBLE);
            }).show(getParentFragmentManager(), "ImageCoverPicker");
        });
        if (btnRemoveBackground != null) {
            btnRemoveBackground.setOnClickListener(v -> {
                selectedBackgroundImageUri = null;
                if (textBackgroundPath != null) {
                    textBackgroundPath.setText("No image selected");
                    textBackgroundPath.setVisibility(View.GONE);
                }
                btnRemoveBackground.setVisibility(View.GONE);
            });
        }
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnCreate.setOnClickListener(v -> {
            String name = nameInput.getText().trim();
            String desc = descInput.getText().trim();
            String lang = langInput != null && !langInput.getText().trim().isEmpty() ? langInput.getText().trim() : "English";
            if (!name.isEmpty()) {
                createAndOpenPlaylist(name, desc, lang, this.selectedBackgroundImageUri);
                dialog.dismiss();
            } else {
                Toast.makeText(requireContext(), "Please enter a playlist name", Toast.LENGTH_SHORT).show();
            }
        });
        dialog.show();
        Window.applyGlassToPanel(dialog, getActivity().getWindow().getDecorView());
    }

    private void createAndOpenPlaylist(final String name, String description, String language, String bgUri) {
        PlaylistEntity playlist = new PlaylistEntity(name, description, language);
        boolean autoDetect = requireContext().getSharedPreferences("theme_prefs", android.content.Context.MODE_PRIVATE).getBoolean("auto_detect_language", true);
        if (!autoDetect) com.xoeris.android.app.musify.utils.LanguageHelper.saveLanguage(requireContext(), language);
        playlist.setBackgroundImageUri(bgUri);
        this.playlistViewModel.insertPlaylist(playlist);
    }

    @Override
    public void onPlaylistClick(PlaylistEntity playlist, int position, View titleView, View artView, View cardView) {
        Intent intent = new Intent(requireContext(), PlaylistActivity.class);
        intent.putExtra("playlist_id", playlist.getId());
        intent.putExtra("playlist_name", playlist.getName());
        // The name, the artwork and the card of the row grow into the screen that opens.
        ActivityMorph.open(requireActivity(), titleView, artView, cardView, intent);
    }

    @Override
    public void onPlaylistEdit(PlaylistEntity playlist) {
        if (getContext() == null || getActivity() == null) return;
        this.selectedBackgroundImageUri = playlist.getBackgroundImageUri();
        View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.dialog_create_playlist, this.recyclerView, false);
        xime.ui.view.TextView dialogTitle = dialogView.findViewById(R.id.dialogTitle);
        if (dialogTitle != null) dialogTitle.setText("Edit Playlist");
        final TextField nameInput = dialogView.findViewById(R.id.playlistNameInput);
        nameInput.setText(playlist.getName());
        final TextField descInput = dialogView.findViewById(R.id.playlistDescriptionInput);
        if (playlist.getDescription() != null) descInput.setText(playlist.getDescription());
        final TextField langInput = dialogView.findViewById(R.id.playlistLanguageInput);
        if (langInput != null && playlist.getLanguage() != null) {
            langInput.setText(playlist.getLanguage());
        }
        boolean autoDetectEdit = requireContext().getSharedPreferences("theme_prefs", android.content.Context.MODE_PRIVATE).getBoolean("auto_detect_language", true);
        if (langInput != null) {
            langInput.setEnabled(!autoDetectEdit);
            if (autoDetectEdit) langInput.setHint("Auto-detected");
        }

        View btnSelectBackground = dialogView.findViewById(R.id.btn_select_background);
        View btnRemoveBackground = dialogView.findViewById(R.id.btn_remove_background);
        this.textBackgroundPath = dialogView.findViewById(R.id.text_background_path);
        if (this.selectedBackgroundImageUri != null && this.textBackgroundPath != null) {
            this.textBackgroundPath.setText(this.selectedBackgroundImageUri);
            this.textBackgroundPath.setVisibility(View.VISIBLE);
            if (btnRemoveBackground != null) btnRemoveBackground.setVisibility(View.VISIBLE);
        }
        View btnCreate = dialogView.findViewById(R.id.btn_create);
        if (btnCreate instanceof xime.ui.view.TextView) ((xime.ui.view.TextView) btnCreate).setText("SAVE");
        View btnCancel = dialogView.findViewById(R.id.btn_cancel);

        final Dialog dialog = new Dialog(requireContext());
        dialog.setContentView(dialogView);
        dialog.setToken(getActivity().getWindow().getDecorView().getWindowToken());
        android.view.WindowManager.LayoutParams params = dialog.getLayoutParams2();
        if (params != null) {
            params.softInputMode = android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        }

        btnSelectBackground.setOnClickListener(v -> {
            PlaylistImageCoverImporterBottomSheetDialog.newInstance(file -> {
                selectedBackgroundImageUri = Uri.fromFile(file).toString();
                if (textBackgroundPath != null) {
                    textBackgroundPath.setText(selectedBackgroundImageUri);
                    textBackgroundPath.setVisibility(View.VISIBLE);
                }
                if (btnRemoveBackground != null) btnRemoveBackground.setVisibility(View.VISIBLE);
            }).show(getParentFragmentManager(), "ImageCoverPicker");
        });
        if (btnRemoveBackground != null) {
            btnRemoveBackground.setOnClickListener(v -> {
                selectedBackgroundImageUri = null;
                if (textBackgroundPath != null) {
                    textBackgroundPath.setText("No image selected");
                    textBackgroundPath.setVisibility(View.GONE);
                }
                btnRemoveBackground.setVisibility(View.GONE);
            });
        }
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnCreate.setOnClickListener(v -> {
            String name = nameInput.getText().trim();
            String desc = descInput.getText().trim();
            String lang = langInput != null && !langInput.getText().trim().isEmpty() ? langInput.getText().trim() : "English";
            if (!name.isEmpty()) {
                playlist.setName(name);
                playlist.setDescription(desc);
                playlist.setLanguage(lang);
                playlist.setBackgroundImageUri(this.selectedBackgroundImageUri);
                this.playlistViewModel.updatePlaylist(playlist);
                dialog.dismiss();
            } else {
                Toast.makeText(requireContext(), "Please enter a playlist name", Toast.LENGTH_SHORT).show();
            }
        });
        dialog.show();
        Window.applyGlassToPanel(dialog, getActivity().getWindow().getDecorView());
    }

    @Override
    public void onPlaylistDelete(PlaylistEntity playlist) {
        xime.ui.dialog.BlurPopup.show(new android.app.AlertDialog.Builder(requireContext())
                .setTitle("Delete Playlist")
                .setMessage("Are you sure you want to delete '" + playlist.getName() + "'?")
                .setPositiveButton("Delete", (d, w) -> this.playlistViewModel.deletePlaylist(playlist))
                .setNegativeButton("Cancel", null)
                .create());
    }

    @Override
    public void onPlaylistShare(PlaylistEntity playlist) {
        xime.ui.menu.BlurPopupMenu popup = new xime.ui.menu.BlurPopupMenu(requireContext(), recyclerView);
        popup.getMenu().add(0, 0, 0, "Share as Text");
        popup.getMenu().add(0, 1, 1, "Share as .xmpx File");
        
        popup.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 0) {
                shareAsText(playlist);
            } else if (item.getItemId() == 1) {
                shareAsFile(playlist);
            }
            return true;
        });
        popup.show();
    }

    private void shareAsText(PlaylistEntity playlist) {
        Intent sendIntent = new Intent();
        sendIntent.setAction(Intent.ACTION_SEND);
        sendIntent.putExtra(Intent.EXTRA_TEXT, "Check out my playlist: " + playlist.getName() + "\n" + (playlist.getDescription() != null ? playlist.getDescription() : ""));
        sendIntent.setType("text/plain");
        Intent shareIntent = Intent.createChooser(sendIntent, null);
        startActivity(shareIntent);
    }

    private void shareAsFile(PlaylistEntity playlist) {
        xime.system.optimization.zenith.BackgroundZenith.execute(() -> {
            List<xime.media.entity.TrackEntity> tracks = xime.media.database.MusicDatabase.getDatabase(requireContext())
                    .playlistDao().getTracksInPlaylistSync(playlist.getId());
            xime.system.optimization.zenith.BackgroundZenith.runOnUiThread(() -> {
                com.xoeris.android.app.musify.utils.PlaylistExporter.exportPlaylist(requireContext(), playlist, tracks);
            });
        });
    }

    public void importPlaylist() {
        PlaylistImporterBottomSheetDialog.newInstance(file -> {
            importPlaylistFromUri(Uri.fromFile(file));
        }).show(getParentFragmentManager(), "PlaylistImporter");
    }

    private void importPlaylistFromUri(Uri uri) {
        if (getContext() == null) return;
        com.xoeris.android.app.musify.utils.AsyncPlaylistImporter.importPlaylistAsync(getContext(), uri).thenAccept(result -> {
            if (getActivity() == null) return;
            getActivity().runOnUiThread(() -> {
                if (result.success)
                    Toast.makeText(getContext(), "Imported playlist '" + result.playlistName + "' with " + result.tracksImported + " tracks", Toast.LENGTH_LONG).show();
                else Toast.makeText(getContext(), "Import failed: " + result.message, Toast.LENGTH_LONG).show();
            });
        }).exceptionally(th -> {
            if (getActivity() == null) return null;
            getActivity().runOnUiThread(() -> Toast.makeText(getContext(), "Import failed: " + th.getMessage(), Toast.LENGTH_LONG).show());
            return null;
        });
    }

    private void exportAllPlaylists() {
        if (allPlaylists == null || allPlaylists.isEmpty()) {
            Toast.makeText(requireContext(), "No playlists to export", Toast.LENGTH_SHORT).show();
            return;
        }

        xime.system.optimization.zenith.BackgroundZenith.execute(() -> {
            List<com.xoeris.android.app.musify.utils.PlaylistExporter.PlaylistExportData> exportDataList = new ArrayList<>();
            xime.media.database.MusicDatabase db = xime.media.database.MusicDatabase.getDatabase(requireContext());
            
            for (PlaylistWithArt pWithArt : allPlaylists) {
                PlaylistEntity p = pWithArt.getPlaylist();
                List<xime.media.entity.TrackEntity> tracks = db.playlistDao().getTracksInPlaylistSync(p.getId());
                exportDataList.add(com.xoeris.android.app.musify.utils.PlaylistExporter.createExportData(p, tracks));
            }

            xime.system.optimization.zenith.BackgroundZenith.runOnUiThread(() -> {
                com.xoeris.android.app.musify.utils.PlaylistExporter.exportAllPlaylists(requireContext(), exportDataList);
            });
        });
    }

    private void updateLanguageChips(ChipGroup langGroup) {
        if (!isAdded()) return;
        boolean autoDetect = requireContext()
                .getSharedPreferences(PREFS_NAME, android.content.Context.MODE_PRIVATE)
                .getBoolean(KEY_AUTO_DETECT_LANGUAGE, true);

        if (autoDetect) {
            this.trackViewModel.getDistinctLanguages().removeObservers(getViewLifecycleOwner());
            this.trackViewModel.getDistinctLanguages().observe(getViewLifecycleOwner(), langs -> {
                populateLangChips(langGroup, langs != null ? langs : new ArrayList<>());
            });
        } else {
            this.trackViewModel.getDistinctLanguages().removeObservers(getViewLifecycleOwner());
            java.util.List<String> savedLangs = new ArrayList<>(
                    com.xoeris.android.app.musify.utils.LanguageHelper.getLanguages(requireContext()));
            java.util.Collections.sort(savedLangs);
            populateLangChips(langGroup, savedLangs);
        }
    }

    private void populateLangChips(ChipGroup langGroup, java.util.List<String> languages) {
        if (langGroup == null || getContext() == null) return;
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


