package com.xoeris.android.app.musify.activity;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.utils.ActivityMorph;
import com.xoeris.android.app.musify.adapter.PlaylistListAdapter;
import com.xoeris.android.app.musify.utils.SelectionHeader;
import com.xoeris.android.app.musify.databinding.ActivityPlaylistListBinding;
import com.xoeris.android.app.musify.dialog.PlaylistImageCoverImporterBottomSheetDialog;
import com.xoeris.android.app.musify.dialog.PlaylistImporterBottomSheetDialog;
import com.xoeris.android.app.musify.utils.AsyncPlaylistImporter;
import com.xoeris.android.app.musify.viewmodel.PlaylistViewModel;

import java.util.ArrayList;
import java.util.List;

import xime.media.entity.PlaylistEntity;
import xime.media.entity.TrackEntity;
import xime.system.optimization.zenith.BackgroundZenith;
import xime.media.entity.PlaylistWithArt;
import xime.media.ui.OrbitLayout;
import xime.ui.dialog.Dialog;
import xime.ui.common.FloatingButton;
import xime.ui.common.TextField;
import xime.ui.utils.Window;
import xime.haptic.HapticSoundEffect;

/* PlaylistListActivity restoration. */
public class PlaylistListActivity extends BaseActivity implements PlaylistListAdapter.OnPlaylistClickListener, xime.media.ui.PlayerActivityLifecycleCallbacks.PlayerHost {
    private ActivityPlaylistListBinding binding;
    private PlaylistListAdapter playlistAdapter;
    private PlaylistViewModel playlistViewModel;
    private FloatingButton fabCreatePlaylist;
    private View nestedScrollView;
    private String selectedBackgroundImageUri = null;
    private xime.ui.view.TextView textBackgroundPath;
    private HapticSoundEffect soundEffectHaptic;
    private OrbitLayout recyclerView;
    /** Ties the multi selection of the list to the header. */
    private SelectionHeader selectionHeader;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityPlaylistListBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        this.recyclerView = binding.recyclerViewPlaylists;
        this.fabCreatePlaylist = binding.fabCreatePlaylist;
        this.nestedScrollView = binding.nestedScrollView;
        this.soundEffectHaptic = new HapticSoundEffect(this);
        this.soundEffectHaptic.attachTo(this.recyclerView);

