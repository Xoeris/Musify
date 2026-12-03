package com.xoeris.android.app.musify.activity;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.manager.LyricsBulkOptions;
import com.xoeris.android.app.musify.utils.GlobalMiniPlayerManager;
import com.xoeris.android.app.musify.viewmodel.TrackViewModel;

import java.util.ArrayList;
import java.util.List;

import androidx.lifecycle.ViewModelProvider;

import xime.media.entity.TrackEntity;
import xime.ui.common.Button;
import xime.ui.common.IconButton;
import xime.ui.common.Switch;
import xime.ui.menu.FooterMenu;
import xime.ui.menu.HeaderMenu;
import xime.ui.view.TextView;

/**
 * The setup of a batch lyrics download.
 *
 * <p>It shows how many songs the run will touch and every option of it, the
 * same way the reference app does. Starting the run moves on to the progress
 * screen, and the run itself carries on in the background.
 */
public class LyricsManagerActivity extends BaseActivity implements xime.media.ui.PlayerActivityLifecycleCallbacks.PlayerHost {

    public static final String EXTRA_TRACK_PATHS = "lyrics_bulk_paths";

    private LyricsBulkOptions options;
    private TrackViewModel trackViewModel;
    private final ArrayList<String> paths = new ArrayList<>();

    private TextView tvSummary;
    private Switch switchFastMatching, switchSkipExisting, switchSaveLrc, switchSkipNoLyrics,
            switchEmbedLyrics, switchCorrectMetadata, switchTryEveryProvider, switchUnsyncedFallback;
    private View layoutAdvancedOptions;
    private View layoutAdvancedHeader;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_lyrics_manager);
        this.options = new LyricsBulkOptions(this);
        this.trackViewModel = new ViewModelProvider(this).get(TrackViewModel.class);

        final Intent intent = getIntent();
        if (intent != null && intent.getStringArrayListExtra(EXTRA_TRACK_PATHS) != null) {
            this.paths.addAll(intent.getStringArrayListExtra(EXTRA_TRACK_PATHS));
        }

        setupHeader();
        setupFooter();
        setupOptions();
        setupAdvanced();
        setupMiniPlayerOffset();
        updateSummary();
    }

    /**
     * Keeps the start button clear of the mini player.
     *
     * <p>The mini player floats over the bottom of the screen, so the space it
     * takes has to be reserved, the same way the home screen reserves it. The
     * action itself lives in the footer bar, so only the list needs the room.
     */
    private void setupMiniPlayerOffset() {
        GlobalMiniPlayerManager.setExtraBottomOffset(this, dpToPx(8));
        final View scroll = findViewById(R.id.nestedScrollView);
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            final int reserved = GlobalMiniPlayerManager.getTotalReservedHeight(this);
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

        // The header follows the list: it folds away when the list is scrolled
        // and the back button comes with it, the same way the other screens
        // do it.
        final View scroll = findViewById(R.id.nestedScrollView);
        if (scroll != null && header != null) {
            scroll.setOnScrollChangeListener((View.OnScrollChangeListener)
                    (v, sx, sy, ox, oy) -> header.updateScroll(sy));
        }
    }

    /**
     * The main bar at the bottom of the screen, with the start action floating above it.
     */
    private void setupFooter() {
        final FooterMenu footer = findViewById(R.id.bottom_navigation);
        if (footer != null) {
            com.xoeris.android.app.musify.utils.FloatingActionBar.useAsMainNavigation(
                    this, footer, R.id.nav_lyrics);
            new com.xoeris.android.app.musify.utils.FloatingActionBar(footer)
                    .show(R.menu.lyrics_manager_footer_menu, item -> {
                        if (item.getItemId() != R.id.action_start_lyrics) return false;
                        startRun();
                        return true;
                    });
            footer.refreshImmediately();
        }
    }

    private void setupOptions() {
        this.tvSummary = findViewById(R.id.tv_summary);
        this.switchFastMatching = findViewById(R.id.switch_fast_matching);
        this.switchSkipExisting = findViewById(R.id.switch_skip_existing);
        this.switchSaveLrc = findViewById(R.id.switch_save_lrc);
        this.switchSkipNoLyrics = findViewById(R.id.switch_skip_no_lyrics);
        this.switchEmbedLyrics = findViewById(R.id.switch_embed_lyrics);
        this.switchCorrectMetadata = findViewById(R.id.switch_correct_metadata);
        this.switchTryEveryProvider = findViewById(R.id.switch_try_every_provider);
        this.switchUnsyncedFallback = findViewById(R.id.switch_unsynced_fallback);

        this.switchFastMatching.setChecked(this.options.fastMatching);
        this.switchSkipExisting.setChecked(this.options.skipExisting);
        this.switchSaveLrc.setChecked(this.options.saveLrcFile);
        this.switchSkipNoLyrics.setChecked(this.options.skipNoLyrics);
        this.switchEmbedLyrics.setChecked(this.options.embedLyrics);
        this.switchCorrectMetadata.setChecked(this.options.correctMetadata);
        this.switchTryEveryProvider.setChecked(this.options.tryEveryProvider);
        this.switchUnsyncedFallback.setChecked(this.options.unsyncedFallback);

        this.switchFastMatching.setOnCheckedChangeListener((v, checked) -> {
            this.options.fastMatching = checked;
            this.options.save();
        });
        this.switchSkipExisting.setOnCheckedChangeListener((v, checked) -> {
            this.options.skipExisting = checked;
            this.options.save();
            updateSummary();
        });
        this.switchSaveLrc.setOnCheckedChangeListener((v, checked) -> {
            this.options.saveLrcFile = checked;
            this.options.save();
        });
        this.switchSkipNoLyrics.setOnCheckedChangeListener((v, checked) -> {
            this.options.skipNoLyrics = checked;
            this.options.save();
            updateSummary();
        });
        this.switchEmbedLyrics.setOnCheckedChangeListener((v, checked) -> {
            this.options.embedLyrics = checked;
            this.options.save();
        });
        this.switchCorrectMetadata.setOnCheckedChangeListener((v, checked) -> {
            this.options.correctMetadata = checked;
            this.options.save();
        });
        this.switchTryEveryProvider.setOnCheckedChangeListener((v, checked) -> {
            this.options.tryEveryProvider = checked;
            this.options.save();
        });
        this.switchUnsyncedFallback.setOnCheckedChangeListener((v, checked) -> {
            this.options.unsyncedFallback = checked;
            this.options.save();
        });

    }

    private void setupAdvanced() {
        this.layoutAdvancedHeader = findViewById(R.id.layout_advanced_header);
        this.layoutAdvancedOptions = findViewById(R.id.layout_advanced_options);
        final IconButton toggle = findViewById(R.id.btn_advanced_toggle);
        final Runnable toggleAction = () -> {
            final boolean expanded = this.layoutAdvancedOptions.getVisibility() == View.VISIBLE;
            this.layoutAdvancedOptions.setVisibility(expanded ? View.GONE : View.VISIBLE);
            if (toggle != null) {
                toggle.setRotation(expanded ? 0f : 180f);
            }
        };
        if (this.layoutAdvancedHeader != null) this.layoutAdvancedHeader.setOnClickListener(v -> toggleAction.run());
        if (toggle != null) toggle.setOnClickListener(v -> toggleAction.run());
    }

    /**
     * How many songs the run will actually touch.
     *
     * <p>With the skip of the songs that already have lyrics on, that is the
     * ones without them.
     */
    private int songsToProcess() {
        if (this.paths.isEmpty()) return 0;
        if (!this.options.skipExisting) return this.paths.size();
        int count = 0;
        for (String path : this.paths) {
            if (!hasLyrics(path)) count++;
        }
        return count;
    }

    private boolean hasLyrics(String path) {
        if (path == null || path.isEmpty()) return false;
        final TrackEntity track = findTrack(path);
        if (track != null && com.xoeris.android.app.musify.manager.LyricsBulkController.hasLyrics(track)) {
            return true;
        }
        return com.xoeris.android.app.musify.manager.LyricsBulkController.sidecarOf(path) != null;
    }

    private TrackEntity findTrack(String path) {
        try {
            final List<TrackEntity> all = this.trackViewModel.getFilteredTracks().getValue();
            if (all == null) return null;
            for (TrackEntity t : all) {
                if (path.equals(t.getPath())) return t;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private void updateSummary() {
        if (this.tvSummary == null) return;
        final int count = songsToProcess();
        this.tvSummary.setText(count == 0
                ? getString(R.string.lyrics_bulk_all_have_lyrics)
                : getString(R.string.lyrics_bulk_will_fetch_for, count));
    }

    private void startRun() {
        final int count = songsToProcess();
        if (count == 0) {
            Toast.makeText(this, R.string.lyrics_bulk_all_have_lyrics, Toast.LENGTH_SHORT).show();
            return;
        }
        final Intent intent = new Intent(this, LyricsManagerBulkActivity.class);
        intent.putStringArrayListExtra(LyricsManagerBulkActivity.EXTRA_TRACK_PATHS, this.paths);
        startActivity(intent);
        finish();
    }
    @Override public boolean isMediaPlayerVisible() { return true; }
}
