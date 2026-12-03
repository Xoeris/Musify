package com.xoeris.android.app.musify.activity;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.manager.LyricsBulkController;
import com.xoeris.android.app.musify.manager.LyricsBulkOptions;
import com.xoeris.android.app.musify.utils.GlobalMiniPlayerManager;
import com.xoeris.android.app.musify.viewmodel.TrackViewModel;

import java.util.ArrayList;
import java.util.List;

import androidx.lifecycle.ViewModelProvider;

import xime.media.entity.TrackEntity;
import xime.ui.bar.LinearProgressBar;
import xime.ui.common.Button;
import xime.ui.common.IconButton;
import xime.ui.menu.HeaderMenu;
import xime.ui.view.PictureView;
import xime.ui.view.TextView;

/**
 * The progress of a batch lyrics download.
 *
 * <p>The run itself does not live here: it is held by the controller, so
 * leaving this screen does not stop it. The button at the bottom sends it to
 * the background and comes back when the user is ready to look at it again.
 */
public class LyricsManagerBulkActivity extends BaseActivity implements LyricsBulkController.Listener, xime.media.ui.PlayerActivityLifecycleCallbacks.PlayerHost {

    public static final String EXTRA_TRACK_PATHS = "lyrics_bulk_paths";

    private TrackViewModel trackViewModel;
    private LyricsBulkController controller;
    private final ArrayList<String> paths = new ArrayList<>();

