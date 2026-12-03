package com.xoeris.android.app.musify.activity;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.FileObserver;
import android.os.Handler;
import android.os.Looper;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.adapter.LyricsAdapter;
import com.xoeris.android.app.musify.model.LyricLine;
import com.xoeris.android.app.musify.utils.AsyncLyricsParser;
import com.xoeris.android.app.musify.viewmodel.MusicViewModel;
import xime.ui.common.Button;
import xime.ui.common.IconButton;
import xime.ui.view.PictureView;
import xime.ui.layout.LinearLayout;
import xime.media.ui.OrbitLayout;
import xime.ui.common.Switch;
import xime.ui.view.TextView;
import xime.ui.menu.HeaderMenu;
import java.io.File;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import xime.media.metadata.manager.MetadataManager;
import xime.media.entity.TrackEntity;
import xime.media.music.lyrics.Lyrics;
import xime.media.ui.AnimatedGradientLayout;

/* LyricsActivity restoration. */
public class LyricsActivity extends BaseActivity implements LyricsAdapter.OnLyricClickListener, xime.media.ui.PlayerActivityLifecycleCallbacks.PlayerHost {
    private static final String EXTRA_TRACK = "extra_track";
    private AnimatedGradientLayout animatedGradientBackground;
    private Button btnAddLyrics;
    private Button btnEditLyrics;
    private IconButton btnMenu;
    private TrackEntity currentTrackEntity;
    private PictureView ivAlbumArt;
    private LinearLayout layoutNoLyrics;
    private List<LyricLine> lyrics;
    private LyricsAdapter lyricsAdapter;
    private MusicViewModel musicViewModel;
    private ProgressBar progressLoading;
    private OrbitLayout rvLyrics;
    private Switch switchAutoScroll;
    private TextView tvTrackArtist;
    private TextView tvTrackTitle;
    private Handler updateHandler;
    private Runnable updateRunnable;
    private boolean isAutoScrollEnabled = true;
    private boolean isUserScrolling = false;
    private FileObserver lyricFileObserver;
    private long pendingSeekTime = -1;
    private long seekSuppressUntil = 0;

