package com.xoeris.android.app.musify.fragment;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.cardview.widget.CardView;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.chip.ChipGroup;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.activity.MainActivity;
import com.xoeris.android.app.musify.utils.DownloadNotificationHelper;
import com.xoeris.android.app.musify.utils.MusicDownloader;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import xime.ui.bar.SearchBar;
import xime.ui.common.Button;
import xime.ui.common.Chip;
import xime.ui.fragment.Fragment;
import xime.ui.layout.CardLayout;
import xime.ui.layout.FlowLayout;
import xime.ui.menu.SubHeaderMenu;

/**
 * Download fragment matching LyricsManagerFragment's exact SubHeaderMenu layouting
 * (SearchBar synced with MainActivity HeaderAction, ChipGroup filters, action Button,
 * flexible spacer, and count label) inside ReflectLayout + FlowLayout, with Seal-style
 * VideoCardV2 download task cards.
 */
public class DownloadFragment extends Fragment {

    private static final int COLOR_YELLOW = 0xFF2F7BFF;
    private static final int COLOR_CARD_BG = 0x1AFFFFFF;
    private static final int COLOR_TEXT_MUTED = 0x99FFFFFF;

    private enum Filter { ALL, DOWNLOADING, FINISHED, FAILED, CANCELED }
    private static Filter currentFilter = Filter.ALL;

    private static class TaskItem {
        MusicDownloader.Track track;
        MusicDownloader.Options options;
        String statusText = "Queued";
        int progress = 0;
        boolean isRunning = true;
        boolean isCompleted = false;
        boolean isFailed = false;
        boolean isCanceled = false;
        volatile boolean cancelRequested = false;
        java.util.concurrent.Future<?> future = null;
        File downloadedFile = null;
        View cardView;
        ProgressBar progressBar;
        TextView statusLabel;
        TextView badgeView;
    }

    private static final ExecutorService searchPool = Executors.newSingleThreadExecutor();
    private static final ExecutorService downloadPool = Executors.newFixedThreadPool(3);
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private final Handler ui = UI;
    private static final List<TaskItem> taskList = new ArrayList<>();
    private static boolean tasksLoadedFromPrefs = false;
    private static final String TASKS_PREFS_NAME = "musify_download_tasks";
    private static java.lang.ref.WeakReference<DownloadFragment> activeFragment = new java.lang.ref.WeakReference<>(null);
    private static String lastSearchHeader = "";
    private static MusicDownloader.Track lastHeroTrack = null;
    private static final List<MusicDownloader.Track> lastSearchTracks = new ArrayList<>();
    private Runnable pendingSearch;

    private SearchBar searchControl;
    private ChipGroup filterChipGroup;
    private Chip chipAll, chipDownloading, chipFinished, chipFailed, chipCanceled;
    private Button optionsButton;
    private Button retryAllButton;
    private xime.ui.view.TextView tvTotalTasks;

    private static final String PREFS_NAME = "musify_download_options";
    private int defaultQuality = 0;
    private String defaultAudioFormat = "default";
    private String defaultConvertFormat = "mp3";
    private boolean defaultSaveCover = true;
    private boolean defaultSaveLrc = true;
    private boolean defaultEmbedLyrics = true;
    private boolean defaultUseAria2c = true;
    private boolean defaultDownloadPlaylist = true;
    private boolean defaultCommandMode = false;
    private String defaultCustomArgs = "";
    private LinearLayout searchResultsContainer;
    private LinearLayout taskCardsContainer;
    private TextView emptyStateView;
    private TextView resultsHeader;
    private TextView tasksHeader;

    private void loadOptionsFromPrefs(Context c) {
        if (c == null) return;
        android.content.SharedPreferences sp = c.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        defaultQuality = sp.getInt("quality", 0);
        defaultAudioFormat = sp.getString("audio_format", "default");
        MusicDownloader.migrateToOriginalAudio(sp);
        defaultConvertFormat = sp.getString("convert_format", "none");
        defaultSaveCover = sp.getBoolean("save_cover", true);
        defaultSaveLrc = sp.getBoolean("save_lrc", true);
        defaultEmbedLyrics = sp.getBoolean("embed_lyrics", true);
        defaultUseAria2c = sp.getBoolean("use_aria2c", true);
        defaultDownloadPlaylist = sp.getBoolean("download_playlist", true);
        defaultCommandMode = sp.getBoolean("command_mode", false);
        defaultCustomArgs = sp.getString("custom_args", "");
    }

    private void saveOptionsToPrefs(Context c) {
        if (c == null) return;
        c.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putInt("quality", defaultQuality)
                .putString("audio_format", defaultAudioFormat)
                .putString("convert_format", defaultConvertFormat)
                .putBoolean("save_cover", defaultSaveCover)
                .putBoolean("save_lrc", defaultSaveLrc)
                .putBoolean("embed_lyrics", defaultEmbedLyrics)
                .putBoolean("use_aria2c", defaultUseAria2c)
                .putBoolean("download_playlist", defaultDownloadPlaylist)
                .putBoolean("command_mode", defaultCommandMode)
                .putString("custom_args", defaultCustomArgs)
                .apply();
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_download, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        activeFragment = new java.lang.ref.WeakReference<>(this);
        Context ctx = requireContext();
        loadOptionsFromPrefs(ctx);
        loadPersistedTasksIfNeeded(ctx.getApplicationContext());

        resultsHeader = view.findViewById(R.id.headerSearchResults);
        tasksHeader = view.findViewById(R.id.headerTasks);
        searchResultsContainer = view.findViewById(R.id.searchResultsContainer);
        taskCardsContainer = view.findViewById(R.id.taskCardsContainer);
        emptyStateView = view.findViewById(R.id.emptyTasksView);

        setupSubHeader(view);
        setupSearchListeners();
        restoreSearchPreview(ctx);
        restoreTaskCards(ctx);
        searchPool.execute(() -> MusicDownloader.initYtDlp(ctx.getApplicationContext()));

        FlowLayout scrollView = view.findViewById(R.id.nestedScrollView);
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).onFragmentAttached(
                    "Download", scrollView != null ? scrollView : view, this.searchControl);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        activeFragment = new java.lang.ref.WeakReference<>(this);
        if (getContext() != null && taskCardsContainer != null) {
            if (taskCardsContainer.getChildCount() != taskList.size()) {
                restoreTaskCards(requireContext());
            } else {
                applyFilterToTasks();
            }
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (activeFragment.get() == this) {
            activeFragment.clear();
        }
        for (TaskItem item : taskList) {
            item.cardView = null;
            item.progressBar = null;
            item.statusLabel = null;
            item.badgeView = null;
        }
    }