    private PictureView ivAlbumArt;
    private TextView tvTrackTitle, tvTrackArtist, tvStatus, tvSyncedCount, tvUnsyncedCount,
            tvNotFoundCount, tvFailedCount, tvProcessedCount, tvProgressLabel, tvFolderName, tvFolderRemaining;
    private LinearProgressBar indicatorProgress;
    private Button btnShowLive, btnRunInBackground, btnStop;
    private View cardFolder;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_lyrics_manager_bulk);
        com.xoeris.android.app.musify.utils.FloatingActionBar.addMainNavigation(this, R.id.nav_lyrics,
                new android.view.View[]{findViewById(R.id.layout_bulk_buttons)},
                new android.view.View[]{findViewById(R.id.nestedScrollView)});
        this.controller = LyricsBulkController.get();
        this.trackViewModel = new ViewModelProvider(this).get(TrackViewModel.class);

        if (getIntent() != null && getIntent().getStringArrayListExtra(EXTRA_TRACK_PATHS) != null) {
            this.paths.addAll(getIntent().getStringArrayListExtra(EXTRA_TRACK_PATHS));
        }

        setupHeader();
        setupViews();
        setupMiniPlayerOffset();
        this.controller.addListener(this);
        update();
    }

    @Override
    protected void onDestroy() {
        this.controller.removeListener(this);
        super.onDestroy();
    }

    /**
     * Keeps the buttons clear of the mini player.
     *
     * <p>The mini player floats over the bottom of the screen, so the space it
     * takes has to be reserved, the same way the home screen reserves it.
     */
    private void setupMiniPlayerOffset() {
        GlobalMiniPlayerManager.setExtraBottomOffset(this, dpToPx(8));
        final View buttons = findViewById(R.id.layout_bulk_buttons);
        final View scroll = findViewById(R.id.nestedScrollView);
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            final int reserved = GlobalMiniPlayerManager.getTotalReservedHeight(this);
            final int margin = dpToPx(16) + reserved;
            if (buttons != null) {
                final ViewGroup.MarginLayoutParams lp =
                        (ViewGroup.MarginLayoutParams) buttons.getLayoutParams();
                if (lp != null && lp.bottomMargin != margin) {
                    lp.bottomMargin = margin;
                    buttons.setLayoutParams(lp);
                }
            }
            if (scroll != null) {
                final int padding = dpToPx(16) + reserved;
                if (scroll.getPaddingBottom() != padding) {
                    scroll.setPadding(0, 0, 0, padding);
                }
            }
        });
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }
    private void setupHeader() {
        final HeaderMenu header = findViewById(R.id.headerAction);
        if (header != null) {
            header.setTitle(getString(R.string.lyrics_bulk_title));
            header.setBlurRootView(findViewById(android.R.id.content));
            header.refreshImmediately();
        }
        final IconButton back = findViewById(R.id.backButton);
        if (back != null) back.setOnClickListener(v -> finish());

        // The header follows the list, so the back button comes with it.
        final View scroll = findViewById(R.id.nestedScrollView);
        if (scroll != null && header != null) {
            scroll.setOnScrollChangeListener((View.OnScrollChangeListener)
                    (v, sx, sy, ox, oy) -> header.updateScroll(sy));
        }
    }

    private void setupViews() {
        this.ivAlbumArt = findViewById(R.id.iv_album_art);
        this.tvTrackTitle = findViewById(R.id.tv_track_title);
        this.tvTrackArtist = findViewById(R.id.tv_track_artist);
        this.tvStatus = findViewById(R.id.tv_status);
        this.tvSyncedCount = findViewById(R.id.tv_synced_count);
        this.tvUnsyncedCount = findViewById(R.id.tv_unsynced_count);
        this.tvNotFoundCount = findViewById(R.id.tv_not_found_count);
        this.tvFailedCount = findViewById(R.id.tv_failed_count);
        this.tvProcessedCount = findViewById(R.id.tv_processed_count);
        this.tvProgressLabel = findViewById(R.id.tv_progress_label);
        this.tvFolderName = findViewById(R.id.tv_folder_name);
        this.tvFolderRemaining = findViewById(R.id.tv_folder_remaining);
        this.indicatorProgress = findViewById(R.id.indicator_progress);
        this.btnShowLive = findViewById(R.id.btn_show_live);
        this.btnRunInBackground = findViewById(R.id.btn_run_in_background);
        this.btnStop = findViewById(R.id.btn_stop);
        this.cardFolder = findViewById(R.id.card_folder);

        if (this.btnRunInBackground != null) {
            this.btnRunInBackground.setOnClickListener(v -> {
                // The run is held by the controller and kept alive by a
                // foreground service, so it carries on with the user
                // somewhere else in the app.
                Toast.makeText(this, R.string.lyrics_bulk_keeps_running, Toast.LENGTH_SHORT).show();
                moveTaskToBack(true);
            });
        }
        if (this.btnStop != null) {
            this.btnStop.setOnClickListener(v -> {
                this.controller.stop();
                update();
            });
        }
        if (this.btnShowLive != null) {
            this.btnShowLive.setOnClickListener(v -> openLiveLyrics());
        }
    }

    private void openLiveLyrics() {
        try {
            final Intent intent = new Intent(this, LyricsActivity.class);
            intent.setFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Throwable ignored) {}
    }

    @Override
    public void onLyricsBulkChanged() {
        runOnUiThread(this::update);
    }

    private void update() {
        final int total = this.controller.getTotal();
        final int done = this.controller.getProcessedCount();
        final boolean running = this.controller.isRunning();

        this.tvSyncedCount.setText(String.valueOf(this.controller.getSyncedCount()));
        this.tvUnsyncedCount.setText(String.valueOf(this.controller.getUnsyncedCount()));
        this.tvNotFoundCount.setText(String.valueOf(this.controller.getNotFoundCount()));
        this.tvFailedCount.setText(String.valueOf(this.controller.getFailedCount()));

        final String label = getString(R.string.lyrics_bulk_progress_of, done, total);
        this.tvProcessedCount.setText(label);
        this.tvProgressLabel.setText(label);
        if (this.indicatorProgress != null) {
            this.indicatorProgress.setMax(Math.max(total, 1));
            this.indicatorProgress.setProgress(done);
        }

        final TrackEntity current = this.controller.getCurrentTrack();
        if (current != null) {
            this.tvTrackTitle.setText(current.getTitle() != null ? current.getTitle() : "");
            this.tvTrackArtist.setText(current.getArtist() != null ? current.getArtist() : "");
            if (current.getAlbumArt() != null) {
                this.ivAlbumArt.setImageURI(android.net.Uri.parse(current.getAlbumArt()));
            }
            this.tvStatus.setText(running
                    ? getString(R.string.lyrics_bulk_fetching)
                    : getString(R.string.lyrics_bulk_finished));
            if (this.btnShowLive != null) this.btnShowLive.setVisibility(View.VISIBLE);
        } else {
            this.tvStatus.setText(running
                    ? getString(R.string.lyrics_bulk_waiting_for_the_first_song)
                    : getString(R.string.lyrics_bulk_finished));
        }

        final String folder = this.controller.getCurrentFolder();
        this.cardFolder.setVisibility(folder != null ? View.VISIBLE : View.GONE);
        if (folder != null) {
            this.tvFolderName.setText(folder);
            this.tvFolderRemaining.setText(getString(R.string.lyrics_bulk_more_songs_queued));
        }

        if (this.btnStop != null) this.btnStop.setEnabled(running);
        if (this.btnRunInBackground != null) this.btnRunInBackground.setEnabled(running);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!this.controller.isRunning() && this.paths != null && !this.paths.isEmpty()
                && this.controller.getStatus() == LyricsBulkController.Status.IDLE) {
            // The run was never started from here, so it starts now.
            final LyricsBulkOptions options = new LyricsBulkOptions(this);
            final List<TrackEntity> tracks = tracksOf(this.paths);
            if (!tracks.isEmpty()) {
                this.controller.start(this, tracks, options);
            }
        }
        update();
    }

    private List<TrackEntity> tracksOf(List<String> wanted) {
        final List<TrackEntity> result = new ArrayList<>();
        try {
            final List<TrackEntity> all = this.trackViewModel.getFilteredTracks().getValue();
            if (all == null) return result;
            for (String path : wanted) {
                for (TrackEntity t : all) {
                    if (path.equals(t.getPath())) {
                        result.add(t);
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return result;
    }
    @Override public boolean isMediaPlayerVisible() { return true; }
}
