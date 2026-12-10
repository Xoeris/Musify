package com.xoeris.android.app.musify.activity;

import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.adapter.TrashBinAdapter;
import com.xoeris.android.app.musify.utils.SelectionHeader;
import com.xoeris.android.app.musify.databinding.ActivityTrashBinBinding;
import com.xoeris.android.app.musify.viewmodel.PlaylistViewModel;
import java.util.ArrayList;
import java.util.List;
import xime.haptic.HapticSoundEffect;
import xime.media.entity.DeletedPlaylistEntity;
import xime.ui.menu.HeaderMenu;
import xime.ui.utils.Window;

/* TrashBinActivity restoration. */
public class TrashBinActivity extends BaseActivity implements TrashBinAdapter.OnDeletedPlaylistClickListener, xime.media.ui.PlayerActivityLifecycleCallbacks.PlayerHost {
    private TrashBinAdapter adapter;
    /** Ties the multi selection of the list to the header. */
    private SelectionHeader selectionHeader;
    private ActivityTrashBinBinding binding;
    private List<DeletedPlaylistEntity> deletedPlaylists = new ArrayList<>();
    private PlaylistViewModel playlistViewModel;
    private HapticSoundEffect soundEffectHaptic;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        this.binding = ActivityTrashBinBinding.inflate(getLayoutInflater());
        setContentView(this.binding.getRoot());
        com.xoeris.android.app.musify.utils.FloatingActionBar.addMainNavigation(this, R.id.nav_playlists,
                new android.view.View[]{this.binding.buttonClearTrash},
                new android.view.View[]{this.binding.recyclerViewDeletedPlaylists});
        initializeOptimizationComponents();
        initViews();
        setupRecyclerView();
        observeDeletedPlaylists();
    }

    private void initViews() {
        this.playlistViewModel = new ViewModelProvider(this).get(PlaylistViewModel.class);
        setupHeader();
        this.binding.buttonClearTrash.setOnClickListener(v -> showClearTrashDialog());
    }

    private void setupHeader() {
        final HeaderMenu headerAction = findViewById(R.id.headerAction);
        if (headerAction != null) {
            headerAction.setTitle("Trash Bin");
            findViewById(R.id.navExitButton).setOnClickListener(v -> finish());
            this.binding.nestedScrollView.setOnScrollChangeListener((View.OnScrollChangeListener) (v, scrollX, scrollY, oldScrollX, oldScrollY) -> headerAction.updateScroll(scrollY));
            headerAction.setBlurRootView(findViewById(android.R.id.content));
            headerAction.refreshImmediately();
        }
    }

    @Override
    protected boolean leaveOwnSelection() {
        return this.selectionHeader != null && this.selectionHeader.leave();
    }

    private void setupRecyclerView() {
        this.adapter = new TrashBinAdapter(this.deletedPlaylists, this);
        this.binding.recyclerViewDeletedPlaylists.setAdapter(this.adapter);
        this.soundEffectHaptic = new HapticSoundEffect(this);
        this.soundEffectHaptic.attachTo(this.binding.recyclerViewDeletedPlaylists);

        // Long pressing a row starts the selection. The header then says how
        // many rows are picked, and the back button puts the list back.
        final HeaderMenu header = findViewById(R.id.headerAction);
        if (header != null) {
            this.selectionHeader = new SelectionHeader(header,
                    this.adapter.getSelection(), "Trash Bin");
        }
    }

    private void observeDeletedPlaylists() {
        this.playlistViewModel.getAllDeletedPlaylists().observe(this, deletedPlaylistList -> {
            if (deletedPlaylistList != null) {
                this.deletedPlaylists.clear();
                this.deletedPlaylists.addAll(deletedPlaylistList);
                this.adapter.notifyDataSetChanged();
                boolean isEmpty = this.deletedPlaylists.isEmpty();
                this.binding.recyclerViewDeletedPlaylists.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
                this.binding.textEmptyTrash.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
                this.binding.buttonClearTrash.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
            }
        });
    }

    @Override
    public void onRestorePlaylist(final DeletedPlaylistEntity deletedPlaylistEntity) {
        Window.showCrystalPanel(this, getWindow().getDecorView().getWindowToken(), getWindow().getDecorView(), "Restore Playlist", "Are you sure you want to restore \"" + deletedPlaylistEntity.getName() + "\"?", "RESTORE", "CANCEL", () -> {
            this.playlistViewModel.restorePlaylistFromTrash(deletedPlaylistEntity);
            Toast.makeText(this, "Playlist restored successfully", Toast.LENGTH_SHORT).show();
        }, null);
    }

    @Override
    public void onPermanentlyDelete(final DeletedPlaylistEntity deletedPlaylistEntity) {
        Window.showCrystalPanel(this, getWindow().getDecorView().getWindowToken(), getWindow().getDecorView(), "Permanently Delete", "Are you sure you want to permanently delete \"" + deletedPlaylistEntity.getName() + "\"? This action cannot be undone.", "DELETE", "CANCEL", () -> {
            this.playlistViewModel.permanentlyDeletePlaylist(deletedPlaylistEntity);
            Toast.makeText(this, "Playlist permanently deleted", Toast.LENGTH_SHORT).show();
        }, null);
    }

    private void showClearTrashDialog() {
        Window.showCrystalPanel(this, getWindow().getDecorView().getWindowToken(), getWindow().getDecorView(), "Clear Trash Bin", "Are you sure you want to permanently delete all playlists in the trash? This action cannot be undone.", "CLEAR ALL", "CANCEL", () -> {
            this.playlistViewModel.clearTrashBin();
            Toast.makeText(this, "Trash bin cleared", Toast.LENGTH_SHORT).show();
        }, null);
    }

    @Override
    protected void initializeOptimizationComponents() {
        super.initializeOptimizationComponents();
        if (this.binding != null && this.binding.recyclerViewDeletedPlaylists != null && this.recyclerViewOptimizer != null) {
            this.recyclerViewOptimizer.optimizeRecyclerView(this.binding.recyclerViewDeletedPlaylists);
        }
    }

    @Override
    protected void onDestroy() {
        if (this.soundEffectHaptic != null) {
            this.soundEffectHaptic.release();
            this.soundEffectHaptic = null;
        }
        super.onDestroy();
        this.binding = null;
    }
    @Override public boolean isMediaPlayerVisible() { return true; }
}