        setupHeader();
        setupRecyclerView();
        setupFooter();
        setupViewModel();
        setupFab();
    }

    private void setupHeader() {
        if (binding.headerAction != null) {
            binding.headerAction.findViewById(R.id.backButton).setOnClickListener(v -> {
                // The back button leaves the selection first, and the screen
                // after that.
                if (leaveOwnSelection()) return;
                finish();
            });
            binding.headerAction.findViewById(R.id.importButton).setOnClickListener(v -> importPlaylist());
        }
    }

    /**
     * The bar at the bottom. It carries the trash bin, and the actions for
     * the picked playlists while the list is picking them.
     */
    private void setupFooter() {
        if (binding.playlistListFooter == null) return;
        com.xoeris.android.app.musify.utils.FloatingActionBar.useAsMainNavigation(
                this, this.binding.playlistListFooter, R.id.nav_playlists);
        this.selectionHeader.withScreenActions(item -> {
            final int id = item.getItemId();
            if (id == R.id.action_trash_bin) {
                startActivity(new Intent(this, TrashBinActivity.class));
                return true;
            }
            if (id == R.id.action_selection_delete) {
                deletePickedPlaylists();
                return true;
            }
            if (id == R.id.action_selection_edit) {
                final PlaylistEntity playlist = firstPickedPlaylist();
                if (playlist != null) onPlaylistEdit(playlist);
                return true;
            }
            if (id == R.id.action_selection_share) {
                final PlaylistEntity playlist = firstPickedPlaylist();
                if (playlist != null) onPlaylistShare(playlist);
                return true;
            }
            return false;
        });
    }

    /** The first playlist that is picked, if there is one. */
    private PlaylistEntity firstPickedPlaylist() {
        if (this.playlistAdapter == null) return null;
        final java.util.Set<String> picked = this.playlistAdapter.getSelection().getSelectedIds();
        if (picked.isEmpty()) return null;
        final List<PlaylistWithArt> all = this.playlistAdapter.getPlaylists();
        for (PlaylistWithArt pArt : all) {
            if (picked.contains(String.valueOf(pArt.getPlaylist().getId()))) {
                return pArt.getPlaylist();
            }
        }
        return null;
    }

    /** Deletes the picked playlists, after asking. */
    private void deletePickedPlaylists() {
        final PlaylistEntity first = firstPickedPlaylist();
        if (first == null) return;
        final java.util.Set<String> picked = this.playlistAdapter.getSelection().getSelectedIds();
        final List<PlaylistEntity> doomed = new ArrayList<>();
        for (PlaylistWithArt pArt : this.playlistAdapter.getPlaylists()) {
            if (picked.contains(String.valueOf(pArt.getPlaylist().getId()))) {
                doomed.add(pArt.getPlaylist());
            }
        }
        if (doomed.isEmpty()) return;
        xime.ui.dialog.BlurPopup.show(new android.app.AlertDialog.Builder(this)
                .setTitle(doomed.size() == 1
                        ? "Delete playlist" : "Delete " + doomed.size() + " playlists")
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
    protected boolean leaveOwnSelection() {
        return this.selectionHeader != null && this.selectionHeader.leave();
    }

    private void setupRecyclerView() {
        this.playlistAdapter = new PlaylistListAdapter(this);
        this.recyclerView.setLayoutManager(new LinearLayoutManager(this));
        this.recyclerView.setAdapter(this.playlistAdapter);

        // Long pressing a playlist starts the selection. The header then says
        // how many are picked, the back button puts the list back, and the
        // bar at the bottom carries the actions for the picked playlists.
        this.selectionHeader = new SelectionHeader(binding.headerAction,
                this.playlistAdapter.getSelection(), "Playlists")
                .withFooter(binding.playlistListFooter,
                        R.menu.playlist_list_footer_menu, R.menu.selection_playlists_menu);
    }

    private void setupViewModel() {
        this.playlistViewModel = new ViewModelProvider(this).get(PlaylistViewModel.class);
        this.playlistViewModel.getAllPlaylistsWithArt().observe(this, playlists -> {
            if (playlists != null) {
                this.playlistAdapter.setPlaylists(playlists);
                binding.emptyView.setVisibility(playlists.isEmpty() ? View.VISIBLE : View.GONE);
            }
        });
    }

    private void setupFab() {
        if (this.fabCreatePlaylist != null) {
            this.fabCreatePlaylist.setOnClickListener(v -> showCreatePlaylistDialog());
        }
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            int totalReservedHeight = com.xoeris.android.app.musify.utils.GlobalMiniPlayerManager.getTotalReservedHeight(this);
            int defaultMargin = (int) (getResources().getDisplayMetrics().density * 16.0f);
            int targetOffset = totalReservedHeight + defaultMargin;
            if (this.fabCreatePlaylist != null) {
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) this.fabCreatePlaylist.getLayoutParams();
                if (lp != null && lp.bottomMargin != targetOffset) {
                    lp.bottomMargin = targetOffset;
                    this.fabCreatePlaylist.setLayoutParams(lp);
                    this.fabCreatePlaylist.setElevation(dpToPx(16));
                }
            }
            if (nestedScrollView instanceof ViewGroup && ((ViewGroup) nestedScrollView).getChildCount() > 0) {
                View content = ((ViewGroup) nestedScrollView).getChildAt(0);
                if (content.getPaddingBottom() != targetOffset)
                    content.setPadding(content.getPaddingLeft(), content.getPaddingTop(), content.getPaddingRight(), targetOffset);
            }
        });
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    private void showCreatePlaylistDialog() {
        this.selectedBackgroundImageUri = null;
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_create_playlist, this.recyclerView, false);
        final TextField nameInput = dialogView.findViewById(R.id.playlistNameInput);
        final TextField descInput = dialogView.findViewById(R.id.playlistDescriptionInput);
        final TextField langInput = dialogView.findViewById(R.id.playlistLanguageInput);
        if (langInput != null) {
            langInput.setText("English");
        }
        this.textBackgroundPath = dialogView.findViewById(R.id.text_background_path);
        View btnRemoveBackground = dialogView.findViewById(R.id.btn_remove_background);

        final Dialog dialog = new Dialog(this);
        dialog.setContentView(dialogView);
        dialog.setToken(getWindow().getDecorView().getWindowToken());
        android.view.WindowManager.LayoutParams params = dialog.getLayoutParams2();
        params.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

        dialogView.findViewById(R.id.btn_select_background).setOnClickListener(v -> {
            PlaylistImageCoverImporterBottomSheetDialog.newInstance(file -> {
                selectedBackgroundImageUri = Uri.fromFile(file).toString();
                if (textBackgroundPath != null) {
                    textBackgroundPath.setText(selectedBackgroundImageUri);
                    textBackgroundPath.setVisibility(View.VISIBLE);
                }
                if (btnRemoveBackground != null) btnRemoveBackground.setVisibility(View.VISIBLE);
            }).show(getSupportFragmentManager(), "ImageCoverPicker");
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
        boolean autoDetectCreate = getSharedPreferences("theme_prefs", MODE_PRIVATE).getBoolean("auto_detect_language", true);
        if (langInput != null) {
            langInput.setEnabled(!autoDetectCreate);
            if (autoDetectCreate) langInput.setHint("Auto-detected");
        }
        dialogView.findViewById(R.id.btn_create).setOnClickListener(v -> {
            String name = nameInput.getText().trim();
            String lang = langInput != null && !langInput.getText().trim().isEmpty() ? langInput.getText().trim() : "English";
            if (!name.isEmpty()) {
                PlaylistEntity p = new PlaylistEntity(name, descInput.getText().trim());
                p.setLanguage(lang);
                if (!autoDetectCreate) com.xoeris.android.app.musify.utils.LanguageHelper.saveLanguage(this, lang);
                p.setBackgroundImageUri(selectedBackgroundImageUri);
                playlistViewModel.insertPlaylist(p);
                dialog.dismiss();
            } else Toast.makeText(this, "Please enter a name", Toast.LENGTH_SHORT).show();
        });
        dialogView.findViewById(R.id.btn_cancel).setOnClickListener(v -> dialog.dismiss());
        
        dialog.show();
        Window.applyGlassToPanel(dialog, getWindow().getDecorView());
    }

    private void showEditPlaylistDialog(final PlaylistEntity p) {
        this.selectedBackgroundImageUri = p.getBackgroundImageUri();
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_create_playlist, null);
        ((xime.ui.view.TextView) dialogView.findViewById(R.id.dialogTitle)).setText("Edit Playlist");
        final TextField nameInput = dialogView.findViewById(R.id.playlistNameInput);
        final TextField descInput = dialogView.findViewById(R.id.playlistDescriptionInput);
        final TextField langInput = dialogView.findViewById(R.id.playlistLanguageInput);
        if (langInput != null && p.getLanguage() != null) {
            langInput.setText(p.getLanguage());
        }
        this.textBackgroundPath = dialogView.findViewById(R.id.text_background_path);
        View btnRemoveBackground = dialogView.findViewById(R.id.btn_remove_background);

        View btnSave = dialogView.findViewById(R.id.btn_create);
        if (btnSave instanceof xime.ui.view.TextView) ((xime.ui.view.TextView) btnSave).setText("SAVE");

        nameInput.setText(p.getName());
        descInput.setText(p.getDescription());
        if (selectedBackgroundImageUri != null) {
            if (textBackgroundPath != null) {
                textBackgroundPath.setText(selectedBackgroundImageUri);
                textBackgroundPath.setVisibility(View.VISIBLE);
            }
            if (btnRemoveBackground != null) btnRemoveBackground.setVisibility(View.VISIBLE);
        }

        final Dialog dialog = new Dialog(this);
        dialog.setContentView(dialogView);
        dialog.setToken(getWindow().getDecorView().getWindowToken());
        android.view.WindowManager.LayoutParams params = dialog.getLayoutParams2();
        params.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

        dialogView.findViewById(R.id.btn_select_background).setOnClickListener(v -> {
            PlaylistImageCoverImporterBottomSheetDialog.newInstance(file -> {
                selectedBackgroundImageUri = Uri.fromFile(file).toString();
                if (textBackgroundPath != null) {
                    textBackgroundPath.setText(selectedBackgroundImageUri);
                    textBackgroundPath.setVisibility(View.VISIBLE);
                }
                if (btnRemoveBackground != null) btnRemoveBackground.setVisibility(View.VISIBLE);
            }).show(getSupportFragmentManager(), "ImageCoverPicker");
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
        boolean autoDetectEdit = getSharedPreferences("theme_prefs", MODE_PRIVATE).getBoolean("auto_detect_language", true);
        if (langInput != null) {
            langInput.setEnabled(!autoDetectEdit);
            if (autoDetectEdit) langInput.setHint("Auto-detected");
        }
        btnSave.setOnClickListener(v -> {
            String name = nameInput.getText().trim();
            String desc = descInput.getText().trim();
            String lang = langInput != null && !langInput.getText().trim().isEmpty() ? langInput.getText().trim() : "English";
            if (!name.isEmpty()) {
                p.setName(name);
                p.setDescription(desc);
                p.setLanguage(lang);
                if (!autoDetectEdit) com.xoeris.android.app.musify.utils.LanguageHelper.saveLanguage(this, lang);
                p.setBackgroundImageUri(selectedBackgroundImageUri);
                playlistViewModel.updatePlaylist(p);
                dialog.dismiss();
            } else Toast.makeText(this, "Please enter a name", Toast.LENGTH_SHORT).show();
        });
        dialogView.findViewById(R.id.btn_cancel).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
        Window.applyGlassToPanel(dialog, getWindow().getDecorView());
    }

    private void showDeletePlaylistDialog(final PlaylistEntity p) {
        xime.ui.dialog.BlurPopup.show(new android.app.AlertDialog.Builder(this)
                .setTitle("Delete Playlist")
                .setMessage("Are you sure you want to delete '" + p.getName() + "'?")
                .setPositiveButton("Delete", (d, w) -> {
                    playlistViewModel.deletePlaylist(p);
                    Toast.makeText(this, "Playlist deleted", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .create());
    }

    @Override
    protected void onDestroy() {
        if (this.soundEffectHaptic != null) {
            this.soundEffectHaptic.release();
            this.soundEffectHaptic = null;
        }
        super.onDestroy();
    }

    @Override
    public void onPlaylistClick(PlaylistEntity playlist, int position, View titleView, View artView, View cardView) {
        Intent intent = new Intent(this, PlaylistActivity.class);
        intent.putExtra("playlist_id", playlist.getId());
        intent.putExtra("playlist_name", playlist.getName());
        // The name, the artwork and the card of the row grow into the screen that opens.
        ActivityMorph.open(this, titleView, artView, cardView, intent);
    }

    @Override
    public void onPlaylistEdit(PlaylistEntity p) {
        showEditPlaylistDialog(p);
    }

    @Override
    public void onPlaylistDelete(PlaylistEntity p) {
        showDeletePlaylistDialog(p);
    }

    @Override
    public void onPlaylistShare(final PlaylistEntity p) {
        xime.ui.menu.BlurPopupMenu popup = new xime.ui.menu.BlurPopupMenu(this, recyclerView);
        popup.getMenu().add(0, 0, 0, "Share as Text");
        popup.getMenu().add(0, 1, 1, "Share as .xmpx File");
        
        popup.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 0) {
                sharePlaylistAsText(p);
            } else if (item.getItemId() == 1) {
                sharePlaylistAsFile(p);
            }
            return true;
        });
        popup.show();
    }

    private void sharePlaylistAsText(PlaylistEntity p) {
        this.playlistViewModel.getTracksInPlaylist(p.getId()).observe(this, new androidx.lifecycle.Observer<List<TrackEntity>>() {
            @Override
            public void onChanged(List<TrackEntity> tracks) {
                if (tracks != null && !tracks.isEmpty()) {
                    StringBuilder sb = new StringBuilder("Playlist: ").append(p.getName()).append("\n\n");
                    for (int i = 0; i < tracks.size(); i++)
                        sb.append(i + 1).append(". ").append(tracks.get(i).getTitle()).append(" - ").append(tracks.get(i).getArtist()).append("\n");
                    Intent share = new Intent(Intent.ACTION_SEND);
                    share.setType("text/plain");
                    share.putExtra(Intent.EXTRA_TEXT, sb.toString());
                    startActivity(Intent.createChooser(share, "Share Playlist"));
                } else Toast.makeText(PlaylistListActivity.this, "Playlist is empty", Toast.LENGTH_SHORT).show();
                playlistViewModel.getTracksInPlaylist(p.getId()).removeObserver(this);
            }
        });
    }

    private void sharePlaylistAsFile(PlaylistEntity p) {
        BackgroundZenith.execute(() -> {
            List<TrackEntity> tracks = xime.media.database.MusicDatabase.getDatabase(this)
                    .playlistDao().getTracksInPlaylistSync(p.getId());
            BackgroundZenith.runOnUiThread(() -> {
                com.xoeris.android.app.musify.utils.PlaylistExporter.exportPlaylist(this, p, tracks);
            });
        });
    }

    private void importPlaylist() {
        PlaylistImporterBottomSheetDialog.newInstance(file -> {
            importPlaylistFromUri(Uri.fromFile(file));
        }).show(getSupportFragmentManager(), "PlaylistImporter");
    }

    private void importPlaylistFromUri(Uri uri) {
        AsyncPlaylistImporter.importPlaylistAsync(this, uri).thenAccept(result -> runOnUiThread(() -> {
            if (result.success)
                Toast.makeText(this, "Imported playlist '" + result.playlistName + "' with " + result.tracksImported + " tracks", Toast.LENGTH_LONG).show();
            else Toast.makeText(this, "Import failed: " + result.message, Toast.LENGTH_LONG).show();
        })).exceptionally(th -> {
            runOnUiThread(() -> Toast.makeText(this, "Import failed: " + th.getMessage(), Toast.LENGTH_LONG).show());
            return null;
        });
    }
    @Override public boolean isMediaPlayerVisible() { return true; }
}

