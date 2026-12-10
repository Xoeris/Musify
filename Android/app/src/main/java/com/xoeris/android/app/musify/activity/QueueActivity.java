package com.xoeris.android.app.musify.activity;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.adapter.QueueAdapter;
import com.xoeris.android.app.musify.utils.SelectionHeader;
import com.xoeris.android.app.musify.databinding.ActivityQueueBinding;
import com.xoeris.android.app.musify.service.MusicService;
import com.xoeris.android.app.musify.utils.GlobalMiniPlayerManager;
import com.xoeris.android.app.musify.viewmodel.MusicViewModel;
import com.xoeris.android.app.musify.viewmodel.PlaylistViewModel;

import java.util.List;

import xime.media.entity.TrackEntity;
import xime.ui.menu.HeaderMenu;
import xime.ui.dialog.Dialog;
import xime.ui.common.TextField;
import xime.ui.utils.Window;

/* QueueActivity restoration. */
public class QueueActivity extends BaseActivity implements QueueAdapter.OnQueueItemClickListener, xime.media.ui.PlayerActivityLifecycleCallbacks.PlayerHost {
    private static final String TAG = "QueueActivity";
    private ActivityQueueBinding binding;
    private HeaderMenu headerAction;
    private MusicViewModel musicViewModel;
    private final BroadcastReceiver queueUpdateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (MusicService.ACTION_QUEUE_CHANGED.equals(action)) {
                updateQueueDisplay();
            } else if ("xime.media.TRACK_CHANGED".equals(action)) {
                updateCurrentTrack();
            } else if ("xime.media.PLAYBACK_STATE_CHANGED".equals(action)) {
                updatePlaybackState();
            }
        }
    };
    private PlaylistViewModel playlistViewModel;
    private QueueAdapter queueAdapter;
    /** Ties the multi selection of the list to the header. */
    private SelectionHeader selectionHeader;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        this.binding = ActivityQueueBinding.inflate(getLayoutInflater());
        setContentView(this.binding.getRoot());
        initializeViewModels();
        setupUI();
        setupObservers();
        loadQueueData();
        setupGlobalMiniPlayer();
    }

    @Override
    protected void onResume() {
        super.onResume();
        registerBroadcastReceiver();
        updateQueueDisplay();
    }

    @Override
    protected void onPause() {
        super.onPause();
        unregisterBroadcastReceiver();
    }

    private void registerBroadcastReceiver() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(MusicService.ACTION_QUEUE_CHANGED);
        filter.addAction("xime.media.TRACK_CHANGED");
        filter.addAction("xime.media.PLAYBACK_STATE_CHANGED");
        LocalBroadcastManager.getInstance(this).registerReceiver(this.queueUpdateReceiver, filter);
    }

    private void unregisterBroadcastReceiver() {
        LocalBroadcastManager.getInstance(this).unregisterReceiver(this.queueUpdateReceiver);
    }

    private void initializeViewModels() {
        this.musicViewModel = new ViewModelProvider(this).get(MusicViewModel.class);
        this.playlistViewModel = new ViewModelProvider(this).get(PlaylistViewModel.class);
    }

    /**
     * Takes the picked rows out of the queue.
     */
    private void removePickedFromQueue() {
        if (this.queueAdapter == null) return;
        final java.util.Set<String> picked = this.queueAdapter.getSelection().getSelectedIds();
        if (picked.isEmpty()) return;
        final java.util.List<TrackEntity> tracks = this.queueAdapter.getQueueTracks();
        for (int i = tracks.size() - 1; i >= 0; i--) {
            if (picked.contains(tracks.get(i).getPath())) {
                this.musicViewModel.removeTrackFromQueue(i);
            }
        }
        this.queueAdapter.getSelection().stop();
    }

    @Override
    protected boolean leaveOwnSelection() {
        return this.selectionHeader != null && this.selectionHeader.leave();
    }

    private void setupUI() {
        this.headerAction = findViewById(R.id.headerAction);
        this.headerAction.setTitle("Queue");

        ViewCompat.setOnApplyWindowInsetsListener(this.binding.staticBottomContainer, (v, insets) -> {
            int navigationBarHeight = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), navigationBarHeight);
            return insets;
        });

        this.binding.nestedScrollView.setOnScrollChangeListener((View.OnScrollChangeListener) (v, i, i2, i3, i4) -> this.headerAction.updateScroll(i2));
        this.binding.backButton.setOnClickListener(v -> finish());
        this.binding.clearQueueButton.setOnClickListener(v -> showClearQueueDialog());

        this.queueAdapter = new QueueAdapter(this);
        this.queueAdapter.setOnQueueItemClickListener(this);
        this.binding.queueRecyclerView.setAdapter(this.queueAdapter);

        // Long pressing a row starts the selection. The header then says how
        // many rows are picked, the back button puts the list back, and the
        // bar at the bottom carries the actions for the picked rows.
        this.selectionHeader = new SelectionHeader(this.headerAction,
                this.queueAdapter.getSelection(), "Queue")
                .withFooter(this.binding.queueFooter,
                        R.menu.queue_footer_menu, R.menu.selection_queue_menu);

        if (this.recyclerViewOptimizer != null) {
            this.recyclerViewOptimizer.optimizeRecyclerView(this.binding.queueRecyclerView);
        }

        if (this.binding.queueFooter != null) {
            com.xoeris.android.app.musify.utils.FloatingActionBar.useAsMainNavigation(
                    this, this.binding.queueFooter, R.id.nav_playlists);
            this.selectionHeader.withScreenActions(item -> {
                int id = item.getItemId();
                if (id == R.id.action_selection_remove) {
                    removePickedFromQueue();
                    return true;
                }
                if (id == R.id.nav_shuffle) shuffleQueue();
                else if (id == R.id.nav_save) showSaveAsPlaylistDialog();
                else if (id == R.id.nav_clear) showClearQueueDialog();
                return false;
            });
        }

        getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(() -> GlobalMiniPlayerManager.setExtraBottomOffset(this, dpToPx(16)));
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    private void setupObservers() {
        this.musicViewModel.getQueueTracks().observe(this, tracks -> {
            if (tracks != null) {
                this.queueAdapter.setQueueTracks(tracks);
                updateQueueInfo(tracks);
                updateEmptyState(tracks);
            }
        });
        this.musicViewModel.getCurrentTrack().observe(this, track -> {
            if (track != null) this.queueAdapter.setCurrentTrack(track);
        });
        this.musicViewModel.getCurrentQueueIndex().observe(this, index -> {
            int pos = index != null ? index : -1;
            updateCurrentPosition(pos);
            this.queueAdapter.setPlayingIndex(pos);
        });
        this.musicViewModel.getIsPlaying().observe(this, this::updatePlayPauseButton);
    }

    private void loadQueueData() {
        this.musicViewModel.loadCurrentQueue();
    }

    private void updateQueueDisplay() {
        this.musicViewModel.loadCurrentQueue();
    }

    private void updateCurrentTrack() {
        this.musicViewModel.refreshCurrentTrack();
    }

    private void updatePlaybackState() {
        if (this.musicViewModel != null && this.musicViewModel.getIsPlaying().getValue() != null) {
            updatePlayPauseButton(this.musicViewModel.getIsPlaying().getValue());
        }
    }

    private void updatePlayPauseButton(boolean isPlaying) {
        if (this.selectionHeader != null) {
            this.selectionHeader.setActionItem(R.id.nav_play,
                    isPlaying ? R.drawable.ic_pause : R.drawable.ic_play, isPlaying ? "Pause" : "Play");
        }
    }

    private void updateQueueInfo(List<TrackEntity> tracks) {
        int count = tracks != null ? tracks.size() : 0;
        this.binding.queueInfoText.setText(count == 1 ? "1 track in queue" : count + " tracks in queue");
    }

    private void updateCurrentPosition(Integer position) {
        if (position != null && position >= 0) {
            this.binding.currentPositionText.setText("Position: " + (position + 1));
        } else {
            this.binding.currentPositionText.setText("Position: -");
        }
    }

    private void updateEmptyState(List<TrackEntity> tracks) {
        boolean isEmpty = tracks == null || tracks.isEmpty();
        this.binding.emptyStateLayout.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        this.binding.queueRecyclerView.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
    }

    private void showClearQueueDialog() {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_glass_message, null);
        xime.ui.view.TextView title = dialogView.findViewById(R.id.dialogTitle);
        xime.ui.view.TextView message = dialogView.findViewById(R.id.dialogMessage);
        View btnClear = dialogView.findViewById(R.id.btn_positive);
        View btnCancel = dialogView.findViewById(R.id.btn_negative);
        title.setText("Clear Queue");
        message.setText("Are you sure you want to clear the entire queue?");
        ((xime.ui.view.TextView) btnClear).setText("CLEAR");
        ((xime.ui.view.TextView) btnCancel).setText("CANCEL");
        final Dialog dialog = new Dialog(this);
        dialog.setContentView(dialogView);
        dialog.setToken(getWindow().getDecorView().getWindowToken());
        android.view.WindowManager.LayoutParams params = dialog.getLayoutParams2();
        params.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
        btnClear.setOnClickListener(v -> {
            this.musicViewModel.clearQueue();
            Toast.makeText(this, "Queue cleared", Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
        Window.applyGlassToPanel(dialog, getWindow().getDecorView());
    }

    private void showSaveAsPlaylistDialog() {
        final List<TrackEntity> currentQueue = this.queueAdapter.getQueueTracks();
        if (currentQueue.isEmpty()) {
            Toast.makeText(this, "Queue is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_create_playlist, null);
        xime.ui.view.TextView title = dialogView.findViewById(R.id.dialogTitle);
        final TextField playlistNameInput = dialogView.findViewById(R.id.playlistNameInput);
        final TextField playlistDescriptionInput = dialogView.findViewById(R.id.playlistDescriptionInput);
        View btnSave = dialogView.findViewById(R.id.btn_create);
        View btnCancel = dialogView.findViewById(R.id.btn_cancel);
        title.setText("Save Queue as Playlist");
        ((xime.ui.view.TextView) btnSave).setText("SAVE");
        final Dialog dialog = new Dialog(this);
        dialog.setContentView(dialogView);
        dialog.setToken(getWindow().getDecorView().getWindowToken());
        android.view.WindowManager.LayoutParams params = dialog.getLayoutParams2();
        params.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
        btnSave.setOnClickListener(v -> {
            String name = playlistNameInput.getText().trim();
            String description = playlistDescriptionInput.getText().trim();
            if (name.isEmpty()) name = "Queue Playlist " + System.currentTimeMillis();
            this.playlistViewModel.createPlaylistFromTracks(name, description, currentQueue);
            Toast.makeText(this, "Playlist created: " + name, Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });
        btnCancel.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
        Window.applyGlassToPanel(dialog, getWindow().getDecorView());
    }

    private void shuffleQueue() {
        List<TrackEntity> currentQueue = this.queueAdapter.getQueueTracks();
        if (currentQueue.isEmpty())
            Toast.makeText(this, "Queue is empty", Toast.LENGTH_SHORT).show();
        else {
            this.musicViewModel.shuffleQueue();
            Toast.makeText(this, "Queue shuffled", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onTrackClick(TrackEntity track, int position) {
        this.musicViewModel.playTrackAtPosition(position);
    }

    @Override
    public void onTrackMoreClick(TrackEntity track, final int position, View view) {
        xime.ui.menu.BlurPopupMenu popup = new xime.ui.menu.BlurPopupMenu(this, view);
        popup.getMenuInflater().inflate(R.menu.menu_queue_track, popup.getMenu());
        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.action_play_now) {
                this.musicViewModel.playTrackAtPosition(position);
                return true;
            }
            if (id == R.id.action_play_next) {
                this.musicViewModel.moveTrackToNext(position);
                Toast.makeText(this, "Moved to play next", Toast.LENGTH_SHORT).show();
                return true;
            }
            if (id == R.id.action_remove_from_queue) {
                this.queueAdapter.removeItem(position);
                return true;
            }
            if (id == R.id.action_move_to_top) {
                this.queueAdapter.moveItem(position, 0);
                Toast.makeText(this, "Moved to top", Toast.LENGTH_SHORT).show();
                return true;
            }
            if (id == R.id.action_move_to_bottom) {
                int last = this.queueAdapter.getItemCount() - 1;
                this.queueAdapter.moveItem(position, last);
                Toast.makeText(this, "Moved to bottom", Toast.LENGTH_SHORT).show();
                return true;
            }
            return false;
        });
        popup.show();
    }

    @Override
    public void onTrackRemove(TrackEntity track, int position) {
        this.musicViewModel.removeTrackFromQueue(position);
        Toast.makeText(this, "Track removed from queue", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onTrackMove(int fromPosition, int toPosition) {
        this.musicViewModel.moveTrackInQueue(fromPosition, toPosition);
    }
    @Override public boolean isMediaPlayerVisible() { return true; }
}

