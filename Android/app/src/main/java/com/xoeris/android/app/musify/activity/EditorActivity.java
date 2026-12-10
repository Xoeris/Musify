package com.xoeris.android.app.musify.activity;

import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.ColorUtils;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.RequestOptions;
import com.google.android.material.chip.ChipGroup;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.metadata.MetadataStudioManager;
import com.xoeris.android.app.musify.utils.GlobalMiniPlayerManager;
import com.xoeris.android.app.musify.viewmodel.TrackViewModel;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

import xime.media.Metadata;
import xime.media.MetadataEditor;
import xime.media.entity.TrackEntity;
import xime.media.music.MusicEngine;
import xime.ui.layout.FlowLayout;
import xime.ui.menu.HeaderMenu;
import xime.ui.view.PictureView;

/**
 * Musify Metadata Editor following Metadator's grouped section layout
 * while preserving Musify's XIME design language and accent system.
 */
public class EditorActivity extends BaseActivity implements xime.media.ui.PlayerActivityLifecycleCallbacks.PlayerHost, com.xoeris.android.app.musify.utils.FloatingActionBar.LeaveGuard {

    private static final Pattern LRC_TIMESTAMP = Pattern.compile("\\[\\d{1,2}:\\d{2}(?:\\.\\d{1,3})?]");

    private enum CornerPos {
        SINGLE, TOP, MIDDLE, BOTTOM, TOP_START, TOP_END, BOTTOM_START, BOTTOM_END, MID_START, MID_END
    }

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private MetadataStudioManager studioManager;
    private TrackViewModel trackViewModel;
    private TrackEntity currentTrackEntity;
    private MetadataEditor metadataEditor;

    // Cover state
    private String originalArtPath;
    private Uri pendingArtUri;
    private boolean coverRemoved = false;
    private boolean isPlayingPreview = false;

    // Original values for dirty tracking & per-field undo
    private String origTitle = "", origArtist = "", origAlbum = "", origAlbumArtist = "";
    private String origYear = "", origGenre = "", origTrackNo = "", origTrackCount = "";
    private String origDiscNo = "", origDiscTotal = "", origComposer = "";
    private String origComment = "", origLanguage = "", origLyrics = "";
    private boolean suppressWatchers = false;

    // Views — Header & Cover
    private HeaderMenu headerAction;
    private PictureView editorAlbumArt;
    private xime.ui.view.TextView tvCoverTitle;
    private xime.ui.view.TextView tvCoverArtist;
    private View chipCoverSize;
    private TextView tvCoverSize;
    private TextView chipCoverChanged;
    private View btnChangeArt;
    private ImageView iconChangeArt;
    private TextView tvChangeArt;
    private ImageButton btnFindCoverOnline;
    private ImageButton btnRemoveCover;
    private ImageButton btnRevertCover;
    private ImageButton btnPlayTrack;

    // Views — Needs Attention
    private View attentionCard;
    private View attentionIconBg;
    private ChipGroup attentionChipGroup;

    // Views — Field containers & EditTexts & Undo buttons
    private View rowTitle, rowArtist, rowAlbum, rowAlbumArtist, rowYear, rowGenre;
    private View cellTrackNumber, cellTrackCount, cellDiscNumber, cellDiscTotal;
    private View rowComposer, rowComment, rowLanguage, rowLyrics;
    private EditText editTrackTitle, editTrackArtist, editTrackAlbum, editAlbumArtist;
    private EditText editTrackYear, editTrackGenre, editTrackNumber, editTrackCount;
    private EditText editDiscNumber, editDiscTotal, editTrackComposer;
    private EditText editTrackComment, editTrackLanguage, editTrackLyrics;
    private ImageButton btnUndoTitle, btnUndoArtist, btnUndoAlbum, btnUndoAlbumArtist;
    private ImageButton btnUndoYear, btnUndoGenre, btnUndoTrack, btnUndoDisc;
    private ImageButton btnUndoComposer, btnUndoComment, btnUndoLanguage, btnUndoLyrics;

    // Views — Lyrics helpers
    private View btnFindLyricsInline;
    private ImageView iconFindLyricsInline;
    private TextView tvFindLyricsInline;
    private View chipSyncedLyrics;

    // Views — File Info
    private View fileHeaderRow, tileDuration, tileSize, tileBitrate, tileSampleRate, tileChannels, fileLocationRow;
    private TextView tvFileFormat, tvFileName, tvFileDuration, tvFileSize, tvFileBitrate, tvFileSampleRate, tvFileChannels, tvFileLocation;

    // Views — Floating Toolbar
    private View toolbarPill;
    private ImageButton btnToolbarSearch, btnToolbarLyrics, btnToolbarRevert, btnSaveMetadata;