    private final BroadcastReceiver playbackReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if ("com.xasm.elarion.musify.PLAYBACK_STATE_CHANGED".equals(action)) {
                updateLyricsHighlight();
            } else if ("com.xasm.elarion.musify.TRACK_CHANGED".equals(action)) {
                TrackEntity newTrack = (TrackEntity) intent.getSerializableExtra("track");
                if (newTrack != null) {
                    currentTrackEntity = newTrack;
                    loadTrackInfo();
                    loadLyrics();
                }
            }
        }
    };

    public static void start(Context context, TrackEntity track) {
        Intent intent = new Intent(context, LyricsActivity.class);
        intent.putExtra(EXTRA_TRACK, (java.io.Serializable) track);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_lyrics);
        com.xoeris.android.app.musify.utils.FloatingActionBar.addMainNavigation(this, R.id.nav_lyrics, null,
                new android.view.View[]{findViewById(R.id.rv_lyrics)});
        initViews();
        setupToolbar();
        setupRecyclerView();
        setupControls();
        initViewModel();
        loadTrackFromIntent();
        startLyricsUpdate();
        setupGlobalMiniPlayer();
    }

    private void initViews() {
        this.animatedGradientBackground = findViewById(R.id.animatedGradientBackground);
        this.ivAlbumArt = findViewById(R.id.iv_album_art);
        this.tvTrackTitle = findViewById(R.id.tv_track_title);
        this.tvTrackArtist = findViewById(R.id.tv_track_artist);
        this.btnMenu = findViewById(R.id.btn_menu);
        this.rvLyrics = findViewById(R.id.rv_lyrics);
        this.layoutNoLyrics = findViewById(R.id.layout_no_lyrics);
        this.progressLoading = findViewById(R.id.progress_loading);
        this.btnAddLyrics = findViewById(R.id.btn_add_lyrics);
        this.switchAutoScroll = findViewById(R.id.switch_auto_scroll);
        this.btnEditLyrics = findViewById(R.id.btn_edit_lyrics);
    }

    private void setupToolbar() {
        final HeaderMenu headerAction = findViewById(R.id.headerAction);
        if (headerAction != null) {
            headerAction.setTitle("Lyrics");
            findViewById(R.id.navExitButton).setOnClickListener(v -> finish());
            if (this.btnMenu != null) this.btnMenu.setOnClickListener(v -> showLyricsMenu());
            headerAction.setBlurRootView(findViewById(android.R.id.content));
            headerAction.refreshImmediately();
        }
    }

    private void setupRecyclerView() {
        this.lyricsAdapter = new LyricsAdapter(this);
        this.lyricsAdapter.setOnLyricClickListener(this);
        this.rvLyrics.setAdapter(this.lyricsAdapter);
        this.rvLyrics.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                isUserScrolling = dy != 0;
            }
        });
    }

    private void setupControls() {
        this.switchAutoScroll.setOnCheckedChangeListener((view, isChecked) -> this.isAutoScrollEnabled = isChecked);
        this.btnAddLyrics.setOnClickListener(v -> openLyricsEditor());
        this.btnEditLyrics.setOnClickListener(v -> openLyricsEditor());
        this.btnMenu.setOnClickListener(v -> showLyricsMenu());
    }

    private void initViewModel() {
        this.musicViewModel = new ViewModelProvider(this).get(MusicViewModel.class);
        this.musicViewModel.getCurrentTrack().observe(this, track -> {
            if (track != null && !track.equals(this.currentTrackEntity)) {
                this.currentTrackEntity = track;
                loadTrackInfo();
                loadLyrics();
            }
        });
    }

    private void loadTrackFromIntent() {
        Intent intent = getIntent();
        if (intent != null && intent.hasExtra(EXTRA_TRACK)) {
            this.currentTrackEntity = (TrackEntity) intent.getSerializableExtra(EXTRA_TRACK);
            if (this.currentTrackEntity != null) {
                loadTrackInfo();
                loadLyrics();
            }
        }
    }

    private void loadTrackInfo() {
        if (this.currentTrackEntity == null) return;
        this.tvTrackTitle.setText(this.currentTrackEntity.getTitle());
        this.tvTrackArtist.setText(this.currentTrackEntity.getArtist());
        Glide.with(this).load(this.currentTrackEntity.getAlbumArt()).placeholder(R.drawable.ic_music_note).error(R.drawable.ic_music_note).into(this.ivAlbumArt);
        if (this.animatedGradientBackground != null) {
            this.animatedGradientBackground.setArtwork(this.currentTrackEntity.getAlbumArt());
        }
    }

    private java.util.concurrent.CompletableFuture<?> lyricLoadFuture;

    private void loadLyrics() {
        if (this.currentTrackEntity == null) return;
        
        if (lyricLoadFuture != null) lyricLoadFuture.cancel(true);
        
        // Step 2: Load local lyrics (from metadata or file), then upgrade to Word-by-Word online by default
        String rawLyrics = currentTrackEntity.getLyrics();
        if (rawLyrics == null || rawLyrics.isEmpty()) {
            lyricLoadFuture = AsyncLyricsParser.findInternalLyricsAsync(this, this.currentTrackEntity.getPath())
                .thenAccept(lyrics -> {
                    if (lyrics != null) {
                         currentTrackEntity.setLyrics(lyrics);
                         displayRawLyrics(lyrics);
                         if (!xime.media.music.lyrics.SmartLyricsRetriever.isWordByWordLrc(lyrics)) {
                             fetchWordByWordOnlineAsync(currentTrackEntity, true);
                         }
                    } else {
                        // Fallback to sidecar file check if internal failed
                        AsyncLyricsParser.findLyricsFileAsync(this.currentTrackEntity.getPath())
                            .thenAccept(file -> {
                                if (file != null) {
                                    AsyncLyricsParser.parseLrcFileAsync(file).thenAccept(this::displayLoadedLyrics);
                                    fetchWordByWordOnlineAsync(currentTrackEntity, true);
                                } else {
                                    fetchWordByWordOnlineAsync(currentTrackEntity, false);
                                }
                            });
                    }
                });
        } else {
            displayRawLyrics(rawLyrics);
            if (!xime.media.music.lyrics.SmartLyricsRetriever.isWordByWordLrc(rawLyrics)) {
                fetchWordByWordOnlineAsync(currentTrackEntity, true);
            }
        }
    }

    private void fetchWordByWordOnlineAsync(TrackEntity target, boolean hadLocal) {
        if (target == null || target.getTitle() == null || target.getTitle().trim().isEmpty()) {
            if (!hadLocal) runOnUiThread(() -> showLoading(false));
            return;
        }
        if (!xime.media.music.lyrics.LyricsSystem.isSmartRetrievalEnabled(this)) {
            if (!hadLocal) runOnUiThread(() -> showLoading(false));
            return;
        }
        CompletableFuture.runAsync(() -> {
            try {
                int durationSec = (int) (target.getDuration() / 1000L);
                String fetched = xime.media.music.lyrics.SmartLyricsRetriever.fetchLyrics(
                        target.getTitle(), target.getArtist(), target.getAlbum(), durationSec);
                if (fetched != null && !fetched.trim().isEmpty()) {
                    if (!hadLocal || xime.media.music.lyrics.SmartLyricsRetriever.isWordByWordLrc(fetched)) {
                        if (target.equals(this.currentTrackEntity)) {
                            target.setLyrics(fetched);
                            displayRawLyrics(fetched);
                            return;
                        }
                    }
                }
            } catch (Throwable ignored) {}
            if (!hadLocal) runOnUiThread(() -> showLoading(false));
        });
    }

    private void displayRawLyrics(String rawLyrics) {
        Lyrics tempSphere = new Lyrics();
        tempSphere.parse(rawLyrics);
        displayLoadedLyrics(convertToMusifyModel(tempSphere.getLines()));
    }

    private List<LyricLine> convertToMusifyModel(List<Lyrics.LyricLine> alignedLyrics) {
        List<LyricLine> converted = new java.util.ArrayList<>();
        for (Lyrics.LyricLine al : alignedLyrics) {
            LyricLine ml = new LyricLine(al.time, al.time + al.duration, al.text);
            List<LyricLine.Word> mWords = new java.util.ArrayList<>();
            for (Lyrics.LyricLine.Word aw : al.words) {
                mWords.add(new LyricLine.Word(aw.text, aw.startTime, aw.duration, aw.charStart, aw.charEnd));
            }
            ml.setWords(mWords);
            converted.add(ml);
        }
        return converted;
    }

    private void displayLoadedLyrics(List<LyricLine> loadedLyrics) {
        runOnUiThread(() -> {
            this.lyrics = loadedLyrics;
            displayLyrics();
            showLoading(false);
            // Reset scroll to top when new lyrics are displayed (e.g. track changed)
            if (this.rvLyrics != null) {
                this.rvLyrics.scrollToPosition(0);
            }
        });
    }

    private void tryFallbackToExternalLyrics() {
        AsyncLyricsParser.findLyricsFileAsync(this.currentTrackEntity.getPath())
            .thenCompose(file -> file != null ? AsyncLyricsParser.parseLrcFileAsync(file) : CompletableFuture.completedFuture(null))
            .thenAccept(loadedLyrics -> displayLoadedLyrics((List<LyricLine>) loadedLyrics))
            .exceptionally(throwable -> {
                displayLoadedLyrics(null);
                return null;
            });
    }

    private void displayLyrics() {
        if (this.lyrics == null || this.lyrics.isEmpty()) {
            this.rvLyrics.setVisibility(View.GONE);
            this.layoutNoLyrics.setVisibility(View.VISIBLE);
            this.btnEditLyrics.setText("Add Lyrics");
        } else {
            this.rvLyrics.setVisibility(View.VISIBLE);
            this.layoutNoLyrics.setVisibility(View.GONE);
            this.btnEditLyrics.setText("Edit");
            this.lyricsAdapter.setLyrics(this.lyrics);
        }
    }

    private void showLoading(boolean show) {
        this.progressLoading.setVisibility(show ? View.VISIBLE : View.GONE);
        this.rvLyrics.setVisibility((show || this.lyrics == null || this.lyrics.isEmpty()) ? View.GONE : View.VISIBLE);
        this.layoutNoLyrics.setVisibility((show || (this.lyrics != null && !this.lyrics.isEmpty())) ? View.GONE : View.VISIBLE);
    }

    private void startLyricsUpdate() {
        this.updateHandler = new Handler(Looper.getMainLooper());
        this.updateRunnable = new Runnable() {
            @Override
            public void run() {
                updateLyricsHighlight();
                updateHandler.postDelayed(this, 16); // 60fps for smoother word-sync
            }
        };
        this.updateHandler.post(this.updateRunnable);
    }

    private void updateLyricsHighlight() {
        if (this.lyrics == null || this.lyrics.isEmpty() || this.musicViewModel == null) return;
        
        // Step 5: Drive UI loop with precise AudioTrack position
        long pos = 0;
        if (musicViewModel.getMusicBinder() != null) {
            pos = musicViewModel.getMusicBinder().getService().musicSphere.getPrecisePositionMs();
        } else {
            Long lPos = this.musicViewModel.getCurrentPosition().getValue();
            if (lPos != null) pos = lPos;
        }

        // Filter out stale pre-seek positions while audio track settles
        if (this.pendingSeekTime >= 0) {
            long now = android.os.SystemClock.elapsedRealtime();
            if (now < this.seekSuppressUntil) {
                if (Math.abs(pos - this.pendingSeekTime) > 1200) {
                    pos = this.pendingSeekTime; // Keep at seek target during transition
                } else {
                    this.pendingSeekTime = -1;
                }
            } else {
                this.pendingSeekTime = -1;
            }
        }

        // Update current time in adapter for word-level sync
        this.lyricsAdapter.setCurrentTime(pos);

        int activeIndex = AsyncLyricsParser.findActiveLyricIndex(this.lyrics, pos);
        if (activeIndex != -1 && activeIndex != this.lyricsAdapter.getHighlightedPosition()) {
            this.lyricsAdapter.setHighlightedPosition(activeIndex);
            if (this.isAutoScrollEnabled && !this.isUserScrolling) {
                scrollToActiveLine(activeIndex);
            }
        }
    }

    private void scrollToActiveLine(int index) {
        RecyclerView.LayoutManager lm = rvLyrics.getLayoutManager();
        if (!(lm instanceof androidx.recyclerview.widget.LinearLayoutManager)) return;

        androidx.recyclerview.widget.LinearSmoothScroller smoothScroller = new androidx.recyclerview.widget.LinearSmoothScroller(this) {
            @Override
            protected int getVerticalSnapPreference() {
                return androidx.recyclerview.widget.LinearSmoothScroller.SNAP_TO_START;
            }

            @Override
            public int calculateDyToMakeVisible(View view, int snapPreference) {
                final RecyclerView.LayoutManager layoutManager = getLayoutManager();
                if (layoutManager == null) return super.calculateDyToMakeVisible(view, snapPreference);
                
                int viewTop = layoutManager.getDecoratedTop(view);
                int viewHeight = layoutManager.getDecoratedMeasuredHeight(view);
                int viewCenter = viewTop + viewHeight / 2;
                int containerCenter = (layoutManager.getHeight() - layoutManager.getPaddingTop() - layoutManager.getPaddingBottom()) / 2 + layoutManager.getPaddingTop();
                return viewCenter - containerCenter;
            }
        };
        smoothScroller.setTargetPosition(index);
        lm.startSmoothScroll(smoothScroller);
    }

    private void openLyricsEditor() {
        Toast.makeText(this, "Lyrics editor coming soon!", Toast.LENGTH_SHORT).show();
    }

    private void showLyricsMenu() {
        if (this.btnMenu == null) return;
        xime.ui.menu.BlurPopupMenu popup = new xime.ui.menu.BlurPopupMenu(this, this.btnMenu);
        popup.getMenuInflater().inflate(R.menu.menu_lyrics, popup.getMenu());
        popup.setOnMenuItemClickListener(this::onOptionsItemSelected);
        popup.show();
    }

    @Override
    public void onLyricClick(LyricLine lyricLine, int position) {
        onLyricWordClick(lyricLine, position, lyricLine.getStartTime());
    }

    @Override
    public void onLyricWordClick(LyricLine lyricLine, int position, long seekTimeMs) {
        if (this.musicViewModel != null && seekTimeMs >= 0) {
            this.pendingSeekTime = seekTimeMs;
            this.seekSuppressUntil = android.os.SystemClock.elapsedRealtime() + 450;
            this.musicViewModel.seekTo((int) seekTimeMs);
            this.lyricsAdapter.setCurrentTime(seekTimeMs);
            int activeIndex = AsyncLyricsParser.findActiveLyricIndex(this.lyrics, seekTimeMs);
            if (activeIndex != -1) {
                this.lyricsAdapter.setHighlightedPosition(activeIndex);
                if (this.isAutoScrollEnabled) {
                    scrollToActiveLine(activeIndex);
                }
            }
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_lyrics, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_reload_metadata) {
            forceReloadFromMetadata();
            return true;
        }
        if (id == R.id.action_search_online || id == R.id.action_import_lyrics || id == R.id.action_export_lyrics) {
            Toast.makeText(this, "Feature coming soon!", Toast.LENGTH_SHORT).show();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void forceReloadFromMetadata() {
        if (this.currentTrackEntity == null) return;
        showLoading(true);
        
        // When forcing reload, we bypass the DB cache and go straight to file
        AsyncLyricsParser.findInternalLyricsAsync(this, this.currentTrackEntity.getPath())
            .thenAccept(lyricsStr -> {
                if (lyricsStr != null && !lyricsStr.isEmpty()) {
                    currentTrackEntity.setLyrics(lyricsStr);
                    MetadataManager.getInstance(this).syncMetadataWithFile(this, currentTrackEntity);
                    AsyncLyricsParser.parseLyricsStringAsync(lyricsStr)
                        .thenAccept(this::displayLoadedLyrics);
                    runOnUiThread(() -> Toast.makeText(this, "Metadata refreshed", Toast.LENGTH_SHORT).show());
                } else {
                    // If no internal, try external file again
                    AsyncLyricsParser.findLyricsFileAsync(this.currentTrackEntity.getPath())
                        .thenCompose(file -> file != null ? AsyncLyricsParser.parseLrcFileAsync(file) : CompletableFuture.completedFuture(null))
                        .thenAccept(loadedLyrics -> {
                            if (loadedLyrics != null && !loadedLyrics.isEmpty()) {
                                displayLoadedLyrics(loadedLyrics);
                                runOnUiThread(() -> Toast.makeText(this, "Lyrics reloaded from file", Toast.LENGTH_SHORT).show());
                            } else {
                                runOnUiThread(() -> {
                                    showLoading(false);
                                    Toast.makeText(this, "No lyrics found", Toast.LENGTH_SHORT).show();
                                });
                            }
                        });
                }
            })
            .exceptionally(throwable -> {
                runOnUiThread(() -> showLoading(false));
                return null;
            });
    }

    private void startWatchingLyrics(String path) {
        stopWatchingLyrics();
        if (path == null || path.isEmpty()) return;

        File musicFile = new File(path);
        File parentDir = musicFile.getParentFile();
        if (parentDir == null || !parentDir.exists()) return;

        final String musicFileName = musicFile.getName();
        final int lastDot = musicFileName.lastIndexOf('.');
        final String baseName = lastDot > 0 ? musicFileName.substring(0, lastDot) : musicFileName;

        lyricFileObserver = new FileObserver(parentDir.getAbsolutePath(), 
                FileObserver.MODIFY | FileObserver.CREATE | FileObserver.MOVED_TO) {
            @Override
            public void onEvent(int event, @Nullable String name) {
                if (name == null) return;
                if (name.equals(musicFileName) || 
                    name.equalsIgnoreCase(baseName + ".lrc") || 
                    name.equalsIgnoreCase(baseName + ".txt")) {
                    
                    android.util.Log.d("LyricsActivity", "Lyrics change detected: " + name);
                    runOnUiThread(() -> {
                        // Use the existing force reload logic but without the Toast unless desired
                        forceReloadFromMetadata();
                    });
                }
            }
        };
        lyricFileObserver.startWatching();
    }

    private void stopWatchingLyrics() {
        if (lyricFileObserver != null) {
            lyricFileObserver.stopWatching();
            lyricFileObserver = null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (this.animatedGradientBackground != null) {
            this.animatedGradientBackground.setAnimating(true);
        }
        IntentFilter filter = new IntentFilter();
        filter.addAction("com.xasm.elarion.musify.PLAYBACK_STATE_CHANGED");
        filter.addAction("com.xasm.elarion.musify.TRACK_CHANGED");
        ContextCompat.registerReceiver(this, this.playbackReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (this.animatedGradientBackground != null) {
            this.animatedGradientBackground.setAnimating(false);
        }
        try { unregisterReceiver(this.playbackReceiver); } catch (Exception ignored) {}
    }

    @Override
    protected void onDestroy() {
        stopWatchingLyrics();
        if (this.updateHandler != null && this.updateRunnable != null) {
            this.updateHandler.removeCallbacks(this.updateRunnable);
        }
        super.onDestroy();
    }
    @Override public boolean isMediaPlayerVisible() { return true; }
}