    private static synchronized void persistTasks(Context appCtx) {
        if (appCtx == null) return;
        if (com.xoeris.android.app.musify.utils.DownloadSettings.load(appCtx).incognito) return;
        try {
            com.google.gson.JsonArray arr = new com.google.gson.JsonArray();
            int limit = Math.min(taskList.size(), 500);
            for (int i = 0; i < limit; i++) {
                TaskItem it = taskList.get(i);
                if (it.track == null) continue;
                com.google.gson.JsonObject o = new com.google.gson.JsonObject();
                o.addProperty("id", it.track.id);
                o.addProperty("provider", it.track.provider);
                o.addProperty("title", it.track.title);
                o.addProperty("artist", it.track.artist);
                o.addProperty("album", it.track.album);
                o.addProperty("artworkUrl", it.track.artworkUrl);
                o.addProperty("sourceUrl", it.track.sourceUrl);
                o.addProperty("duration", it.track.durationSeconds);
                o.addProperty("statusText", it.statusText);
                o.addProperty("progress", it.progress);
                o.addProperty("isRunning", it.isRunning);
                o.addProperty("isCompleted", it.isCompleted);
                o.addProperty("isFailed", it.isFailed);
                o.addProperty("isCanceled", it.isCanceled);
                if (it.downloadedFile != null) o.addProperty("file", it.downloadedFile.getAbsolutePath());
                arr.add(o);
            }
            appCtx.getSharedPreferences(TASKS_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putString("tasks_json", arr.toString()).apply();
        } catch (Exception ignored) { }
    }

    private static synchronized void loadPersistedTasksIfNeeded(Context appCtx) {
        if (tasksLoadedFromPrefs || appCtx == null) return;
        tasksLoadedFromPrefs = true;
        if (!taskList.isEmpty()) return;
        try {
            String raw = appCtx.getSharedPreferences(TASKS_PREFS_NAME, Context.MODE_PRIVATE)
                    .getString("tasks_json", null);
            if (raw == null || raw.isEmpty()) return;
            com.google.gson.JsonArray arr = com.google.gson.JsonParser.parseString(raw).getAsJsonArray();
            for (com.google.gson.JsonElement el : arr) {
                if (!el.isJsonObject()) continue;
                com.google.gson.JsonObject o = el.getAsJsonObject();
                TaskItem it = new TaskItem();
                MusicDownloader.Track t = new MusicDownloader.Track();
                t.id = o.has("id") ? o.get("id").getAsString() : "";
                t.provider = o.has("provider") ? o.get("provider").getAsString() : "";
                t.title = o.has("title") ? o.get("title").getAsString() : "";
                t.artist = o.has("artist") ? o.get("artist").getAsString() : "";
                t.album = o.has("album") ? o.get("album").getAsString() : "";
                t.artworkUrl = o.has("artworkUrl") ? o.get("artworkUrl").getAsString() : "";
                t.sourceUrl = o.has("sourceUrl") ? o.get("sourceUrl").getAsString() : "";
                t.durationSeconds = o.has("duration") ? o.get("duration").getAsInt() : 0;
                it.track = t;
                it.statusText = o.has("statusText") ? o.get("statusText").getAsString() : "Queued";
                it.progress = o.has("progress") ? o.get("progress").getAsInt() : 0;
                it.isCompleted = o.has("isCompleted") && o.get("isCompleted").getAsBoolean();
                it.isFailed = o.has("isFailed") && o.get("isFailed").getAsBoolean();
                it.isCanceled = o.has("isCanceled") && o.get("isCanceled").getAsBoolean();
                boolean wasRunning = o.has("isRunning") && o.get("isRunning").getAsBoolean();
                // Tasks that were mid-download when the process died become retryable Canceled tasks
                if (wasRunning && !it.isCompleted && !it.isFailed && !it.isCanceled) {
                    it.isRunning = false;
                    it.isCanceled = true;
                    it.statusText = "Interrupted (tap Retry)";
                } else {
                    it.isRunning = false;
                }
                if (o.has("file") && !o.get("file").isJsonNull()) {
                    it.downloadedFile = new File(o.get("file").getAsString());
                }
                taskList.add(it);
            }
        } catch (Exception ignored) { }
    }

    private void restoreSearchPreview(Context c) {
        if (searchResultsContainer == null || resultsHeader == null) return;
        searchResultsContainer.removeAllViews();
        if (lastHeroTrack != null) {
            resultsHeader.setText(TextUtils.isEmpty(lastSearchHeader) ? "Link Preview" : lastSearchHeader);
            searchResultsContainer.addView(buildHeroUrlPreviewCard(lastHeroTrack));
        } else if (!lastSearchTracks.isEmpty()) {
            resultsHeader.setText(TextUtils.isEmpty(lastSearchHeader)
                    ? ("Search Results (" + lastSearchTracks.size() + ")") : lastSearchHeader);
            for (MusicDownloader.Track t : lastSearchTracks) {
                searchResultsContainer.addView(buildSearchResultItem(t));
            }
        }
    }

    /**
     * Configures XIME SubHeaderMenu exactly like LyricsManagerFragment:
     * top spacer, toolbar height, SearchBar, ChipGroup, action Button, flexible spacer, count TextView.
     */
    private void setupSubHeader(View view) {
        SubHeaderMenu mha = view.findViewById(R.id.downloadSubHeader);
        if (mha == null) return;

        mha.setTopSpacer(dp(100));
        if (getActivity() instanceof MainActivity) {
            mha.setToolbarHeight(((MainActivity) getActivity()).getHeaderAction().getCollapsedHeight());
        }
        this.searchControl = mha.getSearchControl();

        this.filterChipGroup = new ChipGroup(requireContext());
        this.filterChipGroup.setSingleLine(true);
        this.filterChipGroup.setSelectionRequired(true);
        this.filterChipGroup.setSingleSelection(true);
        this.filterChipGroup.setChipSpacingHorizontal(dp(8));

        int idAll = View.generateViewId();
        int idDownloading = View.generateViewId();
        int idFinished = View.generateViewId();
        int idFailed = View.generateViewId();
        int idCanceled = View.generateViewId();

        this.chipAll = addChip(this.filterChipGroup, idAll, "All", currentFilter == Filter.ALL);
        this.chipDownloading = addChip(this.filterChipGroup, idDownloading, "Downloading", currentFilter == Filter.DOWNLOADING);
        this.chipFinished = addChip(this.filterChipGroup, idFinished, "Finished", currentFilter == Filter.FINISHED);
        this.chipFailed = addChip(this.filterChipGroup, idFailed, "Failed", currentFilter == Filter.FAILED);
        this.chipCanceled = addChip(this.filterChipGroup, idCanceled, "Canceled", currentFilter == Filter.CANCELED);
        mha.addChipGroup(this.filterChipGroup);

        this.optionsButton = new Button(requireContext());
        this.optionsButton.setText("Options");
        this.optionsButton.setIconResource(R.drawable.ic_filter);
        this.optionsButton.setOnClickListener(v -> showDownloadOptionsSheet(null, null));
        mha.addActionView(this.optionsButton);

        Button pasteLinkBtn = new Button(requireContext());
        pasteLinkBtn.setText("Paste Link");
        pasteLinkBtn.setOnClickListener(v -> pasteClipboardLink());
        mha.addActionView(pasteLinkBtn);

        this.retryAllButton = new Button(requireContext());
        this.retryAllButton.setText("Retry All");
        this.retryAllButton.setVisibility(View.GONE);
        this.retryAllButton.setOnClickListener(v -> retryAllFailedOrCanceled());
        mha.addActionView(this.retryAllButton);

        mha.addFlexibleSpacer();

        this.tvTotalTasks = new xime.ui.view.TextView(requireContext());
        this.tvTotalTasks.setText("0 tasks");
        this.tvTotalTasks.setAlpha(0.7f);
        mha.addActionView(this.tvTotalTasks);

        this.chipAll.setOnClickListener(v -> selectFilter(Filter.ALL));
        this.chipDownloading.setOnClickListener(v -> selectFilter(Filter.DOWNLOADING));
        this.chipFinished.setOnClickListener(v -> selectFilter(Filter.FINISHED));
        this.chipFailed.setOnClickListener(v -> selectFilter(Filter.FAILED));
        this.chipCanceled.setOnClickListener(v -> selectFilter(Filter.CANCELED));

        this.filterChipGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds != null && !checkedIds.isEmpty()) {
                int id = checkedIds.get(0);
                if (id == idDownloading) selectFilter(Filter.DOWNLOADING);
                else if (id == idFinished) selectFilter(Filter.FINISHED);
                else if (id == idFailed) selectFilter(Filter.FAILED);
                else if (id == idCanceled) selectFilter(Filter.CANCELED);
                else selectFilter(Filter.ALL);
            }
        });
    }

    private void selectFilter(Filter f) {
        currentFilter = f;
        if (chipAll != null) { chipAll.setChecked(f == Filter.ALL); updateChipStyle(chipAll); }
        if (chipDownloading != null) { chipDownloading.setChecked(f == Filter.DOWNLOADING); updateChipStyle(chipDownloading); }
        if (chipFinished != null) { chipFinished.setChecked(f == Filter.FINISHED); updateChipStyle(chipFinished); }
        if (chipFailed != null) { chipFailed.setChecked(f == Filter.FAILED); updateChipStyle(chipFailed); }
        if (chipCanceled != null) { chipCanceled.setChecked(f == Filter.CANCELED); updateChipStyle(chipCanceled); }
        applyFilterToTasks();
    }

    private void setupSearchListeners() {
        final SearchBar.OnSearchListener listener = new SearchBar.OnSearchListener() {
            @Override
            public void onSearchChanged(String text) {
                String q = text != null ? text.trim() : "";
                if (pendingSearch != null) ui.removeCallbacks(pendingSearch);
                if (q.isEmpty()) {
                    lastHeroTrack = null;
                    lastSearchTracks.clear();
                    lastSearchHeader = "";
                    resultsHeader.setVisibility(View.GONE);
                    searchResultsContainer.removeAllViews();
                    return;
                }
                pendingSearch = () -> runSearch(q);
                ui.postDelayed(pendingSearch, isDirectLink(q) ? 50 : 450);
            }

            @Override
            public void onSearchCleared() {
                if (pendingSearch != null) ui.removeCallbacks(pendingSearch);
                lastHeroTrack = null;
                lastSearchTracks.clear();
                lastSearchHeader = "";
                resultsHeader.setVisibility(View.GONE);
                searchResultsContainer.removeAllViews();
            }
        };
        if (this.searchControl != null) this.searchControl.setOnSearchListener(listener);
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).getHeaderAction().setOnSearchListener(listener);
        }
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

    private void updateChipStyle(Chip chip) {
        if (chip == null) return;
        chip.setChipBackgroundColorResource(R.color.chip_background_color);
        chip.setTextColor(ContextCompat.getColorStateList(requireContext(), R.color.chip_text_color));
        chip.setChipIconTintResource(android.R.color.black);
        chip.setChipStrokeWidth(chip.isChecked() ? 0 : dp(1));
        chip.setChipStrokeColorResource(R.color.musify_text_secondary);
    }

    private MusicDownloader.Options createDefaultOptions() {
        MusicDownloader.Options o = new MusicDownloader.Options();
        o.quality = defaultQuality;
        o.audioFormat = defaultAudioFormat;
        o.convertFormat = defaultConvertFormat;
        o.saveCover = defaultSaveCover;
        o.saveLrc = defaultSaveLrc;
        o.embedLyrics = defaultEmbedLyrics;
        o.fetchLyrics = defaultSaveLrc || defaultEmbedLyrics;
        o.useAria2c = defaultUseAria2c;
        o.downloadPlaylist = defaultDownloadPlaylist;
        o.customArgs = defaultCommandMode ? defaultCustomArgs : "";
        return o;
    }

    private void triggerDownloadWithSavedOptions(MusicDownloader.Track t) {
        Context c = requireContext();
        com.xoeris.android.app.musify.utils.DownloadSettings ds = com.xoeris.android.app.musify.utils.DownloadSettings.load(c);
        if (ds.configureBeforeDownload && !TextUtils.isEmpty(t.sourceUrl)) {
            showDownloadOptionsSheet(t.sourceUrl, t);
            return;
        }
        MusicDownloader.Options opts = createDefaultOptions();
        if (!TextUtils.isEmpty(t.sourceUrl) && MusicDownloader.isPlaylistUrl(t.sourceUrl) && opts.downloadPlaylist) {
            fetchAndShowPlaylistPicker(t.sourceUrl, opts);
        } else {
            startDownload(t, opts);
            Toast.makeText(c, "Download queued: " + t.title, Toast.LENGTH_SHORT).show();
        }
    }

    private void restoreTaskCards(Context c) {
        if (taskCardsContainer == null) return;
        taskCardsContainer.removeAllViews();
        for (TaskItem item : taskList) {
            View card = buildTaskCard(c, item);
            item.cardView = card;
            taskCardsContainer.addView(card);
        }
        applyFilterToTasks();
    }

    private void applyFilterToTasks() {
        int visibleCount = 0;
        int retryableCount = 0;
        for (TaskItem item : taskList) {
            if (item.isFailed || item.isCanceled) retryableCount++;
            boolean visible;
            switch (currentFilter) {
                case DOWNLOADING:
                    visible = item.isRunning && !item.isCompleted && !item.isFailed && !item.isCanceled;
                    break;
                case FINISHED:
                    visible = item.isCompleted;
                    break;
                case FAILED:
                    visible = item.isFailed;
                    break;
                case CANCELED:
                    visible = item.isCanceled;
                    break;
                case ALL:
                default:
                    visible = true;
                    break;
            }
            if (item.cardView != null) {
                item.cardView.setVisibility(visible ? View.VISIBLE : View.GONE);
            }
            if (visible) visibleCount++;
        }

        // Only show search/link preview section on the "All" tab; dedicated status tabs show ONLY those tasks
        boolean hasPreview = lastHeroTrack != null || !lastSearchTracks.isEmpty();
        boolean showPreview = (currentFilter == Filter.ALL) && hasPreview;
        if (resultsHeader != null) resultsHeader.setVisibility(showPreview ? View.VISIBLE : View.GONE);
        if (searchResultsContainer != null) searchResultsContainer.setVisibility(showPreview ? View.VISIBLE : View.GONE);

        if (tasksHeader != null) {
            switch (currentFilter) {
                case DOWNLOADING: tasksHeader.setText("Downloading"); break;
                case FINISHED: tasksHeader.setText("Finished"); break;
                case FAILED: tasksHeader.setText("Failed"); break;
                case CANCELED: tasksHeader.setText("Canceled"); break;
                case ALL:
                default: tasksHeader.setText("Tasks"); break;
            }
        }
        if (emptyStateView != null) {
            if (visibleCount == 0) {
                switch (currentFilter) {
                    case DOWNLOADING: emptyStateView.setText("No active downloads."); break;
                    case FINISHED: emptyStateView.setText("No finished downloads yet."); break;
                    case FAILED: emptyStateView.setText("No failed downloads."); break;
                    case CANCELED: emptyStateView.setText("No canceled downloads."); break;
                    case ALL:
                    default: emptyStateView.setText("No download tasks yet.\nUse the search bar above to find songs or paste a URL."); break;
                }
                emptyStateView.setVisibility(View.VISIBLE);
            } else {
                emptyStateView.setVisibility(View.GONE);
            }
        }
        if (tvTotalTasks != null) {
            tvTotalTasks.setText(visibleCount == 1 ? "1 task" : visibleCount + " tasks");
        }
        if (retryAllButton != null) {
            if (retryableCount > 0) {
                retryAllButton.setVisibility(View.VISIBLE);
                retryAllButton.setText("Retry (" + retryableCount + ")");
            } else {
                retryAllButton.setVisibility(View.GONE);
            }
        }
    }

    private void retryAllFailedOrCanceled() {
        Context c = getContext();
        if (c == null) return;
        Context appCtx = c.getApplicationContext();
        int count = 0;
        for (TaskItem item : taskList) {
            if (item.isFailed || item.isCanceled) {
                retryTask(appCtx, item);
                count++;
            }
        }
        if (count > 0) {
            Toast.makeText(c, "Retrying " + count + " download(s)", Toast.LENGTH_SHORT).show();
        }
    }

    private void cancelTask(Context appCtx, TaskItem item) {
        if (!item.isRunning) return;
        item.cancelRequested = true;
        item.isRunning = false;
        item.isCanceled = true;
        item.isFailed = false;
        item.statusText = "Canceled";
        if (item.future != null) {
            item.future.cancel(true);
        }
        if (item.badgeView != null) {
            item.badgeView.setText("CANCELED");
            item.badgeView.setTextColor(0xFFFF9800);
        }
        if (item.statusLabel != null) item.statusLabel.setText("  •  Canceled");
        if (item.progressBar != null) item.progressBar.setVisibility(View.GONE);
        persistTasks(appCtx);
        applyFilterToTasks();
        updateDownloadNotification(appCtx, item.track.title, "Canceled", 0, true);
    }

    private void retryTask(Context appCtx, TaskItem item) {
        MusicDownloader.Options opts = createDefaultOptions();
        item.options = opts;
        item.cancelRequested = false;
        item.isRunning = true;
        item.isCompleted = false;
        item.isFailed = false;
        item.isCanceled = false;
        item.progress = 0;
        item.statusText = "Queued";
        if (item.badgeView != null) {
            item.badgeView.setText("ACTIVE");
            item.badgeView.setTextColor(COLOR_YELLOW);
        }
        if (item.statusLabel != null) item.statusLabel.setText("  •  Queued");
        if (item.progressBar != null) {
            item.progressBar.setVisibility(View.VISIBLE);
            item.progressBar.setProgress(0);
        }
        persistTasks(appCtx);
        applyFilterToTasks();
        updateDownloadNotification(appCtx, item.track.title, "Queued", 0, true);
        submitTask(appCtx, item, opts);
    }

    private void runSearch(String q) {
        if (q.isEmpty()) return;

        resultsHeader.setVisibility(View.VISIBLE);
        resultsHeader.setText("Searching \"" + q + "\"...");
        searchResultsContainer.removeAllViews();

        searchPool.execute(() -> {
            if (isDirectLink(q)) {
                MusicDownloader.Track resolved = MusicDownloader.resolveUrl(q);
                ui.post(() -> {
                    lastHeroTrack = resolved;
                    lastSearchTracks.clear();
                    if (MusicDownloader.isSpotifyUrl(q)) {
                        lastSearchHeader = MusicDownloader.isPlaylistUrl(q)
                                ? "Spotify Playlist"
                                : "Spotify → YouTube Music";
                    } else {
                        lastSearchHeader = MusicDownloader.isPlaylistUrl(q) ? "Playlist Link" : "Link Preview";
                    }
                    DownloadFragment active = activeFragment.get();
                    if (active == null || !active.isAdded()) return;
                    active.restoreSearchPreview(active.requireContext());
                    active.applyFilterToTasks();
                });
                return;
            }
            List<MusicDownloader.Track> found = MusicDownloader.search(q);

            ui.post(() -> {
                lastHeroTrack = null;
                lastSearchTracks.clear();
                lastSearchTracks.addAll(found);
                lastSearchHeader = found.isEmpty()
                        ? ("No tracks found for \"" + q + "\"")
                        : ("Search Results (" + found.size() + ")");
                DownloadFragment active = activeFragment.get();
                if (active == null || !active.isAdded()) return;
                if (found.isEmpty()) {
                    active.searchResultsContainer.removeAllViews();
                    active.resultsHeader.setText(lastSearchHeader);
                    active.resultsHeader.setVisibility(currentFilter == Filter.ALL ? View.VISIBLE : View.GONE);
                } else {
                    active.restoreSearchPreview(active.requireContext());
                    active.applyFilterToTasks();
                }
            });
        });
    }

    private static String formatDuration(int sec) {
        if (sec <= 0) return "";
        int h = sec / 3600;
        int m = (sec % 3600) / 60;
        int s = sec % 60;
        if (h > 0) return String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(java.util.Locale.US, "%d:%02d", m, s);
    }

    /**
     * Builds Seal's 16:9 hero preview card when a direct URL is pasted:
     * full-width 16:9 thumbnail with bottom-right duration pill, bold title,
     * uploader/artist subtitle, download button, and bottom accent bar.
     */
    private View buildHeroUrlPreviewCard(MusicDownloader.Track t) {
        Context c = requireContext();

        CardView card = new CardView(c);
        card.setRadius(dp(16));
        card.setCardElevation(0);
        card.setCardBackgroundColor(COLOR_CARD_BG);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.setMargins(0, dp(4), 0, dp(8));
        card.setLayoutParams(clp);

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);

        // 16:9 Thumbnail container with bottom-right duration pill
        int widthPx = getResources().getDisplayMetrics().widthPixels - dp(32);
        int heightPx = Math.max(dp(180), (int) (widthPx * 9f / 16f));

        FrameLayout thumbBox = new FrameLayout(c);
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(0xFF121214);
        if (!TextUtils.isEmpty(t.artworkUrl)) {
            Glide.with(c).load(t.artworkUrl)
                    .centerCrop()
                    .placeholder(R.drawable.ic_music_note)
                    .error(R.drawable.ic_music_note)
                    .into(iv);
        } else {
            iv.setImageResource(R.drawable.ic_music_note);
        }
        thumbBox.addView(iv, new FrameLayout.LayoutParams(-1, heightPx));

        String dur = formatDuration(t.durationSeconds);
        String pillText = dur.isEmpty() ? t.provider : (t.provider + " · " + dur);
        if (!pillText.isEmpty()) {
            TextView pill = new TextView(c);
            pill.setText(pillText);
            pill.setTextSize(11);
            pill.setTextColor(Color.WHITE);
            pill.setTypeface(pill.getTypeface(), android.graphics.Typeface.BOLD);
            pill.setPadding(dp(8), dp(3), dp(8), dp(3));
            android.graphics.drawable.GradientDrawable pillBg = new android.graphics.drawable.GradientDrawable();
            pillBg.setColor(0xB3000000);
            pillBg.setCornerRadius(dp(6));
            pill.setBackground(pillBg);
            FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
            plp.setMargins(dp(10), dp(10), dp(10), dp(10));
            thumbBox.addView(pill, plp);
        }
        root.addView(thumbBox, new LinearLayout.LayoutParams(-1, heightPx));

        // Info + Download action row
        LinearLayout infoRow = new LinearLayout(c);
        infoRow.setOrientation(LinearLayout.HORIZONTAL);
        infoRow.setGravity(Gravity.CENTER_VERTICAL);
        infoRow.setPadding(dp(14), dp(12), dp(14), dp(12));

        LinearLayout textCol = new LinearLayout(c);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView tvTitle = new TextView(c);
        tvTitle.setText(t.title);
        tvTitle.setTextSize(15);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTypeface(tvTitle.getTypeface(), android.graphics.Typeface.BOLD);
        tvTitle.setMaxLines(2);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(tvTitle);

        TextView tvArtist = new TextView(c);
        tvArtist.setText(t.artist.isEmpty() ? t.provider : t.artist);
        tvArtist.setTextSize(12);
        tvArtist.setTextColor(COLOR_TEXT_MUTED);
        tvArtist.setSingleLine(true);
        tvArtist.setEllipsize(TextUtils.TruncateAt.END);
        tvArtist.setPadding(0, dp(3), 0, 0);
        textCol.addView(tvArtist);

        infoRow.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1f));

        CardView dlBtn = new CardView(c);
        dlBtn.setRadius(dp(20));
        dlBtn.setCardBackgroundColor(COLOR_YELLOW);
        dlBtn.setCardElevation(0);
        ImageView dlIcon = new ImageView(c);
        dlIcon.setImageResource(R.drawable.ic_file_download);
        dlIcon.setColorFilter(Color.BLACK);
        dlIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        dlIcon.setPadding(dp(8), dp(8), dp(8), dp(8));
        dlBtn.addView(dlIcon, new FrameLayout.LayoutParams(dp(40), dp(40)));
        dlBtn.setOnClickListener(v -> triggerDownloadWithSavedOptions(t));
        LinearLayout.LayoutParams dlLp = new LinearLayout.LayoutParams(dp(40), dp(40));
        dlLp.setMarginStart(dp(10));
        infoRow.addView(dlBtn, dlLp);

        root.addView(infoRow);

        // Bottom accent strip (matching Seal's bottom bar)
        View accentStrip = new View(c);
        accentStrip.setBackgroundColor(COLOR_YELLOW);
        root.addView(accentStrip, new LinearLayout.LayoutParams(-1, dp(3)));

        card.addView(root);
        card.setOnClickListener(v -> triggerDownloadWithSavedOptions(t));
        return card;
    }

    private void pasteClipboardLink() {
        Context c = getContext();
        if (c == null) return;
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip()) {
            Toast.makeText(c, "Clipboard is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        ClipData clip = cm.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) {
            Toast.makeText(c, "Clipboard is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        CharSequence raw = clip.getItemAt(0).coerceToText(c);
        String text = raw != null ? raw.toString().trim() : "";
        if (text.isEmpty()) {
            Toast.makeText(c, "Clipboard is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        if (this.searchControl != null) {
            this.searchControl.setQuery(text);
        }
        if (MusicDownloader.isSpotifyUrl(text)) {
            Toast.makeText(c, "Spotify link detected — matching on YouTube Music...", Toast.LENGTH_SHORT).show();
        }
        runSearch(text);
    }

    private static boolean isDirectLink(String q) {
        if (q == null) return false;
        return q.startsWith("http://") || q.startsWith("https://") || MusicDownloader.isSpotifyUrl(q);
    }

    private View buildSearchResultItem(MusicDownloader.Track t) {
        Context c = requireContext();

        CardView card = new CardView(c);
        card.setRadius(dp(12));
        card.setCardElevation(0);
        card.setCardBackgroundColor(0x0EFFFFFF);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.setMargins(0, dp(4), 0, dp(4));
        card.setLayoutParams(clp);

        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(10), dp(10), dp(10));

        CardView thumbCard = new CardView(c);
        thumbCard.setRadius(dp(8));
        thumbCard.setCardElevation(0);
        thumbCard.setCardBackgroundColor(0x33000000);
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (!TextUtils.isEmpty(t.artworkUrl)) {
            Glide.with(c).load(t.artworkUrl)
                    .transform(new CenterCrop(), new RoundedCorners(dp(8)))
                    .placeholder(R.drawable.ic_music_note)
                    .error(R.drawable.ic_music_note)
                    .into(iv);
        } else {
            iv.setImageResource(R.drawable.ic_music_note);
        }
        thumbCard.addView(iv, new FrameLayout.LayoutParams(dp(44), dp(44)));
        row.addView(thumbCard);

        LinearLayout info = new LinearLayout(c);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(12), 0, dp(8), 0);

        TextView tvTitle = new TextView(c);
        tvTitle.setText(t.title);
        tvTitle.setTextSize(13);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTypeface(tvTitle.getTypeface(), android.graphics.Typeface.BOLD);
        tvTitle.setSingleLine(true);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvTitle);

        TextView tvSub = new TextView(c);
        String sub = t.subtitle() + (t.provider.isEmpty() ? "" : "  •  " + t.provider);
        tvSub.setText(sub);
        tvSub.setTextSize(11);
        tvSub.setTextColor(COLOR_TEXT_MUTED);
        tvSub.setSingleLine(true);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvSub);

        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

        CardView dlBtn = new CardView(c);
        dlBtn.setRadius(dp(16));
        dlBtn.setCardBackgroundColor(COLOR_YELLOW);
        dlBtn.setCardElevation(0);
        ImageView dlIcon = new ImageView(c);
        dlIcon.setImageResource(R.drawable.ic_file_download);
        dlIcon.setColorFilter(Color.BLACK);
        dlIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        dlIcon.setPadding(dp(6), dp(6), dp(6), dp(6));
        dlBtn.addView(dlIcon, new FrameLayout.LayoutParams(dp(32), dp(32)));
        dlBtn.setOnClickListener(v -> triggerDownloadWithSavedOptions(t));
        row.addView(dlBtn);

        card.addView(row);
        return card;
    }

    private void startDownload(MusicDownloader.Track t) {
        startDownload(t, createDefaultOptions());
    }

    private void updateDownloadNotification(Context appCtx, String activeTitle, String stage, int pct, boolean force) {
        if (!com.xoeris.android.app.musify.utils.DownloadSettings.load(appCtx).downloadNotification) return;
        int running = 0, completed = 0, failed = 0;
        for (TaskItem ti : taskList) {
            if (ti.isRunning) running++;
            else if (ti.isCompleted) completed++;
            else if (ti.isFailed) failed++;
        }
        int total = running + completed + failed;
        if (running > 0) {
            DownloadNotificationHelper.updateProgress(appCtx, activeTitle, stage, pct, completed, failed, total, force);
        } else if (total > 0) {
            DownloadNotificationHelper.showFinished(appCtx, completed, failed, total, activeTitle);
        }
    }

    private void startDownload(MusicDownloader.Track t, MusicDownloader.Options o) {
        Context c = requireContext();
        final Context appCtx = c.getApplicationContext();

        TaskItem item = new TaskItem();
        item.track = t;
        item.options = o;

        View card = buildTaskCard(c, item);
        item.cardView = card;
        taskList.add(0, item);
        taskCardsContainer.addView(card, 0);

        emptyStateView.setVisibility(View.GONE);
        persistTasks(appCtx);
        applyFilterToTasks();
        updateDownloadNotification(appCtx, t.title, "Queued", 0, true);
        submitTask(appCtx, item, o);
    }

    private static void dispatchActiveFilter() {
        DownloadFragment f = activeFragment.get();
        if (f != null && f.isAdded()) {
            f.applyFilterToTasks();
        }
    }

    private void submitTask(Context appCtx, TaskItem item, MusicDownloader.Options o) {
        MusicDownloader.Track t = item.track;
        item.future = downloadPool.submit(() -> {
            if (item.cancelRequested || Thread.currentThread().isInterrupted()) return;
            try {
                File f = MusicDownloader.download(appCtx, t, o, (progress, stage) -> UI.post(() -> {
                    if (item.cancelRequested) return;
                    item.progress = progress;
                    item.statusText = stage;
                    if (item.progressBar != null) item.progressBar.setProgress(progress);
                    if (item.statusLabel != null) item.statusLabel.setText("  •  " + stage);
                    updateDownloadNotification(appCtx, t.title, stage, progress, false);
                }));

                if (item.cancelRequested) return;
                item.downloadedFile = f;
                item.isRunning = false;
                item.isCompleted = true;
                item.isFailed = false;
                item.isCanceled = false;
                item.statusText = "Completed";
                persistTasks(appCtx);

                android.media.MediaScannerConnection.scanFile(
                        appCtx,
                        new String[]{f.getPath()},
                        null,
                        null
                );

                UI.post(() -> {
                    if (item.statusLabel != null) item.statusLabel.setText("  •  " + f.getName());
                    if (item.badgeView != null) {
                        item.badgeView.setText("DONE");
                        item.badgeView.setTextColor(COLOR_YELLOW);
                    }
                    if (item.progressBar != null) {
                        item.progressBar.setProgress(100);
                        item.progressBar.setVisibility(View.GONE);
                    }
                    dispatchActiveFilter();
                    updateDownloadNotification(appCtx, t.title, "Completed", 100, true);
                });
            } catch (Exception e) {
                if (item.cancelRequested || Thread.currentThread().isInterrupted()) return;
                item.isRunning = false;
                item.isFailed = true;
                item.isCanceled = false;
                item.statusText = "Failed: " + e.getMessage();
                persistTasks(appCtx);
                UI.post(() -> {
                    if (item.statusLabel != null) item.statusLabel.setText("  •  " + e.getMessage());
                    if (item.badgeView != null) {
                        item.badgeView.setText("ERROR");
                        item.badgeView.setTextColor(0xFFFF3B30);
                    }
                    if (item.progressBar != null) item.progressBar.setVisibility(View.GONE);
                    dispatchActiveFilter();
                    updateDownloadNotification(appCtx, t.title, item.statusText, 0, true);
                });
            }
        });
    }

    private View buildTaskCard(Context c, TaskItem item) {
        CardView card = new CardView(c);
        card.setRadius(dp(16));
        card.setCardElevation(0);
        card.setCardBackgroundColor(COLOR_CARD_BG);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.setMargins(0, dp(6), 0, dp(6));
        card.setLayoutParams(clp);

        LinearLayout cardLayout = new LinearLayout(c);
        cardLayout.setOrientation(LinearLayout.VERTICAL);
        cardLayout.setPadding(dp(12), dp(12), dp(12), dp(12));

        LinearLayout topRow = new LinearLayout(c);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        CardView thumbCard = new CardView(c);
        thumbCard.setRadius(dp(10));
        thumbCard.setCardElevation(0);
        thumbCard.setCardBackgroundColor(0x33000000);
        ImageView ivThumb = new ImageView(c);
        ivThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (!TextUtils.isEmpty(item.track.artworkUrl)) {
            Glide.with(c).load(item.track.artworkUrl)
                    .transform(new CenterCrop(), new RoundedCorners(dp(10)))
                    .placeholder(R.drawable.ic_music_note)
                    .error(R.drawable.ic_music_note)
                    .into(ivThumb);
        } else {
            ivThumb.setImageResource(R.drawable.ic_music_note);
        }
        thumbCard.addView(ivThumb, new FrameLayout.LayoutParams(dp(54), dp(54)));
        topRow.addView(thumbCard);

        LinearLayout info = new LinearLayout(c);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(12), 0, dp(8), 0);

        TextView tvTitle = new TextView(c);
        tvTitle.setText(item.track.title);
        tvTitle.setTextSize(13);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTypeface(tvTitle.getTypeface(), android.graphics.Typeface.BOLD);
        tvTitle.setSingleLine(true);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvTitle);

        TextView tvSub = new TextView(c);
        String sub = item.track.subtitle();
        if (sub.isEmpty()) sub = item.track.provider;
        tvSub.setText(sub);
        tvSub.setTextSize(11);
        tvSub.setTextColor(COLOR_TEXT_MUTED);
        tvSub.setSingleLine(true);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvSub);

        LinearLayout badgeRow = new LinearLayout(c);
        badgeRow.setOrientation(LinearLayout.HORIZONTAL);
        badgeRow.setGravity(Gravity.CENTER_VERTICAL);
        badgeRow.setPadding(0, dp(4), 0, 0);

        TextView badge = new TextView(c);
        if (item.isCompleted) {
            badge.setText("DONE");
            badge.setTextColor(COLOR_YELLOW);
        } else if (item.isFailed) {
            badge.setText("ERROR");
            badge.setTextColor(0xFFFF3B30);
        } else if (item.isCanceled) {
            badge.setText("CANCELED");
            badge.setTextColor(0xFFFF9800);
        } else {
            badge.setText("ACTIVE");
            badge.setTextColor(COLOR_YELLOW);
        }
        badge.setTextSize(10);
        badge.setTypeface(badge.getTypeface(), android.graphics.Typeface.BOLD);
        badgeRow.addView(badge);
        item.badgeView = badge;

        item.statusLabel = new TextView(c);
        String displayStatus = item.isCompleted && item.downloadedFile != null
                ? item.downloadedFile.getName()
                : item.statusText;
        item.statusLabel.setText("  •  " + displayStatus);
        item.statusLabel.setTextSize(10);
        item.statusLabel.setTextColor(COLOR_TEXT_MUTED);
        item.statusLabel.setSingleLine(true);
        item.statusLabel.setEllipsize(TextUtils.TruncateAt.END);
        badgeRow.addView(item.statusLabel);

        info.addView(badgeRow);
        topRow.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageView moreBtn = new ImageView(c);
        moreBtn.setImageResource(R.drawable.ic_more_vert);
        moreBtn.setColorFilter(COLOR_TEXT_MUTED);
        moreBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        moreBtn.setPadding(dp(6), dp(6), dp(6), dp(6));
        moreBtn.setOnClickListener(v -> showTaskMenu(v, item));
        topRow.addView(moreBtn, new LinearLayout.LayoutParams(dp(36), dp(36)));

        cardLayout.addView(topRow);

        ProgressBar pb = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setProgress(item.progress);
        pb.setVisibility((item.isCompleted || item.isFailed || item.isCanceled) ? View.GONE : View.VISIBLE);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(-1, dp(4));
        pblp.setMargins(0, dp(8), 0, dp(2));
        cardLayout.addView(pb, pblp);
        item.progressBar = pb;

        card.addView(cardLayout);
        return card;
    }

    private void showTaskMenu(View anchor, TaskItem item) {
        Context c = requireContext();
        xime.ui.menu.BlurPopupMenu popup = new xime.ui.menu.BlurPopupMenu(c, anchor);

        if (item.isRunning) {
            popup.getMenu().add(0, 7, 0, "Cancel");
        }
        if (item.isCompleted && item.downloadedFile != null && item.downloadedFile.exists()) {
            popup.getMenu().add(0, 1, 1, "Open File");
            popup.getMenu().add(0, 2, 2, "Share File");
        }
        popup.getMenu().add(0, 3, 3, "Copy Title");
        if (!TextUtils.isEmpty(item.track.sourceUrl)) {
            popup.getMenu().add(0, 4, 4, "Copy URL");
        }
        if (item.isFailed || item.isCanceled) {
            popup.getMenu().add(0, 5, 5, "Retry");
        } else if (item.isCompleted) {
            popup.getMenu().add(0, 5, 5, "Redownload");
        }
        popup.getMenu().add(0, 6, 6, "Remove");

        popup.setOnMenuItemClickListener(mi -> {
            switch (mi.getItemId()) {
                case 7:
                    cancelTask(c.getApplicationContext(), item);
                    return true;
                case 1:
                    if (item.downloadedFile != null && item.downloadedFile.exists()) {
                        try {
                            Intent intent = new Intent(Intent.ACTION_VIEW);
                            Uri uri = FileProvider.getUriForFile(c, c.getPackageName() + ".provider", item.downloadedFile);
                            intent.setDataAndType(uri, "audio/*");
                            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivity(intent);
                        } catch (Exception ex) {
                            Toast.makeText(c, "Cannot open: " + ex.getMessage(), Toast.LENGTH_SHORT).show();
                        }
                    }
                    return true;
                case 2:
                    if (item.downloadedFile != null && item.downloadedFile.exists()) {
                        try {
                            Intent share = new Intent(Intent.ACTION_SEND);
                            Uri uri = FileProvider.getUriForFile(c, c.getPackageName() + ".provider", item.downloadedFile);
                            share.setType("audio/*");
                            share.putExtra(Intent.EXTRA_STREAM, uri);
                            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivity(Intent.createChooser(share, "Share Audio"));
                        } catch (Exception ex) {
                            Toast.makeText(c, "Cannot share: " + ex.getMessage(), Toast.LENGTH_SHORT).show();
                        }
                    }
                    return true;
                case 3:
                    copyToClipboard(c, item.track.title);
                    Toast.makeText(c, "Title copied", Toast.LENGTH_SHORT).show();
                    return true;
                case 4:
                    copyToClipboard(c, item.track.sourceUrl);
                    Toast.makeText(c, "URL copied", Toast.LENGTH_SHORT).show();
                    return true;
                case 5:
                    retryTask(c.getApplicationContext(), item);
                    return true;
                case 6:
                    taskList.remove(item);
                    if (item.cardView != null && taskCardsContainer != null) {
                        taskCardsContainer.removeView(item.cardView);
                    }
                    persistTasks(c.getApplicationContext());
                    applyFilterToTasks();
                    return true;
            }
            return false;
        });
        popup.show();
    }

    private void copyToClipboard(Context c, String text) {
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Musify", text));
        }
    }

    // ── Seal-style Configure Before Download & Playlist Picker (Musify Dark + Yellow Theme) ──

    private void showConfigureDownloadSheet(String url, MusicDownloader.Track preview) {
        showDownloadOptionsSheet(url, preview);
    }

    /**
     * Unified Download Options & Configure Before Download glass bottom sheet.
     * When url/preview are null (opened from Options button), edits and persists defaults with a Done button.
     * When url/preview are provided (opened from a track/link card), edits, persists, and starts download.
     */
    private void showDownloadOptionsSheet(@Nullable String url, @Nullable MusicDownloader.Track preview) {
        if (!isAdded()) return;
        Context c = requireContext();
        final boolean isDownloadAction = url != null && preview != null;
        BottomSheetDialog sheet = new BottomSheetDialog(c, R.style.CustomBottomSheetDialogTheme);

        MusicDownloader.Options opts = createDefaultOptions();
        opts.downloadPlaylist = isDownloadAction && MusicDownloader.isPlaylistUrl(url);

        View sheetRoot = LayoutInflater.from(c).inflate(R.layout.dialog_configure_download, null);
        LinearLayout root = sheetRoot.findViewById(R.id.downloadSheetContent);

        // Drag handle
        View handle = new View(c);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setColor(0x44FFFFFF);
        handleBg.setCornerRadius(dp(3));
        handle.setBackground(handleBg);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(40), dp(4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = dp(16);
        root.addView(handle, hlp);

        // Title + subtitle
        TextView title = new TextView(c);
        title.setText(isDownloadAction ? "Configure before download" : "Download options");
        title.setTextSize(20);
        title.setTextColor(Color.WHITE);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(title);

        TextView sub = new TextView(c);
        sub.setText(isDownloadAction ? "Adjust this download" : "Quality, format, and metadata settings");
        sub.setTextSize(13);
        sub.setTextColor(COLOR_TEXT_MUTED);
        sub.setGravity(Gravity.CENTER_HORIZONTAL);
        sub.setPadding(0, dp(4), 0, dp(16));
        root.addView(sub);

        // Section: Download type (Audio | Commands)
        root.addView(sectionLabel(c, "Download type"));
        LinearLayout typeRow = new LinearLayout(c);
        typeRow.setOrientation(LinearLayout.HORIZONTAL);
        typeRow.setPadding(0, dp(6), 0, dp(12));

        TextView btnAudio = pillToggle(c, (!defaultCommandMode ? "✓  " : "") + "Audio", !defaultCommandMode);
        TextView btnCmd = pillToggle(c, (defaultCommandMode ? "✓  " : "") + "Commands", defaultCommandMode);
        LinearLayout.LayoutParams tlp1 = new LinearLayout.LayoutParams(0, dp(40), 1f);
        tlp1.rightMargin = dp(8);
        typeRow.addView(btnAudio, tlp1);
        typeRow.addView(btnCmd, new LinearLayout.LayoutParams(0, dp(40), 1f));
        root.addView(typeRow);

        EditText customCmdInput = new EditText(c);
        customCmdInput.setHint("Custom yt-dlp args (e.g. --audio-format flac)");
        customCmdInput.setText(defaultCustomArgs);
        customCmdInput.setTextColor(Color.WHITE);
        customCmdInput.setHintTextColor(COLOR_TEXT_MUTED);
        customCmdInput.setTextSize(13);
        customCmdInput.setVisibility(defaultCommandMode ? View.VISIBLE : View.GONE);
        customCmdInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(0xFF22222A);
        inputBg.setCornerRadius(dp(10));
        customCmdInput.setBackground(inputBg);
        root.addView(customCmdInput);

        btnAudio.setOnClickListener(v -> {
            defaultCommandMode = false;
            saveOptionsToPrefs(c);
            stylePill(btnAudio, "✓  Audio", true);
            stylePill(btnCmd, "Commands", false);
            customCmdInput.setVisibility(View.GONE);
        });
        btnCmd.setOnClickListener(v -> {
            defaultCommandMode = true;
            saveOptionsToPrefs(c);
            stylePill(btnAudio, "Audio", false);
            stylePill(btnCmd, "✓  Commands", true);
            customCmdInput.setVisibility(View.VISIBLE);
        });

        // Section: Audio quality
        root.addView(sectionLabel(c, "Audio quality"));
        String[] qualities = {"Best available (only when converting)", "320 kbps", "256 kbps", "192 kbps", "128 kbps"};
        xime.ui.common.Dropdown spQuality = new xime.ui.common.Dropdown(c);
        spQuality.setItems(qualities);
        spQuality.setSelection(Math.max(0, Math.min(qualities.length - 1, opts.quality)));
        spQuality.setOnItemSelectedListener((pos, item) -> {
            opts.quality = pos;
            defaultQuality = pos;
            saveOptionsToPrefs(c);
        });
        LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(-1, -2);
        splp.topMargin = dp(4);
        splp.bottomMargin = dp(12);
        root.addView(spQuality, splp);

        // Section: Format preference (Audio format | Convert to ...)
        root.addView(sectionLabel(c, "Format preference"));
        LinearLayout fmtRow = new LinearLayout(c);
        fmtRow.setOrientation(LinearLayout.HORIZONTAL);
        fmtRow.setPadding(0, dp(6), 0, dp(12));

        TextView btnAudioFmt = actionChip(c, opts.audioFormat.equals("default") ? "Audio format" : "Format: " + opts.audioFormat.toUpperCase());
        TextView btnConvert = actionChip(c, opts.convertFormat.equals("none") ? "Unconverted" : "Convert to " + opts.convertFormat);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        flp.rightMargin = dp(8);
        fmtRow.addView(btnAudioFmt, flp);
        fmtRow.addView(btnConvert, new LinearLayout.LayoutParams(0, dp(40), 1f));
        root.addView(fmtRow);

        btnAudioFmt.setOnClickListener(v -> showAudioFormatDialog(c, opts, () -> {
            defaultAudioFormat = opts.audioFormat;
            defaultQuality = Math.max(0, Math.min(qualities.length - 1, opts.quality));
            spQuality.setSelection(defaultQuality);
            saveOptionsToPrefs(c);
            btnAudioFmt.setText(opts.audioFormat.equals("default") ? "Audio format" : "Format: " + opts.audioFormat.toUpperCase());
        }));
        btnConvert.setOnClickListener(v -> showConvertFormatDialog(c, opts, () -> {
            defaultConvertFormat = opts.convertFormat;
            saveOptionsToPrefs(c);
            btnConvert.setText(opts.convertFormat.equals("none") ? "Unconverted" : "Convert to " + opts.convertFormat);
        }));

        // Section: Additional settings (horizontally scrollable toggle pills)
        root.addView(sectionLabel(c, "Additional settings"));
        HorizontalScrollView hsv = new HorizontalScrollView(c);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout chipsRow = new LinearLayout(c);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setPadding(0, dp(6), 0, dp(16));

        TextView chPlaylist = pillToggle(c, (defaultDownloadPlaylist ? "✓ " : "") + "Download playlist", defaultDownloadPlaylist);
        TextView chCover = pillToggle(c, (opts.saveCover ? "✓ " : "") + "Cover Art", opts.saveCover);
        TextView chEmbedLyrics = pillToggle(c, (opts.embedLyrics ? "✓ " : "") + "Embed lyrics", opts.embedLyrics);
        TextView chLrc = pillToggle(c, (opts.saveLrc ? "✓ " : "") + ".lrc File", opts.saveLrc);
        TextView chAria = pillToggle(c, (opts.useAria2c ? "✓ " : "") + "aria2c", opts.useAria2c);

        addSpacedChip(chipsRow, chPlaylist);
        addSpacedChip(chipsRow, chCover);
        addSpacedChip(chipsRow, chEmbedLyrics);
        addSpacedChip(chipsRow, chLrc);
        addSpacedChip(chipsRow, chAria);
        hsv.addView(chipsRow);
        root.addView(hsv);

        chPlaylist.setOnClickListener(v -> {
            defaultDownloadPlaylist = !defaultDownloadPlaylist;
            opts.downloadPlaylist = defaultDownloadPlaylist;
            saveOptionsToPrefs(c);
            stylePill(chPlaylist, (defaultDownloadPlaylist ? "✓ " : "") + "Download playlist", defaultDownloadPlaylist);
        });

        chCover.setOnClickListener(v -> {
            opts.saveCover = !opts.saveCover;
            defaultSaveCover = opts.saveCover;
            saveOptionsToPrefs(c);
            stylePill(chCover, (opts.saveCover ? "✓ " : "") + "Cover Art", opts.saveCover);
        });
        chEmbedLyrics.setOnClickListener(v -> {
            opts.embedLyrics = !opts.embedLyrics;
            defaultEmbedLyrics = opts.embedLyrics;
            opts.fetchLyrics = opts.saveLrc || opts.embedLyrics;
            saveOptionsToPrefs(c);
            stylePill(chEmbedLyrics, (opts.embedLyrics ? "✓ " : "") + "Embed lyrics", opts.embedLyrics);
        });
        chLrc.setOnClickListener(v -> {
            opts.saveLrc = !opts.saveLrc;
            defaultSaveLrc = opts.saveLrc;
            opts.fetchLyrics = opts.saveLrc || opts.embedLyrics;
            saveOptionsToPrefs(c);
            stylePill(chLrc, (opts.saveLrc ? "✓ " : "") + ".lrc File", opts.saveLrc);
        });
        chAria.setOnClickListener(v -> {
            opts.useAria2c = !opts.useAria2c;
            defaultUseAria2c = opts.useAria2c;
            saveOptionsToPrefs(c);
            stylePill(chAria, (opts.useAria2c ? "✓ " : "") + "aria2c", opts.useAria2c);
        });

        // Bottom buttons
        LinearLayout btnBar = new LinearLayout(c);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END);
        btnBar.setPadding(0, dp(6), 0, 0);

        if (isDownloadAction) {
            TextView btnCancel = pillToggle(c, "Cancel", false);
            TextView btnDownload = new TextView(c);
            btnDownload.setText("✓  Download");
            btnDownload.setTextColor(Color.BLACK);
            btnDownload.setTextSize(14);
            btnDownload.setTypeface(btnDownload.getTypeface(), android.graphics.Typeface.BOLD);
            btnDownload.setGravity(Gravity.CENTER);
            btnDownload.setPadding(dp(22), dp(10), dp(22), dp(10));
            GradientDrawable dlBg = new GradientDrawable();
            dlBg.setColor(COLOR_YELLOW);
            dlBg.setCornerRadius(dp(22));
            btnDownload.setBackground(dlBg);

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(110), dp(42));
            clp.rightMargin = dp(10);
            btnBar.addView(btnCancel, clp);
            btnBar.addView(btnDownload, new LinearLayout.LayoutParams(dp(140), dp(42)));

            btnCancel.setOnClickListener(v -> sheet.dismiss());
            btnDownload.setOnClickListener(v -> {
                defaultCustomArgs = customCmdInput.getText() != null ? customCmdInput.getText().toString().trim() : "";
                saveOptionsToPrefs(c);
                opts.customArgs = defaultCommandMode ? defaultCustomArgs : "";
                sheet.dismiss();
                if (opts.downloadPlaylist) {
                    fetchAndShowPlaylistPicker(url, opts);
                } else {
                    startDownload(preview, opts);
                    Toast.makeText(c, "Download queued: " + preview.title, Toast.LENGTH_SHORT).show();
                }
            });
        } else {
            TextView btnDone = pillToggle(c, "Done", true);
            btnDone.setOnClickListener(v -> {
                defaultCustomArgs = customCmdInput.getText() != null ? customCmdInput.getText().toString().trim() : "";
                saveOptionsToPrefs(c);
                sheet.dismiss();
            });
            btnBar.addView(btnDone, new LinearLayout.LayoutParams(dp(116), dp(42)));
        }
        root.addView(btnBar);

        sheet.setContentView(sheetRoot);
        sheet.setOnShowListener(d -> {
            View bs = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bs != null) {
                bs.setBackgroundResource(android.R.color.transparent);
                bs.setElevation(0f);
            }
            if (sheet.getWindow() != null && getActivity() != null && getActivity().getWindow() != null) {
                xime.ui.utils.Window.applyGlassToPanel(sheet.getWindow().getDecorView(), getActivity().getWindow().getDecorView());
            }
        });
        sheet.show();
    }

    private Dialog createGlassDialog(Context c, View[] outContentRoot) {
        Dialog d = new Dialog(c);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        View root = LayoutInflater.from(c).inflate(R.layout.dialog_glass_card, null);
        d.setContentView(root);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            d.setOnShowListener(di -> {
                if (d.getWindow() != null && getActivity() != null && getActivity().getWindow() != null) {
                    xime.ui.utils.Window.applyGlassToPanel(d.getWindow().getDecorView(), getActivity().getWindow().getDecorView());
                }
            });
        }
        outContentRoot[0] = root.findViewById(R.id.glassDialogContent);
        return d;
    }

    private void showAudioFormatDialog(Context c, MusicDownloader.Options opts, Runnable onConfirm) {
        String[] formats = {"Not specified (default)", "MP3", "M4A", "OPUS", "FLAC", "WAV"};
        String[] fmtVals = {"default", "mp3", "m4a", "opus", "flac", "wav"};
        String[] qualities = {"Unlimited (Best)", "320 kbps", "256 kbps", "192 kbps", "128 kbps"};

        View[] holder = new View[1];
        Dialog dialog = createGlassDialog(c, holder);
        LinearLayout box = (LinearLayout) holder[0];

        TextView title = new TextView(c);
        title.setText("Audio format");
        title.setTextSize(19);
        title.setTextColor(Color.WHITE);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setPadding(0, 0, 0, dp(14));
        box.addView(title);

        TextView l1 = sectionLabel(c, "Preferred audio format");
        box.addView(l1);

        xime.ui.common.Dropdown spFmt = new xime.ui.common.Dropdown(c);
        spFmt.setItems(formats);
        for (int i = 0; i < fmtVals.length; i++) if (fmtVals[i].equals(opts.audioFormat)) spFmt.setSelection(i);
        box.addView(spFmt);

        TextView l2 = sectionLabel(c, "Audio quality");
        l2.setPadding(0, dp(14), 0, 0);
        box.addView(l2);

        xime.ui.common.Dropdown spQual = new xime.ui.common.Dropdown(c);
        spQual.setItems(qualities);
        spQual.setSelection(Math.max(0, Math.min(qualities.length - 1, opts.quality)));
        box.addView(spQual);

        LinearLayout actions = new LinearLayout(c);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.setPadding(0, dp(18), 0, 0);

        TextView btnCancel = pillToggle(c, "Cancel", false);
        TextView btnConfirm = pillToggle(c, "Confirm", true);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(dp(96), dp(38));
        lp1.rightMargin = dp(8);
        actions.addView(btnCancel, lp1);
        actions.addView(btnConfirm, new LinearLayout.LayoutParams(dp(106), dp(38)));
        box.addView(actions);

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            opts.audioFormat = fmtVals[spFmt.getSelectedIndex()];
            opts.quality = spQual.getSelectedIndex();
            onConfirm.run();
            dialog.dismiss();
        });

        dialog.show();
    }

    private void showConvertFormatDialog(Context c, MusicDownloader.Options opts, Runnable onConfirm) {
        String[] labels = {"Original (best, no re-encode)", "Convert to mp3", "Convert to m4a", "Convert to flac (not lossless, bigger file)", "Convert to opus", "Convert to wav (not lossless, bigger file)"};
        String[] vals = {"none", "mp3", "m4a", "flac", "opus", "wav"};
        int checked = 0;
        for (int i = 0; i < vals.length; i++) if (vals[i].equals(opts.convertFormat)) checked = i;
        final int[] picked = {checked};

        View[] holder = new View[1];
        Dialog dialog = createGlassDialog(c, holder);
        LinearLayout box = (LinearLayout) holder[0];

        TextView title = new TextView(c);
        title.setText("Convert audio format");
        title.setTextSize(19);
        title.setTextColor(Color.WHITE);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        box.addView(title);

        TextView desc = new TextView(c);
        desc.setText("Re-encoding audio files may change quality and file size.");
        desc.setTextSize(12);
        desc.setTextColor(COLOR_TEXT_MUTED);
        desc.setPadding(0, dp(4), 0, dp(12));
        box.addView(desc);

        android.widget.RadioGroup rg = new android.widget.RadioGroup(c);
        for (int i = 0; i < labels.length; i++) {
            android.widget.RadioButton rb = new android.widget.RadioButton(c);
            rb.setId(i + 100);
            rb.setText(labels[i]);
            rb.setTextColor(Color.WHITE);
            rb.setTextSize(14);
            rb.setButtonTintList(ColorStateList.valueOf(COLOR_YELLOW));
            rb.setPadding(dp(8), dp(8), dp(8), dp(8));
            rg.addView(rb);
        }
        rg.check(checked + 100);
        rg.setOnCheckedChangeListener((g, id) -> picked[0] = id - 100);
        box.addView(rg);

        LinearLayout actions = new LinearLayout(c);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.setPadding(0, dp(16), 0, 0);

        TextView btnCancel = pillToggle(c, "Cancel", false);
        TextView btnConfirm = pillToggle(c, "Confirm", true);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(dp(96), dp(38));
        lp1.rightMargin = dp(8);
        actions.addView(btnCancel, lp1);
        actions.addView(btnConfirm, new LinearLayout.LayoutParams(dp(106), dp(38)));
        box.addView(actions);

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            opts.convertFormat = vals[Math.max(0, Math.min(vals.length - 1, picked[0]))];
            onConfirm.run();
            dialog.dismiss();
        });

        dialog.show();
    }

    private void fetchAndShowPlaylistPicker(String url, MusicDownloader.Options opts) {
        if (!isAdded()) return;
        Context c = requireContext();
        View[] holder = new View[1];
        Dialog loading = createGlassDialog(c, holder);
        LinearLayout box = (LinearLayout) holder[0];
        box.setGravity(Gravity.CENTER_HORIZONTAL);

        ProgressBar pb = new ProgressBar(c);
        pb.setIndeterminateTintList(ColorStateList.valueOf(COLOR_YELLOW));
        box.addView(pb);

        TextView title = new TextView(c);
        title.setText("Fetching playlist…");
        title.setTextColor(Color.WHITE);
        title.setTextSize(16);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setPadding(0, dp(12), 0, dp(4));
        box.addView(title);

        TextView msg = new TextView(c);
        msg.setText("Loading tracks via yt-dlp");
        msg.setTextColor(COLOR_TEXT_MUTED);
        msg.setTextSize(13);
        box.addView(msg);

        loading.setCancelable(true);
        loading.show();

        searchPool.execute(() -> {
            MusicDownloader.PlaylistInfo info = MusicDownloader.resolvePlaylistWithInfo(c.getApplicationContext(), url);
            ui.post(() -> {
                try { loading.dismiss(); } catch (Exception ignored) { }
                if (!isAdded()) return;
                if (info.tracks.isEmpty()) {
                    String detail = !TextUtils.isEmpty(info.error) ? (" (" + info.error + ")") : "";
                    Toast.makeText(c, "Could not expand playlist tracks" + detail, Toast.LENGTH_LONG).show();
                    return;
                }
                showPlaylistSelectionDialog(info, opts);
            });
        });
    }

    private void showPlaylistSelectionDialog(MusicDownloader.PlaylistInfo info, MusicDownloader.Options opts) {
        Context c = requireContext();
        BottomSheetDialog dialog = new BottomSheetDialog(c, R.style.CustomBottomSheetDialogTheme);

        View sheetRoot = LayoutInflater.from(c).inflate(R.layout.dialog_configure_download, null);
        LinearLayout root = sheetRoot.findViewById(R.id.downloadSheetContent);
        root.setPadding(0, dp(8), 0, 0);
        int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels * 0.88f);
        View glassBg = sheetRoot.findViewById(R.id.downloadSheetGlassBackground);
        if (glassBg != null) {
            ViewGroup.LayoutParams glp = glassBg.getLayoutParams();
            glp.height = maxHeight;
            glassBg.setLayoutParams(glp);
        }
        ViewGroup.LayoutParams rlp = root.getLayoutParams();
        rlp.height = maxHeight;
        root.setLayoutParams(rlp);

        final boolean[] selected = new boolean[info.tracks.size()];

        // Top bar: X | "Download playlist" / "N selected" | Download
        LinearLayout topBar = new LinearLayout(c);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(14), dp(10), dp(14), dp(10));
        topBar.setBackgroundColor(Color.TRANSPARENT);

        TextView closeBtn = new TextView(c);
        closeBtn.setText("✕");
        closeBtn.setTextSize(20);
        closeBtn.setTextColor(Color.WHITE);
        closeBtn.setPadding(dp(8), dp(4), dp(14), dp(4));
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        topBar.addView(closeBtn);

        TextView headerTitle = new TextView(c);
        headerTitle.setText("Download playlist");
        headerTitle.setTextSize(18);
        headerTitle.setTextColor(Color.WHITE);
        headerTitle.setTypeface(headerTitle.getTypeface(), android.graphics.Typeface.BOLD);
        topBar.addView(headerTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView downloadBtn = new TextView(c);
        downloadBtn.setText("Download");
        downloadBtn.setTextSize(15);
        downloadBtn.setTextColor(COLOR_TEXT_MUTED);
        downloadBtn.setTypeface(downloadBtn.getTypeface(), android.graphics.Typeface.BOLD);
        downloadBtn.setPadding(dp(10), dp(6), dp(8), dp(6));
        topBar.addView(downloadBtn);
        root.addView(topBar);

        TextView subtitle = new TextView(c);
        subtitle.setText("Select tracks to download from \"" + info.title + "\"");
        subtitle.setTextSize(13);
        subtitle.setTextColor(COLOR_TEXT_MUTED);
        subtitle.setPadding(dp(16), dp(10), dp(16), dp(10));
        root.addView(subtitle);

        // Bottom Select All bar (declared early so adapter updates it)
        CheckBox selectAllCb = new CheckBox(c);
        selectAllCb.setText("Select all (" + info.tracks.size() + ")");
        selectAllCb.setTextColor(Color.WHITE);
        selectAllCb.setTextSize(14);
        selectAllCb.setButtonTintList(ColorStateList.valueOf(COLOR_YELLOW));

        Runnable updateHeader = () -> {
            int count = 0;
            for (boolean b : selected) if (b) count++;
            headerTitle.setText(count > 0 ? (count + " selected") : "Download playlist");
            downloadBtn.setTextColor(count > 0 ? COLOR_YELLOW : COLOR_TEXT_MUTED);
            downloadBtn.setEnabled(count > 0);
        };

        RecyclerView rv = new RecyclerView(c);
        rv.setLayoutManager(new LinearLayoutManager(c));
        RecyclerView.Adapter<RecyclerView.ViewHolder> adapter = new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                LinearLayout row = new LinearLayout(parent.getContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12), dp(8), dp(16), dp(8));
                row.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));

                CheckBox cb = new CheckBox(parent.getContext());
                cb.setId(android.R.id.checkbox);
                cb.setButtonTintList(ColorStateList.valueOf(COLOR_YELLOW));
                row.addView(cb);

                CardView thumbCard = new CardView(parent.getContext());
                thumbCard.setRadius(dp(8));
                thumbCard.setCardElevation(0);
                thumbCard.setCardBackgroundColor(0xFF1C1C24);
                ImageView iv = new ImageView(parent.getContext());
                iv.setId(android.R.id.icon);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                thumbCard.addView(iv, new FrameLayout.LayoutParams(dp(84), dp(48)));
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(84), dp(48));
                tlp.leftMargin = dp(6);
                tlp.rightMargin = dp(12);
                row.addView(thumbCard, tlp);

                LinearLayout textCol = new LinearLayout(parent.getContext());
                textCol.setOrientation(LinearLayout.VERTICAL);
                TextView tv1 = new TextView(parent.getContext());
                tv1.setId(android.R.id.text1);
                tv1.setTextColor(Color.WHITE);
                tv1.setTextSize(14);
                tv1.setTypeface(tv1.getTypeface(), android.graphics.Typeface.BOLD);
                tv1.setMaxLines(2);
                tv1.setEllipsize(TextUtils.TruncateAt.END);
                textCol.addView(tv1);

                TextView tv2 = new TextView(parent.getContext());
                tv2.setId(android.R.id.text2);
                tv2.setTextColor(COLOR_TEXT_MUTED);
                tv2.setTextSize(12);
                tv2.setSingleLine(true);
                tv2.setEllipsize(TextUtils.TruncateAt.END);
                textCol.addView(tv2);

                row.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1f));
                return new RecyclerView.ViewHolder(row) {};
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
                MusicDownloader.Track t = info.tracks.get(position);
                CheckBox cb = holder.itemView.findViewById(android.R.id.checkbox);
                ImageView iv = holder.itemView.findViewById(android.R.id.icon);
                TextView tv1 = holder.itemView.findViewById(android.R.id.text1);
                TextView tv2 = holder.itemView.findViewById(android.R.id.text2);

                tv1.setText(t.title);
                tv2.setText(t.artist);
                if (!TextUtils.isEmpty(t.artworkUrl)) {
                    Glide.with(c).load(t.artworkUrl).centerCrop().placeholder(R.drawable.ic_music_note).into(iv);
                } else {
                    iv.setImageResource(R.drawable.ic_music_note);
                }

                cb.setOnCheckedChangeListener(null);
                cb.setChecked(selected[position]);
                View.OnClickListener toggle = v -> {
                    int pos = holder.getBindingAdapterPosition();
                    if (pos == RecyclerView.NO_POSITION) return;
                    selected[pos] = !selected[pos];
                    cb.setChecked(selected[pos]);
                    updateHeader.run();
                };
                holder.itemView.setOnClickListener(toggle);
                cb.setOnClickListener(v -> {
                    int pos = holder.getBindingAdapterPosition();
                    if (pos == RecyclerView.NO_POSITION) return;
                    selected[pos] = cb.isChecked();
                    updateHeader.run();
                });
            }

            @Override
            public int getItemCount() {
                return info.tracks.size();
            }
        };
        rv.setAdapter(adapter);
        root.addView(rv, new LinearLayout.LayoutParams(-1, 0, 1f));

        // Bottom bar
        LinearLayout bottomBar = new LinearLayout(c);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setPadding(dp(12), dp(10), dp(16), dp(14));
        bottomBar.setBackgroundColor(0x33000000);
        bottomBar.addView(selectAllCb, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(bottomBar);

        selectAllCb.setOnCheckedChangeListener((btn, isChecked) -> {
            for (int i = 0; i < selected.length; i++) selected[i] = isChecked;
            adapter.notifyDataSetChanged();
            updateHeader.run();
        });

        downloadBtn.setOnClickListener(v -> {
            int queued = 0;
            for (int i = 0; i < info.tracks.size(); i++) {
                if (selected[i]) {
                    startDownload(info.tracks.get(i), opts);
                    queued++;
                }
            }
            if (queued > 0) {
                Toast.makeText(c, "Queued " + queued + " track(s) from \"" + info.title + "\"", Toast.LENGTH_SHORT).show();
                dialog.dismiss();
            }
        });

        updateHeader.run();
        dialog.setContentView(sheetRoot);
        dialog.setOnShowListener(d -> {
            View bs = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bs != null) {
                bs.setBackgroundResource(android.R.color.transparent);
                bs.setElevation(0f);
                com.google.android.material.bottomsheet.BottomSheetBehavior.from(bs)
                        .setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
            }
            if (dialog.getWindow() != null && getActivity() != null && getActivity().getWindow() != null) {
                xime.ui.utils.Window.applyGlassToPanel(dialog.getWindow().getDecorView(), getActivity().getWindow().getDecorView());
            }
        });
        dialog.show();
    }

    private TextView sectionLabel(Context c, String text) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(12);
        tv.setTextColor(COLOR_YELLOW);
        tv.setTypeface(tv.getTypeface(), android.graphics.Typeface.BOLD);
        return tv;
    }

    private TextView pillToggle(Context c, String text, boolean active) {
        TextView tv = new TextView(c);
        tv.setTextSize(13);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(14), dp(8), dp(14), dp(8));
        stylePill(tv, text, active);
        return tv;
    }

    private void stylePill(TextView tv, String text, boolean active) {
        tv.setText(text);
        tv.setTextColor(active ? Color.BLACK : Color.WHITE);
        tv.setTypeface(null, active ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        GradientDrawable d = new GradientDrawable();
        d.setColor(active ? COLOR_YELLOW : 0xFF23232C);
        d.setCornerRadius(dp(20));
        d.setStroke(active ? 0 : dp(1), 0x33FFFFFF);
        tv.setBackground(d);
    }

    private TextView actionChip(Context c, String text) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(13);
        tv.setTextColor(Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable d = new GradientDrawable();
        d.setColor(0xFF23232C);
        d.setCornerRadius(dp(12));
        d.setStroke(dp(1), 0x33FFFFFF);
        tv.setBackground(d);
        return tv;
    }

    private void addSpacedChip(LinearLayout row, TextView chip) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(36));
        lp.rightMargin = dp(8);
        row.addView(chip, lp);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (pendingSearch != null) ui.removeCallbacks(pendingSearch);
    }
}