    private final ActivityResultLauncher<String> artPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    pendingArtUri = uri;
                    coverRemoved = false;
                    loadArtIntoView(uri.toString());
                    probeCoverDimensions(uri.toString());
                    updateCoverUiState();
                    updateDirtyState();
                }
            });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_editor);
        // The editor's toolbar is placed by the player manager, which now accounts for this bar.
        com.xoeris.android.app.musify.utils.FloatingActionBar.addMainNavigation(this, R.id.nav_library, null,
                new android.view.View[]{findViewById(R.id.nestedScrollView)});

        studioManager = new MetadataStudioManager(this);
        trackViewModel = new ViewModelProvider(this).get(TrackViewModel.class);
        if (getIntent() != null) {
            currentTrackEntity = getIntent().getParcelableExtra("trackEntity");
        }

        initViews();
        applyMusifyEditorStyling();
        setupHeader();
        setupListeners();
        setupBackGuard();

        if (currentTrackEntity != null) {
            populateFields();
            populateFileInfo();
        } else {
            showEmptyState();
        }
        setupGlobalMiniPlayer();
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyMusifyEditorStyling();
        final View nestedScrollView = findViewById(R.id.nestedScrollView);
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            if (nestedScrollView instanceof ViewGroup && ((ViewGroup) nestedScrollView).getChildCount() > 0) {
                int totalReservedHeight = GlobalMiniPlayerManager.getTotalReservedHeight(this);
                int toolbarSpace = dpToPx(84);
                int targetOffset = totalReservedHeight + toolbarSpace;
                View content = ((ViewGroup) nestedScrollView).getChildAt(0);
                if (content.getPaddingBottom() != targetOffset) {
                    content.setPadding(content.getPaddingLeft(), content.getPaddingTop(), content.getPaddingRight(), targetOffset);
                }
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ioExecutor.shutdownNow();
    }

    private void initViews() {
        headerAction = findViewById(R.id.headerAction);
        editorAlbumArt = findViewById(R.id.editorAlbumArt);
        tvCoverTitle = findViewById(R.id.tvCoverTitle);
        tvCoverArtist = findViewById(R.id.tvCoverArtist);
        chipCoverSize = findViewById(R.id.chipCoverSize);
        tvCoverSize = findViewById(R.id.tvCoverSize);
        chipCoverChanged = findViewById(R.id.chipCoverChanged);
        btnChangeArt = findViewById(R.id.btnChangeArt);
        iconChangeArt = findViewById(R.id.iconChangeArt);
        tvChangeArt = findViewById(R.id.tvChangeArt);
        btnFindCoverOnline = findViewById(R.id.btnFindCoverOnline);
        btnRemoveCover = findViewById(R.id.btnRemoveCover);
        btnRevertCover = findViewById(R.id.btnRevertCover);
        btnPlayTrack = findViewById(R.id.btnPlayTrack);

        attentionCard = findViewById(R.id.attentionCard);
        attentionIconBg = findViewById(R.id.attentionIconBg);
        attentionChipGroup = findViewById(R.id.attentionChipGroup);

        rowTitle = findViewById(R.id.rowTitle);
        rowArtist = findViewById(R.id.rowArtist);
        rowAlbum = findViewById(R.id.rowAlbum);
        rowAlbumArtist = findViewById(R.id.rowAlbumArtist);
        rowYear = findViewById(R.id.rowYear);
        rowGenre = findViewById(R.id.rowGenre);
        cellTrackNumber = findViewById(R.id.cellTrackNumber);
        cellTrackCount = findViewById(R.id.cellTrackCount);
        cellDiscNumber = findViewById(R.id.cellDiscNumber);
        cellDiscTotal = findViewById(R.id.cellDiscTotal);
        rowComposer = findViewById(R.id.rowComposer);
        rowComment = findViewById(R.id.rowComment);
        rowLanguage = findViewById(R.id.rowLanguage);
        rowLyrics = findViewById(R.id.rowLyrics);

        editTrackTitle = findViewById(R.id.editTrackTitle);
        editTrackArtist = findViewById(R.id.editTrackArtist);
        editTrackAlbum = findViewById(R.id.editTrackAlbum);
        editAlbumArtist = findViewById(R.id.editAlbumArtist);
        editTrackYear = findViewById(R.id.editTrackYear);
        editTrackGenre = findViewById(R.id.editTrackGenre);
        editTrackNumber = findViewById(R.id.editTrackNumber);
        editTrackCount = findViewById(R.id.editTrackCount);
        editDiscNumber = findViewById(R.id.editDiscNumber);
        editDiscTotal = findViewById(R.id.editDiscTotal);
        editTrackComposer = findViewById(R.id.editTrackComposer);
        editTrackComment = findViewById(R.id.editTrackComment);
        editTrackLanguage = findViewById(R.id.editTrackLanguage);
        editTrackLyrics = findViewById(R.id.editTrackLyrics);

        btnUndoTitle = findViewById(R.id.btnUndoTitle);
        btnUndoArtist = findViewById(R.id.btnUndoArtist);
        btnUndoAlbum = findViewById(R.id.btnUndoAlbum);
        btnUndoAlbumArtist = findViewById(R.id.btnUndoAlbumArtist);
        btnUndoYear = findViewById(R.id.btnUndoYear);
        btnUndoGenre = findViewById(R.id.btnUndoGenre);
        btnUndoTrack = findViewById(R.id.btnUndoTrack);
        btnUndoDisc = findViewById(R.id.btnUndoDisc);
        btnUndoComposer = findViewById(R.id.btnUndoComposer);
        btnUndoComment = findViewById(R.id.btnUndoComment);
        btnUndoLanguage = findViewById(R.id.btnUndoLanguage);
        btnUndoLyrics = findViewById(R.id.btnUndoLyrics);

        btnFindLyricsInline = findViewById(R.id.btnFindLyricsInline);
        iconFindLyricsInline = findViewById(R.id.iconFindLyricsInline);
        tvFindLyricsInline = findViewById(R.id.tvFindLyricsInline);
        chipSyncedLyrics = findViewById(R.id.chipSyncedLyrics);

        fileHeaderRow = findViewById(R.id.fileHeaderRow);
        tileDuration = findViewById(R.id.tileDuration);
        tileSize = findViewById(R.id.tileSize);
        tileBitrate = findViewById(R.id.tileBitrate);
        tileSampleRate = findViewById(R.id.tileSampleRate);
        tileChannels = findViewById(R.id.tileChannels);
        fileLocationRow = findViewById(R.id.fileLocationRow);
        tvFileFormat = findViewById(R.id.tvFileFormat);
        tvFileName = findViewById(R.id.tvFileName);
        tvFileDuration = findViewById(R.id.tvFileDuration);
        tvFileSize = findViewById(R.id.tvFileSize);
        tvFileBitrate = findViewById(R.id.tvFileBitrate);
        tvFileSampleRate = findViewById(R.id.tvFileSampleRate);
        tvFileChannels = findViewById(R.id.tvFileChannels);
        tvFileLocation = findViewById(R.id.tvFileLocation);

        toolbarPill = findViewById(R.id.toolbarPill);
        btnToolbarSearch = findViewById(R.id.btnToolbarSearch);
        btnToolbarLyrics = findViewById(R.id.btnToolbarLyrics);
        btnToolbarRevert = findViewById(R.id.btnToolbarRevert);
        btnSaveMetadata = findViewById(R.id.btnSaveMetadata);
    }

    private boolean isDarkMode() {
        int mode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    private int getContainerColor() {
        return isDarkMode() ? 0xFF18181D : 0xFFF1F1F6;
    }

    private int getTonalButtonColor() {
        return isDarkMode() ? 0xFF25252E : 0xFFE4E4EC;
    }

    private int getSubtleBorderColor() {
        return isDarkMode() ? 0x1EFFFFFF : 0x18000000;
    }

    private int getOnPrimaryContrast() {
        return ColorUtils.calculateLuminance(primaryColor) > 0.45 ? 0xFF121212 : Color.WHITE;
    }

    private void applyMusifyEditorStyling() {
        int primary = primaryColor != 0 ? primaryColor : 0xFFFFD600;
        int onPrimary = getOnPrimaryContrast();
        int containerBg = getContainerColor();
        int tonalBg = getTonalButtonColor();
        int subtleStroke = getSubtleBorderColor();

        // Section headers in Musify primary accent
        int[] headers = {R.id.headerSong, R.id.headerTrack, R.id.headerCredits, R.id.headerMore, R.id.headerLyrics, R.id.headerFile};
        for (int id : headers) {
            TextView tv = findViewById(id);
            if (tv != null) tv.setTextColor(primary);
        }

        // Play/Pause circular FAB in Musify primary gold
        GradientDrawable playBg = new GradientDrawable();
        playBg.setShape(GradientDrawable.OVAL);
        playBg.setColor(primary);
        btnPlayTrack.setBackground(playBg);
        btnPlayTrack.setImageTintList(ColorStateList.valueOf(onPrimary));

        // Cover facts pills
        chipCoverSize.setBackground(makePill(tonalBg, subtleStroke));
        chipCoverChanged.setBackground(makePill(ColorUtils.setAlphaComponent(primary, 38), primary));
        chipCoverChanged.setTextColor(primary);

        // Cover action buttons
        btnChangeArt.setBackground(makePill(tonalBg, subtleStroke));
        iconChangeArt.setImageTintList(ColorStateList.valueOf(onSurfaceColor));
        tvChangeArt.setTextColor(onSurfaceColor);

        btnFindCoverOnline.setBackground(makeRoundedRect(tonalBg, subtleStroke, 14));
        btnFindCoverOnline.setImageTintList(ColorStateList.valueOf(onSurfaceColor));

        btnRemoveCover.setBackground(makeRoundedRect(tonalBg, subtleStroke, 14));
        btnRemoveCover.setImageTintList(ColorStateList.valueOf(onSurfaceColor));

        // Needs Attention card
        attentionCard.setBackground(makeRoundedRect(containerBg, subtleStroke, 22));
        GradientDrawable warnCircle = new GradientDrawable();
        warnCircle.setShape(GradientDrawable.OVAL);
        warnCircle.setColor(0xFF93000A);
        attentionIconBg.setBackground(warnCircle);

        // Find lyrics inline pill
        btnFindLyricsInline.setBackground(makePill(tonalBg, subtleStroke));
        iconFindLyricsInline.setImageTintList(ColorStateList.valueOf(primary));
        tvFindLyricsInline.setTextColor(onSurfaceColor);

        chipSyncedLyrics.setBackground(makePill(ColorUtils.setAlphaComponent(primary, 30), ColorUtils.setAlphaComponent(primary, 110)));

        // File info section pieces
        fileHeaderRow.setBackground(makeSegmentedBg(CornerPos.TOP, containerBg, subtleStroke, 1));
        tileDuration.setBackground(makeSegmentedBg(CornerPos.MID_START, containerBg, subtleStroke, 1));
        tileSize.setBackground(makeSegmentedBg(CornerPos.MID_END, containerBg, subtleStroke, 1));
        tileBitrate.setBackground(makeSegmentedBg(CornerPos.MID_START, containerBg, subtleStroke, 1));
        tileSampleRate.setBackground(makeSegmentedBg(CornerPos.MID_END, containerBg, subtleStroke, 1));
        tileChannels.setBackground(makeSegmentedBg(CornerPos.MIDDLE, containerBg, subtleStroke, 1));
        fileLocationRow.setBackground(makeSegmentedBg(CornerPos.BOTTOM, containerBg, subtleStroke, 1));

        tvFileFormat.setBackground(makeRoundedRect(primary, 0, 12));
        tvFileFormat.setTextColor(onPrimary);

        int[] statIcons = {R.id.iconFileDuration, R.id.iconFileSize, R.id.iconFileBitrate, R.id.iconFileSampleRate, R.id.iconFileChannels};
        for (int id : statIcons) {
            ImageView iv = findViewById(id);
            if (iv != null) iv.setImageTintList(ColorStateList.valueOf(primary));
        }

        // Undo icons tinted with Musify primary
        ImageButton[] undos = {
                btnUndoTitle, btnUndoArtist, btnUndoAlbum, btnUndoAlbumArtist,
                btnUndoYear, btnUndoGenre, btnUndoTrack, btnUndoDisc,
                btnUndoComposer, btnUndoComment, btnUndoLanguage, btnUndoLyrics
        };
        for (ImageButton b : undos) {
            if (b != null) b.setImageTintList(ColorStateList.valueOf(primary));
        }

        // Floating bottom toolbar pill + Musify gold Save FAB
        int toolbarBg = isDarkMode() ? 0xF0202028 : 0xF2EFEFF6;
        toolbarPill.setBackground(makePill(toolbarBg, ColorUtils.setAlphaComponent(primary, 80)));
        btnToolbarSearch.setImageTintList(ColorStateList.valueOf(onSurfaceColor));
        btnToolbarLyrics.setImageTintList(ColorStateList.valueOf(onSurfaceColor));
        btnToolbarRevert.setImageTintList(ColorStateList.valueOf(onSurfaceColor));

        btnSaveMetadata.setBackground(makeRoundedRect(primary, 0, 16));
        btnSaveMetadata.setImageTintList(ColorStateList.valueOf(onPrimary));

        refreshAllFieldStyles();
    }

    private void refreshAllFieldStyles() {
        styleFieldRow(rowTitle, CornerPos.TOP, isFieldChanged(editTrackTitle, origTitle), editTrackTitle.hasFocus());
        styleFieldRow(rowArtist, CornerPos.MIDDLE, isFieldChanged(editTrackArtist, origArtist), editTrackArtist.hasFocus());
        styleFieldRow(rowAlbum, CornerPos.MIDDLE, isFieldChanged(editTrackAlbum, origAlbum), editTrackAlbum.hasFocus());
        styleFieldRow(rowAlbumArtist, CornerPos.MIDDLE, isFieldChanged(editAlbumArtist, origAlbumArtist), editAlbumArtist.hasFocus());
        styleFieldRow(rowYear, CornerPos.MIDDLE, isFieldChanged(editTrackYear, origYear), editTrackYear.hasFocus());
        styleFieldRow(rowGenre, CornerPos.BOTTOM, isFieldChanged(editTrackGenre, origGenre), editTrackGenre.hasFocus());

        boolean trackChanged = isFieldChanged(editTrackNumber, origTrackNo) || isFieldChanged(editTrackCount, origTrackCount);
        styleFieldRow(cellTrackNumber, CornerPos.TOP_START, trackChanged, editTrackNumber.hasFocus());
        styleFieldRow(cellTrackCount, CornerPos.TOP_END, trackChanged, editTrackCount.hasFocus());

        boolean discChanged = isFieldChanged(editDiscNumber, origDiscNo) || isFieldChanged(editDiscTotal, origDiscTotal);
        styleFieldRow(cellDiscNumber, CornerPos.BOTTOM_START, discChanged, editDiscNumber.hasFocus());
        styleFieldRow(cellDiscTotal, CornerPos.BOTTOM_END, discChanged, editDiscTotal.hasFocus());

        styleFieldRow(rowComposer, CornerPos.SINGLE, isFieldChanged(editTrackComposer, origComposer), editTrackComposer.hasFocus());
        styleFieldRow(rowComment, CornerPos.TOP, isFieldChanged(editTrackComment, origComment), editTrackComment.hasFocus());
        styleFieldRow(rowLanguage, CornerPos.BOTTOM, isFieldChanged(editTrackLanguage, origLanguage), editTrackLanguage.hasFocus());
        styleFieldRow(rowLyrics, CornerPos.SINGLE, isFieldChanged(editTrackLyrics, origLyrics), editTrackLyrics.hasFocus());
    }

    private void styleFieldRow(View row, CornerPos pos, boolean changed, boolean focused) {
        if (row == null) return;
        int primary = primaryColor != 0 ? primaryColor : 0xFFFFD600;
        int baseBg = getContainerColor();
        int bg = changed ? ColorUtils.blendARGB(baseBg, primary, 0.10f) : baseBg;
        int strokeColor = focused ? primary : (changed ? ColorUtils.setAlphaComponent(primary, 150) : getSubtleBorderColor());
        int strokeDp = (focused || changed) ? 1 : 1;
        row.setBackground(makeSegmentedBg(pos, bg, strokeColor, strokeDp));
    }

    private GradientDrawable makePill(int fillColor, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(dpToPx(999));
        d.setColor(fillColor);
        if (strokeColor != 0) d.setStroke(dpToPx(1), strokeColor);
        return d;
    }

    private GradientDrawable makeRoundedRect(int fillColor, int strokeColor, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(dpToPx(radiusDp));
        d.setColor(fillColor);
        if (strokeColor != 0) d.setStroke(dpToPx(1), strokeColor);
        return d;
    }

    private GradientDrawable makeSegmentedBg(CornerPos pos, int fillColor, int strokeColor, int strokeDp) {
        float outer = dpToPx(20);
        float inner = dpToPx(4);
        float tl = inner, tr = inner, br = inner, bl = inner;
        switch (pos) {
            case SINGLE:
                tl = tr = br = bl = outer;
                break;
            case TOP:
                tl = tr = outer;
                break;
            case BOTTOM:
                bl = br = outer;
                break;
            case TOP_START:
                tl = outer;
                break;
            case TOP_END:
                tr = outer;
                break;
            case BOTTOM_START:
                bl = outer;
                break;
            case BOTTOM_END:
                br = outer;
                break;
            case MIDDLE:
            case MID_START:
            case MID_END:
            default:
                break;
        }
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadii(new float[]{tl, tl, tr, tr, br, br, bl, bl});
        d.setColor(fillColor);
        if (strokeColor != 0) d.setStroke(Math.max(1, dpToPx(strokeDp)), strokeColor);
        return d;
    }

    private void setupHeader() {
        if (headerAction != null) {
            String title = currentTrackEntity != null && currentTrackEntity.getTitle() != null
                    ? currentTrackEntity.getTitle()
                    : "Metadata Editor";
            headerAction.setTitle(title);
            View backBtn = findViewById(R.id.backButton);
            if (backBtn != null) backBtn.setOnClickListener(v -> attemptLeave());
            View moreBtn = findViewById(R.id.btnHeaderMore);
            if (moreBtn != null) moreBtn.setOnClickListener(this::showHeaderOverflowMenu);

            FlowLayout nestedScrollView = findViewById(R.id.nestedScrollView);
            if (nestedScrollView != null) {
                nestedScrollView.setOnScrollChangeListener((View.OnScrollChangeListener) (v, sx, sy, ox, oy) -> headerAction.updateScroll(sy));
            }
        }
    }

    private void showHeaderOverflowMenu(View anchor) {
        xime.ui.menu.BlurPopupMenu popup = new xime.ui.menu.BlurPopupMenu(this, anchor);
        popup.getMenu().add(0, 1, 0, getString(R.string.editor_revert_all)).setEnabled(isAnythingDirty());
        popup.getMenu().add(0, 2, 1, "Undo last file backup");
        popup.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                revertAllEdits();
                return true;
            } else if (item.getItemId() == 2) {
                if (currentTrackEntity != null && currentTrackEntity.getPath() != null) {
                    boolean restored = studioManager.undoLastEdit(new File(currentTrackEntity.getPath()));
                    Toast.makeText(this, restored ? "Restored previous file backup" : "No backup available for this track", Toast.LENGTH_SHORT).show();
                }
                return true;
            }
            return false;
        });
        popup.show();
    }

    private void setupBackGuard() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isAnythingDirty()) {
                    confirmDiscardAndLeave();
                } else {
                    setEnabled(false);
                    finish();
                }
            }
        });
    }

    private void attemptLeave() {
        if (isAnythingDirty()) {
            confirmDiscardAndLeave();
        } else {
            finish();
        }
    }

    @Override
    public void leaveThen(Runnable leave) {
        if (isAnythingDirty()) {
            confirmDiscardAndLeave(leave);
        } else {
            leave.run();
        }
    }

    private void confirmDiscardAndLeave() {
        confirmDiscardAndLeave(this::finish);
    }

    private void confirmDiscardAndLeave(Runnable leave) {
        xime.ui.dialog.BlurPopup.show(new AlertDialog.Builder(this)
                .setTitle(R.string.editor_unsaved_title)
                .setMessage(R.string.editor_unsaved_desc)
                .setPositiveButton(R.string.editor_unsaved_discard, (d, w) -> leave.run())
                .setNegativeButton(R.string.editor_unsaved_keep, null)
                .create());
    }

    private void setupListeners() {
        btnChangeArt.setOnClickListener(v -> artPickerLauncher.launch("image/*"));
        btnFindCoverOnline.setOnClickListener(v -> openOnlineMetadataSearch());
        btnRemoveCover.setOnClickListener(v -> {
            pendingArtUri = null;
            coverRemoved = true;
            loadArtIntoView(null);
            tvCoverSize.setText(R.string.editor_cover_none);
            updateCoverUiState();
            updateDirtyState();
        });
        btnRevertCover.setOnClickListener(v -> {
            pendingArtUri = null;
            coverRemoved = false;
            loadArtIntoView(originalArtPath);
            probeCoverDimensions(originalArtPath);
            updateCoverUiState();
            updateDirtyState();
        });
        btnPlayTrack.setOnClickListener(v -> toggleTrackPreview());

        btnFindLyricsInline.setOnClickListener(v -> searchLyricsOnline());
        btnToolbarSearch.setOnClickListener(v -> openOnlineMetadataSearch());
        btnToolbarLyrics.setOnClickListener(v -> searchLyricsOnline());
        btnToolbarRevert.setOnClickListener(v -> revertAllEdits());
        btnSaveMetadata.setOnClickListener(v -> saveChanges());

        // Per-field undo buttons
        btnUndoTitle.setOnClickListener(v -> editTrackTitle.setText(origTitle));
        btnUndoArtist.setOnClickListener(v -> editTrackArtist.setText(origArtist));
        btnUndoAlbum.setOnClickListener(v -> editTrackAlbum.setText(origAlbum));
        btnUndoAlbumArtist.setOnClickListener(v -> editAlbumArtist.setText(origAlbumArtist));
        btnUndoYear.setOnClickListener(v -> editTrackYear.setText(origYear));
        btnUndoGenre.setOnClickListener(v -> editTrackGenre.setText(origGenre));
        btnUndoTrack.setOnClickListener(v -> {
            editTrackNumber.setText(origTrackNo);
            editTrackCount.setText(origTrackCount);
        });
        btnUndoDisc.setOnClickListener(v -> {
            editDiscNumber.setText(origDiscNo);
            editDiscTotal.setText(origDiscTotal);
        });
        btnUndoComposer.setOnClickListener(v -> editTrackComposer.setText(origComposer));
        btnUndoComment.setOnClickListener(v -> editTrackComment.setText(origComment));
        btnUndoLanguage.setOnClickListener(v -> editTrackLanguage.setText(origLanguage));
        btnUndoLyrics.setOnClickListener(v -> editTrackLyrics.setText(origLyrics));

        // Tap anywhere on a row to focus its EditText
        bindRowTap(rowTitle, editTrackTitle);
        bindRowTap(rowArtist, editTrackArtist);
        bindRowTap(rowAlbum, editTrackAlbum);
        bindRowTap(rowAlbumArtist, editAlbumArtist);
        bindRowTap(rowYear, editTrackYear);
        bindRowTap(rowGenre, editTrackGenre);
        bindRowTap(cellTrackNumber, editTrackNumber);
        bindRowTap(cellTrackCount, editTrackCount);
        bindRowTap(cellDiscNumber, editDiscNumber);
        bindRowTap(cellDiscTotal, editDiscTotal);
        bindRowTap(rowComposer, editTrackComposer);
        bindRowTap(rowComment, editTrackComment);
        bindRowTap(rowLanguage, editTrackLanguage);
        bindRowTap(rowLyrics, editTrackLyrics);

        EditText[] allInputs = {
                editTrackTitle, editTrackArtist, editTrackAlbum, editAlbumArtist,
                editTrackYear, editTrackGenre, editTrackNumber, editTrackCount,
                editDiscNumber, editDiscTotal, editTrackComposer,
                editTrackComment, editTrackLanguage, editTrackLyrics
        };
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (suppressWatchers) return;
                onFieldsMutated();
            }
        };
        View.OnFocusChangeListener focusListener = (v, hasFocus) -> refreshAllFieldStyles();
        for (EditText et : allInputs) {
            et.addTextChangedListener(watcher);
            et.setOnFocusChangeListener(focusListener);
        }
    }

    private void bindRowTap(View row, EditText target) {
        if (row != null && target != null) {
            row.setOnClickListener(v -> {
                target.requestFocus();
                target.setSelection(target.getText().length());
            });
        }
    }

    private void populateFields() {
        origTitle = safe(currentTrackEntity.getTitle());
        origArtist = safe(currentTrackEntity.getArtist());
        origAlbum = safe(currentTrackEntity.getAlbum());
        origAlbumArtist = safe(currentTrackEntity.getAlbumArtist());
        origYear = safe(currentTrackEntity.getYear());
        origGenre = safe(currentTrackEntity.getGenre());
        origTrackNo = safe(currentTrackEntity.getTrackNumber());
        origTrackCount = safe(currentTrackEntity.getTrackCount());
        origDiscNo = safe(currentTrackEntity.getDiscNumber());
        origDiscTotal = safe(currentTrackEntity.getDiscTotal());
        origComposer = safe(currentTrackEntity.getComposer());
        origComment = safe(currentTrackEntity.getComment());
        origLanguage = safe(currentTrackEntity.getLanguage());
        origLyrics = safe(currentTrackEntity.getLyrics());

        Metadata source = new Metadata.Builder()
                .setTitle(origTitle)
                .setArtist(origArtist)
                .setAlbumName(origAlbum)
                .setGenre(origGenre)
                .setYear(origYear)
                .setTrackNumber(origTrackNo)
                .setTrackCount(origTrackCount)
                .setDiscNumber(origDiscNo)
                .setDiscTotal(origDiscTotal)
                .setAlbumArtist(origAlbumArtist)
                .setComposer(origComposer)
                .setComment(origComment)
                .setLanguage(origLanguage)
                .setLyrics(origLyrics)
                .setPath(currentTrackEntity.getPath())
                .setDurationMs(currentTrackEntity.getDuration())
                .build();
        metadataEditor = new MetadataEditor(source);

        suppressWatchers = true;
        editTrackTitle.setText(origTitle);
        editTrackArtist.setText(origArtist);
        editTrackAlbum.setText(origAlbum);
        editAlbumArtist.setText(origAlbumArtist);
        editTrackYear.setText(origYear);
        editTrackGenre.setText(origGenre);
        editTrackNumber.setText(origTrackNo);
        editTrackCount.setText(origTrackCount);
        editDiscNumber.setText(origDiscNo);
        editDiscTotal.setText(origDiscTotal);
        editTrackComposer.setText(origComposer);
        editTrackComment.setText(origComment);
        editTrackLanguage.setText(origLanguage);
        editTrackLyrics.setText(origLyrics);
        suppressWatchers = false;

        originalArtPath = currentTrackEntity.getTrackArt() != null && !currentTrackEntity.getTrackArt().isEmpty()
                ? currentTrackEntity.getTrackArt()
                : currentTrackEntity.getAlbumArt();
        pendingArtUri = null;
        coverRemoved = false;

        loadArtIntoView(originalArtPath);
        probeCoverDimensions(originalArtPath);
        updateCoverUiState();
        onFieldsMutated();
    }

    private void onFieldsMutated() {
        String title = editTrackTitle.getText().toString().trim();
        String artist = editTrackArtist.getText().toString().trim();
        tvCoverTitle.setText(title.isEmpty() ? getString(R.string.track_title) : title);
        tvCoverArtist.setText(artist.isEmpty() ? getString(R.string.unknown_artist) : artist);
        if (headerAction != null && !title.isEmpty()) {
            headerAction.setTitle(title);
        }

        // Synced lyrics badge
        String lyrics = editTrackLyrics.getText().toString();
        chipSyncedLyrics.setVisibility(LRC_TIMESTAMP.matcher(lyrics).find() ? View.VISIBLE : View.GONE);

        // Per-field undo visibility
        btnUndoTitle.setVisibility(isFieldChanged(editTrackTitle, origTitle) ? View.VISIBLE : View.GONE);
        btnUndoArtist.setVisibility(isFieldChanged(editTrackArtist, origArtist) ? View.VISIBLE : View.GONE);
        btnUndoAlbum.setVisibility(isFieldChanged(editTrackAlbum, origAlbum) ? View.VISIBLE : View.GONE);
        btnUndoAlbumArtist.setVisibility(isFieldChanged(editAlbumArtist, origAlbumArtist) ? View.VISIBLE : View.GONE);
        btnUndoYear.setVisibility(isFieldChanged(editTrackYear, origYear) ? View.VISIBLE : View.GONE);
        btnUndoGenre.setVisibility(isFieldChanged(editTrackGenre, origGenre) ? View.VISIBLE : View.GONE);
        boolean trackChanged = isFieldChanged(editTrackNumber, origTrackNo) || isFieldChanged(editTrackCount, origTrackCount);
        btnUndoTrack.setVisibility(trackChanged ? View.VISIBLE : View.GONE);
        boolean discChanged = isFieldChanged(editDiscNumber, origDiscNo) || isFieldChanged(editDiscTotal, origDiscTotal);
        btnUndoDisc.setVisibility(discChanged ? View.VISIBLE : View.GONE);
        btnUndoComposer.setVisibility(isFieldChanged(editTrackComposer, origComposer) ? View.VISIBLE : View.GONE);
        btnUndoComment.setVisibility(isFieldChanged(editTrackComment, origComment) ? View.VISIBLE : View.GONE);
        btnUndoLanguage.setVisibility(isFieldChanged(editTrackLanguage, origLanguage) ? View.VISIBLE : View.GONE);
        btnUndoLyrics.setVisibility(isFieldChanged(editTrackLyrics, origLyrics) ? View.VISIBLE : View.GONE);

        updateAttentionNotice();
        refreshAllFieldStyles();
        updateDirtyState();
    }

    private void updateAttentionNotice() {
        List<String> missingLabels = new ArrayList<>();
        List<EditText> missingTargets = new ArrayList<>();

        if (editTrackArtist.getText().toString().trim().isEmpty()) {
            missingLabels.add(getString(R.string.artist));
            missingTargets.add(editTrackArtist);
        }
        if (editTrackAlbum.getText().toString().trim().isEmpty()) {
            missingLabels.add(getString(R.string.album));
            missingTargets.add(editTrackAlbum);
        }
        if (editAlbumArtist.getText().toString().trim().isEmpty()) {
            missingLabels.add(getString(R.string.album_artist));
            missingTargets.add(editAlbumArtist);
        }
        if (editTrackYear.getText().toString().trim().isEmpty()) {
            missingLabels.add(getString(R.string.year));
            missingTargets.add(editTrackYear);
        }
        if (editTrackNumber.getText().toString().trim().isEmpty()) {
            missingLabels.add(getString(R.string.editor_track));
            missingTargets.add(editTrackNumber);
        }

        if (missingLabels.isEmpty()) {
            attentionCard.setVisibility(View.GONE);
            return;
        }
        attentionCard.setVisibility(View.VISIBLE);
        attentionChipGroup.removeAllViews();

        int pillBg = getTonalButtonColor();
        int stroke = getSubtleBorderColor();
        for (int i = 0; i < missingLabels.size(); i++) {
            final EditText target = missingTargets.get(i);
            TextView pill = new TextView(this);
            pill.setText(missingLabels.get(i));
            pill.setTextSize(12f);
            pill.setTextColor(onSurfaceColor);
            pill.setPadding(dpToPx(12), dpToPx(6), dpToPx(12), dpToPx(6));
            pill.setBackground(makePill(pillBg, stroke));
            pill.setGravity(Gravity.CENTER);
            pill.setOnClickListener(v -> {
                target.requestFocus();
                target.setSelection(target.getText().length());
            });
            attentionChipGroup.addView(pill);
        }
    }

    private void updateCoverUiState() {
        boolean hasCover = !coverRemoved && (pendingArtUri != null || (originalArtPath != null && !originalArtPath.isEmpty()));
        boolean changed = pendingArtUri != null || (coverRemoved && originalArtPath != null && !originalArtPath.isEmpty());
        btnRemoveCover.setVisibility(hasCover ? View.VISIBLE : View.GONE);
        btnRevertCover.setVisibility(changed && originalArtPath != null && !originalArtPath.isEmpty() ? View.VISIBLE : View.GONE);
        chipCoverChanged.setVisibility(changed ? View.VISIBLE : View.GONE);
    }

    private boolean isCoverChanged() {
        return pendingArtUri != null || (coverRemoved && originalArtPath != null && !originalArtPath.isEmpty());
    }

    private boolean isAnythingDirty() {
        return isCoverChanged()
                || isFieldChanged(editTrackTitle, origTitle)
                || isFieldChanged(editTrackArtist, origArtist)
                || isFieldChanged(editTrackAlbum, origAlbum)
                || isFieldChanged(editAlbumArtist, origAlbumArtist)
                || isFieldChanged(editTrackYear, origYear)
                || isFieldChanged(editTrackGenre, origGenre)
                || isFieldChanged(editTrackNumber, origTrackNo)
                || isFieldChanged(editTrackCount, origTrackCount)
                || isFieldChanged(editDiscNumber, origDiscNo)
                || isFieldChanged(editDiscTotal, origDiscTotal)
                || isFieldChanged(editTrackComposer, origComposer)
                || isFieldChanged(editTrackComment, origComment)
                || isFieldChanged(editTrackLanguage, origLanguage)
                || isFieldChanged(editTrackLyrics, origLyrics);
    }

    private void updateDirtyState() {
        boolean dirty = isAnythingDirty();
        btnToolbarRevert.setEnabled(dirty);
        btnToolbarRevert.setAlpha(dirty ? 1.0f : 0.35f);
        btnSaveMetadata.setAlpha(dirty ? 1.0f : 0.72f);
    }

    private boolean isFieldChanged(EditText et, String original) {
        return !et.getText().toString().equals(original);
    }

    private void revertAllEdits() {
        if (currentTrackEntity == null) return;
        populateFields();
        Toast.makeText(this, "Edits reverted", Toast.LENGTH_SHORT).show();
    }

    private void loadArtIntoView(String path) {
        Glide.with(this)
                .load((path == null || path.isEmpty()) ? R.drawable.ic_music_note : path)
                .apply(new RequestOptions().transform(new RoundedCorners(dpToPx(24))))
                .into(editorAlbumArt);
    }

    private void probeCoverDimensions(String artSource) {
        if (artSource == null || artSource.isEmpty()) {
            tvCoverSize.setText(R.string.editor_cover_none);
            return;
        }
        ioExecutor.execute(() -> {
            int w = 0, h = 0;
            try {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inJustDecodeBounds = true;
                if (artSource.startsWith("content://") || artSource.startsWith("file://")) {
                    try (InputStream is = getContentResolver().openInputStream(Uri.parse(artSource))) {
                        if (is != null) BitmapFactory.decodeStream(is, null, opts);
                    }
                } else {
                    File f = new File(artSource);
                    if (f.isFile()) {
                        BitmapFactory.decodeFile(artSource, opts);
                    }
                }
                w = opts.outWidth;
                h = opts.outHeight;

                // Fallback to embedded art inside the audio file
                if ((w <= 0 || h <= 0) && currentTrackEntity != null && currentTrackEntity.getPath() != null) {
                    try (MediaMetadataRetriever mmr = new MediaMetadataRetriever()) {
                        mmr.setDataSource(currentTrackEntity.getPath());
                        byte[] pic = mmr.getEmbeddedPicture();
                        if (pic != null && pic.length > 0) {
                            BitmapFactory.decodeByteArray(pic, 0, pic.length, opts);
                            w = opts.outWidth;
                            h = opts.outHeight;
                        }
                    } catch (Exception ignored) {}
                }
            } catch (Exception ignored) {}

            final int fw = w, fh = h;
            runOnUiThread(() -> {
                if (fw > 0 && fh > 0) {
                    tvCoverSize.setText(fw + " × " + fh + " px");
                } else {
                    tvCoverSize.setText(R.string.editor_cover_none);
                }
            });
        });
    }

    private void populateFileInfo() {
        if (currentTrackEntity == null) return;
        String path = currentTrackEntity.getPath();
        tvFileDuration.setText(currentTrackEntity.getFormattedDuration());
        if (currentTrackEntity.getSize() > 0) {
            tvFileSize.setText(formatFileSize(currentTrackEntity.getSize()));
        }

        if (path == null || path.isEmpty()) {
            tvFileName.setText(safe(currentTrackEntity.getTitle()));
            tvFileFormat.setText("AUDIO");
            return;
        }

        File file = new File(path);
        String name = file.getName();
        tvFileName.setText(name);
        int dot = name.lastIndexOf('.');
        String ext = (dot > 0 && dot < name.length() - 1)
                ? name.substring(dot + 1).toUpperCase(Locale.ROOT)
                : "AUDIO";
        tvFileFormat.setText(ext);

        String parent = file.getParent();
        if (parent != null) {
            String pretty = parent.replace("/storage/emulated/0/", "");
            if (!pretty.endsWith("/")) pretty = pretty + "/";
            tvFileLocation.setText(pretty);
        }

        ioExecutor.execute(() -> {
            long fileSize = file.isFile() ? file.length() : currentTrackEntity.getSize();
            int bitrateKbps = 0;
            int sampleRateHz = 0;
            int channels = 0;

            try (MediaMetadataRetriever mmr = new MediaMetadataRetriever()) {
                mmr.setDataSource(path);
                String br = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE);
                if (br != null) {
                    bitrateKbps = Math.round(Long.parseLong(br) / 1000f);
                }
            } catch (Exception ignored) {}

            MediaExtractor extractor = new MediaExtractor();
            try {
                extractor.setDataSource(path);
                for (int i = 0; i < extractor.getTrackCount(); i++) {
                    MediaFormat fmt = extractor.getTrackFormat(i);
                    String mime = fmt.getString(MediaFormat.KEY_MIME);
                    if (mime != null && mime.startsWith("audio/")) {
                        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRateHz = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        }
                        if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        }
                        if (bitrateKbps <= 0 && fmt.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            bitrateKbps = Math.round(fmt.getInteger(MediaFormat.KEY_BIT_RATE) / 1000f);
                        }
                        break;
                    }
                }
            } catch (Exception ignored) {
            } finally {
                extractor.release();
            }

            final long fSize = fileSize;
            final int fBitrate = bitrateKbps;
            final int fSample = sampleRateHz;
            final int fChannels = channels;
            runOnUiThread(() -> {
                if (fSize > 0) tvFileSize.setText(formatFileSize(fSize));
                if (fBitrate > 0) tvFileBitrate.setText(fBitrate + " kbps");
                if (fSample > 0) {
                    String khz = String.format(Locale.US, "%.1f", fSample / 1000.0).replace(".0", "");
                    tvFileSampleRate.setText(khz + " kHz");
                }
                if (fChannels > 0) {
                    tvFileChannels.setText(fChannels == 1 ? "Mono" : (fChannels == 2 ? "Stereo" : String.valueOf(fChannels)));
                }
            });
        });
    }

    private void toggleTrackPreview() {
        if (currentTrackEntity == null) return;
        try {
            MusicEngine engine = MusicEngine.getInstance(this);
            if (!isPlayingPreview) {
                Metadata meta = engine.convertToMetadata(currentTrackEntity);
                engine.play(meta);
                isPlayingPreview = true;
                btnPlayTrack.setImageResource(R.drawable.ic_pause);
            } else {
                engine.togglePlayback();
                isPlayingPreview = false;
                btnPlayTrack.setImageResource(R.drawable.ic_play_arrow);
            }
        } catch (Exception e) {
            Toast.makeText(this, "Unable to play preview", Toast.LENGTH_SHORT).show();
        }
    }

    private void openOnlineMetadataSearch() {
        String title = editTrackTitle.getText().toString().trim();
        String artist = editTrackArtist.getText().toString().trim();
        String query = (artist.isEmpty() ? title : artist + " " + title).trim();
        if (query.isEmpty() && currentTrackEntity != null && currentTrackEntity.getPath() != null) {
            MetadataStudioManager.MetadataCandidate guessed = MetadataStudioManager.extractFromFilename(currentTrackEntity.getPath());
            query = (safe(guessed.artist) + " " + safe(guessed.title)).trim();
        }
        if (query.isEmpty()) {
            Toast.makeText(this, "Enter a title or artist to search", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "Searching online metadata…", Toast.LENGTH_SHORT).show();
        final String finalQuery = query;
        ioExecutor.execute(() -> {
            List<MetadataStudioManager.MetadataCandidate> results = studioManager.searchDeezer(finalQuery);
            if (results.isEmpty()) {
                results = studioManager.searchMusicBrainz(finalQuery);
            }
            final List<MetadataStudioManager.MetadataCandidate> finalResults = results;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (finalResults.isEmpty()) {
                    Toast.makeText(this, "No online matches found", Toast.LENGTH_SHORT).show();
                    return;
                }
                String[] labels = new String[finalResults.size()];
                for (int i = 0; i < finalResults.size(); i++) {
                    MetadataStudioManager.MetadataCandidate c = finalResults.get(i);
                    StringBuilder sb = new StringBuilder(safe(c.title));
                    if (c.artist != null && !c.artist.isEmpty()) sb.append(" — ").append(c.artist);
                    if (c.album != null && !c.album.isEmpty()) sb.append(" (").append(c.album).append(")");
                    labels[i] = sb.toString();
                }
                xime.ui.dialog.BlurPopup.show(new AlertDialog.Builder(this)
                        .setTitle("Online Metadata Matches")
                        .setItems(labels, (dialog, which) -> applyOnlineCandidate(finalResults.get(which)))
                        .setNegativeButton(android.R.string.cancel, null)
                        .create());
            });
        });
    }

    private void applyOnlineCandidate(MetadataStudioManager.MetadataCandidate c) {
        if (c.title != null && !c.title.isEmpty()) editTrackTitle.setText(c.title);
        if (c.artist != null && !c.artist.isEmpty()) editTrackArtist.setText(c.artist);
        if (c.album != null && !c.album.isEmpty()) editTrackAlbum.setText(c.album);
        if (c.year > 0) editTrackYear.setText(String.valueOf(c.year));
        if (c.artworkUrl != null && !c.artworkUrl.isEmpty()) {
            pendingArtUri = Uri.parse(c.artworkUrl);
            coverRemoved = false;
            loadArtIntoView(c.artworkUrl);
            updateCoverUiState();
        }
        onFieldsMutated();
        Toast.makeText(this, "Metadata applied — tap Save to commit", Toast.LENGTH_SHORT).show();
    }

    private void searchLyricsOnline() {
        String title = editTrackTitle.getText().toString().trim();
        String artist = editTrackArtist.getText().toString().trim();
        if (title.isEmpty()) {
            Toast.makeText(this, "Enter a track title first", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "Searching LRCLIB lyrics…", Toast.LENGTH_SHORT).show();
        ioExecutor.execute(() -> {
            List<MetadataStudioManager.LyricsCandidate> results = studioManager.searchLyrics(title, artist);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (results.isEmpty()) {
                    Toast.makeText(this, "No lyrics found", Toast.LENGTH_SHORT).show();
                    return;
                }
                String[] labels = new String[results.size()];
                for (int i = 0; i < results.size(); i++) {
                    MetadataStudioManager.LyricsCandidate c = results.get(i);
                    boolean synced = c.syncedLrc != null && !c.syncedLrc.trim().isEmpty();
                    labels[i] = safe(c.title) + " — " + safe(c.artist) + (synced ? " [Synced]" : " [Plain]");
                }
                xime.ui.dialog.BlurPopup.show(new AlertDialog.Builder(this)
                        .setTitle("Select Lyrics")
                        .setItems(labels, (dialog, which) -> {
                            MetadataStudioManager.LyricsCandidate chosen = results.get(which);
                            String text = (chosen.syncedLrc != null && !chosen.syncedLrc.trim().isEmpty())
                                    ? chosen.syncedLrc
                                    : safe(chosen.plainLyrics);
                            editTrackLyrics.setText(text);
                            onFieldsMutated();
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .create());
            });
        });
    }

    private void saveChanges() {
        if (currentTrackEntity == null || metadataEditor == null) return;

        metadataEditor.setTitle(editTrackTitle.getText().toString().trim());
        metadataEditor.setArtist(editTrackArtist.getText().toString().trim());
        metadataEditor.setAlbumName(editTrackAlbum.getText().toString().trim());
        metadataEditor.setAlbumArtist(editAlbumArtist.getText().toString().trim());
        metadataEditor.setYear(editTrackYear.getText().toString().trim());
        metadataEditor.setGenre(editTrackGenre.getText().toString().trim());
        metadataEditor.setTrackNumber(editTrackNumber.getText().toString().trim());
        metadataEditor.setTrackCount(editTrackCount.getText().toString().trim());
        metadataEditor.setDiscNumber(editDiscNumber.getText().toString().trim());
        metadataEditor.setDiscTotal(editDiscTotal.getText().toString().trim());
        metadataEditor.setComposer(editTrackComposer.getText().toString().trim());
        metadataEditor.setComment(editTrackComment.getText().toString().trim());
        metadataEditor.setLanguage(editTrackLanguage.getText().toString().trim());
        metadataEditor.setLyrics(editTrackLyrics.getText().toString().trim());

        MetadataEditor.ValidationResult validation = metadataEditor.validate();
        if (!validation.isValid) {
            Toast.makeText(this, validation.message, Toast.LENGTH_SHORT).show();
            return;
        }
        if (metadataEditor.getTitle().isEmpty()) {
            Toast.makeText(this, "Title cannot be empty", Toast.LENGTH_SHORT).show();
            return;
        }

        // Auto-backup audio file before committing
        if (currentTrackEntity.getPath() != null) {
            ioExecutor.execute(() -> studioManager.createBackup(new File(currentTrackEntity.getPath())));
        }

        String lang = editTrackLanguage.getText().toString().trim();
        if (!lang.isEmpty()) {
            currentTrackEntity.setLanguage(lang);
        }

        final boolean wasCoverRemoved = coverRemoved;
        final Uri artToSave = pendingArtUri;
        btnSaveMetadata.setEnabled(false);
        Toast.makeText(this, "Saving metadata to file…", Toast.LENGTH_SHORT).show();

        trackViewModel.updateTrackMetadata(currentTrackEntity, metadataEditor, artToSave, wasCoverRemoved, result -> {
            if (isFinishing() || isDestroyed()) return;
            btnSaveMetadata.setEnabled(true);

            // Update original snapshot so dirty indicators clear cleanly
            origTitle = editTrackTitle.getText().toString().trim();
            origArtist = editTrackArtist.getText().toString().trim();
            origAlbum = editTrackAlbum.getText().toString().trim();
            origAlbumArtist = editAlbumArtist.getText().toString().trim();
            origYear = editTrackYear.getText().toString().trim();
            origGenre = editTrackGenre.getText().toString().trim();
            origTrackNo = editTrackNumber.getText().toString().trim();
            origTrackCount = editTrackCount.getText().toString().trim();
            origDiscNo = editDiscNumber.getText().toString().trim();
            origDiscTotal = editDiscTotal.getText().toString().trim();
            origComposer = editTrackComposer.getText().toString().trim();
            origComment = editTrackComment.getText().toString().trim();
            origLanguage = lang;
            origLyrics = editTrackLyrics.getText().toString().trim();

            if (result != null && result.cachedCoverPath != null) {
                originalArtPath = result.cachedCoverPath;
                pendingArtUri = null;
                coverRemoved = false;
                loadArtIntoView(originalArtPath);
                probeCoverDimensions(originalArtPath);
            } else if (artToSave != null) {
                originalArtPath = artToSave.toString();
                pendingArtUri = null;
            } else if (wasCoverRemoved) {
                originalArtPath = null;
                coverRemoved = false;
            }

            updateCoverUiState();
            onFieldsMutated();
            populateFileInfo();

            if (result != null && result.success) {
                Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show();
            } else {
                String msg = (result != null && result.message != null)
                        ? result.message
                        : "Saved to library (file write failed)";
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showEmptyState() {
        btnSaveMetadata.setEnabled(false);
        btnChangeArt.setEnabled(false);
        Toast.makeText(this, "No track selected for editing", Toast.LENGTH_LONG).show();
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static String formatFileSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    @Override
    public boolean isMediaPlayerVisible() {
        return true;
    }
}
