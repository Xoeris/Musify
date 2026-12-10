package com.xoeris.android.app.musify.fragment;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import xime.ui.manager.BlurManager;
import android.view.ViewGroup;
import android.widget.RadioGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.manager.SleepTimerManager;
import com.xoeris.android.app.musify.manager.ThemeManager;
import com.xoeris.android.app.musify.activity.BaseActivity;
import com.xoeris.android.app.musify.activity.MainActivity;
import com.xoeris.android.app.musify.activity.TrashBinActivity;
import com.xoeris.android.app.musify.service.MusicScannerService;
import com.xoeris.android.app.musify.viewmodel.TrackViewModel;

import java.util.Locale;

import xime.ui.menu.HeaderMenu;
import xime.haptic.HapticRuntime;
import xime.media.MediaPrefs;
import xime.media.music.MusicEngine;
import xime.core.system.build.ConfigProjectBuild;
import xime.core.system.manager.AccountManager;
import xime.ui.common.Button;
import xime.ui.common.Dropdown;
import xime.ui.fragment.Fragment;
import xime.ui.bar.LinearProgressBar;
import xime.ui.layout.LinearLayout;
import xime.ui.common.Switch;
import xime.ui.dialog.Dialog;
import xime.ui.common.TextField;
import xime.ui.utils.Window;

/* SettingsFragment restoration. */
public class SettingsFragment extends Fragment {
    public static final String KEY_AUTO_DETECT_LANGUAGE = "auto_detect_language";
    public static final String KEY_FILTER_SHORT_TRACKS = "filter_short_tracks";
    public static final String KEY_MIN_TRACK_DURATION = "min_track_duration";
    public static final String KEY_NORMALIZATION_ENABLED = "normalization_enabled";
    public static final String KEY_NORMALIZATION_LOUDNESS = "normalization_loudness";
    public static final String KEY_SCAN_DIRECTORY = "scan_directory";
    public static final String KEY_KEEP_SCREEN_ON = "keep_screen_on";
    private static final String KEY_CROSSFADE_DURATION = "crossfade_duration";
    private static final String KEY_CROSSFADE_ENABLED = "crossfade_enabled";
    private static final String KEY_DEVELOPER_OPTIONS_ENABLED = "developer_options_enabled";
    private static final String KEY_HAPTIC_ENABLED = "haptic_enabled";
    private static final String KEY_PREFER_TRACK_ART = "prefer_track_art";
    private static final String KEY_SLEEP_TIMER_DURATION = "sleep_timer_duration";
    private static final String KEY_SLEEP_TIMER_ENABLED = "sleep_timer_enabled";
    private static final String KEY_SPLASH_ENABLED = "splash_enabled";
    private static final String KEY_THEME_MODE = "theme_mode";
    public static final String KEY_DISABLE_GLASS_OBSCURA = "disable_glass_obscura";
    private static final String PREFS_NAME = "theme_prefs";

    private Button btnResetScanDirectory, buttonSleepTimerAction;
    private Dropdown dropdownTheme, dropdownBlurStyle;
    private BlurManager blurManager;
    private Dropdown dropdownLanguage;
    private TextField editCustomMinutes;
    private LinearProgressBar indicatorCrossfade, indicatorMinDuration, indicatorNormalizationLoudness;
    private LinearLayout layoutAboutMusic, layoutCustomDuration, layoutDeveloperOptions, layoutScanDirectory, layoutSleepTimerDuration, layoutTrashBin, layoutAccountManagement;
    private SharedPreferences prefs;
    private RadioGroup radioGroupSleepDuration;
    private Switch switchAllFilesAccess, switchCrossfade, switchFilterShort, switchHaptic, switchNormalization, switchPreferTrackArt, switchShowSpectrum, switchSleepTimer, switchSplashScreen, switchAutoDetectLanguage, switchDisableBlur, switchKeepScreenOn, switchSmartLyrics;
    private xime.ui.view.TextView textScanDirectory, textTimerStatus, textBlurStyle;
    private final ActivityResultLauncher<Uri> directoryPickerLauncher = registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), uri -> {
        if (uri != null) {
            try {
                requireActivity().getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                String path = getPathFromTreeUri(uri);
                if (path != null && !path.isEmpty()) {
                    prefs.edit().putString(KEY_SCAN_DIRECTORY, path).apply();
                    textScanDirectory.setText(path);
                    Toast.makeText(requireContext(), "Scan directory updated to: " + path, Toast.LENGTH_SHORT).show();
                    Intent scannerIntent = new Intent(requireContext(), MusicScannerService.class);
                    requireContext().stopService(scannerIntent);
                    requireContext().startService(scannerIntent);
                }
            } catch (Exception e) {
                Toast.makeText(requireContext(), "Failed to update scan directory", Toast.LENGTH_SHORT).show();
            }
        }
    });
    private ThemeManager themeManager;
    private TrackViewModel trackViewModel;
    private int aboutMusicClickCount = 0;
    private long lastAboutClickTime = 0;
    private int headerTitleClickCount = 0;
    private long lastHeaderClickTime = 0;

    public static boolean isSplashEnabled(Context context) {
        return context.getSharedPreferences(PREFS_NAME, 0).getBoolean(KEY_SPLASH_ENABLED, true);
    }

    public static boolean isHapticEnabled(Context context) {
        return context.getSharedPreferences(PREFS_NAME, 0).getBoolean(KEY_HAPTIC_ENABLED, true);
    }

    public static boolean isKeepScreenOn(Context context) {
        return context.getSharedPreferences(PREFS_NAME, 0).getBoolean(KEY_KEEP_SCREEN_ON, false);
    }

    public static int getThemeMode(Context context) {
        return context.getSharedPreferences(PREFS_NAME, 0).getInt(KEY_THEME_MODE, 2);
    }

    public static boolean preferTrackArt(Context context) {
        return context.getSharedPreferences(PREFS_NAME, 0).getBoolean(KEY_PREFER_TRACK_ART, false);
    }

    public static boolean isCrossfadeEnabled(Context context) {
        return context.getSharedPreferences(PREFS_NAME, 0).getBoolean(KEY_CROSSFADE_ENABLED, true);
    }

    public static int getCrossfadeDuration(Context context) {
        return context.getSharedPreferences(PREFS_NAME, 0).getInt(KEY_CROSSFADE_DURATION, 3);
    }

    public static String getScanDirectory(Context context) {
        return context.getSharedPreferences(PREFS_NAME, 0).getString(KEY_SCAN_DIRECTORY, Environment.getExternalStorageDirectory().getAbsolutePath());
    }

    public static boolean isNormalizationEnabled(Context context) {
        return context.getSharedPreferences(PREFS_NAME, 0).getBoolean(KEY_NORMALIZATION_ENABLED, true);
    }

    public static float getNormalizationLoudness(Context context) {
        return context.getSharedPreferences(PREFS_NAME, 0).getInt(KEY_NORMALIZATION_LOUDNESS, 80) / 100.0f;
    }

    public static void applyTheme(Context context) {
        int mode = getThemeMode(context);
        AppCompatDelegate.setDefaultNightMode(mode == 0 ? AppCompatDelegate.MODE_NIGHT_NO : (mode == 1 ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM));
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        this.prefs = requireContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.themeManager = ThemeManager.getInstance(requireContext());
        this.trackViewModel = new ViewModelProvider(requireActivity()).get(TrackViewModel.class);
        initViews(view);
        setupHeader(view);
        hideFab();
        loadSettings(view);
        setupListeners();
    }

    private void initViews(View view) {
        this.switchSplashScreen = view.findViewById(R.id.switch_splash_screen);
        this.switchHaptic = view.findViewById(R.id.switch_haptic);
        xime.ui.common.Switch switchTabletMode = view.findViewById(R.id.switch_tablet_mode);
        if (switchTabletMode != null) {
            switchTabletMode.setChecked(xime.ui.tablet.TabletModeManager.isEnabled(requireContext()));
            switchTabletMode.setOnCheckedChangeListener((b, isChecked) -> {
                xime.ui.tablet.TabletModeManager.setEnabled(requireContext(), isChecked);
                Toast.makeText(requireContext(), isChecked ? "Tablet Mode enabled" : "Tablet Mode disabled", Toast.LENGTH_SHORT).show();
            });
        }
        this.switchAllFilesAccess = view.findViewById(R.id.switch_all_files_access);
        this.switchShowSpectrum = view.findViewById(R.id.switch_show_spectrum);
        this.switchDisableBlur = view.findViewById(R.id.switch_disable_blur);
        this.switchKeepScreenOn = view.findViewById(R.id.switch_keep_screen_on);
        this.dropdownTheme = view.findViewById(R.id.dropdown_theme);
        this.dropdownBlurStyle = view.findViewById(R.id.dropdown_blur_style);
        this.dropdownLanguage = view.findViewById(R.id.dropdown_language);
        this.switchPreferTrackArt = view.findViewById(R.id.switch_prefer_track_art);
        this.switchCrossfade = view.findViewById(R.id.switch_crossfade);
        this.indicatorCrossfade = view.findViewById(R.id.indicator_crossfade);
        this.switchNormalization = view.findViewById(R.id.switch_normalization);
        this.indicatorNormalizationLoudness = view.findViewById(R.id.indicator_normalization_loudness);
        this.switchSleepTimer = view.findViewById(R.id.switch_sleep_timer);
        this.layoutSleepTimerDuration = view.findViewById(R.id.layout_sleep_timer_duration);
        this.radioGroupSleepDuration = view.findViewById(R.id.radio_group_sleep_duration);
        this.layoutCustomDuration = view.findViewById(R.id.layout_custom_duration);
        this.editCustomMinutes = view.findViewById(R.id.edit_custom_minutes);
        if (this.editCustomMinutes.getEditText() != null)
            this.editCustomMinutes.getEditText().setInputType(2);
        this.buttonSleepTimerAction = view.findViewById(R.id.button_sleep_timer_action);
        this.textTimerStatus = view.findViewById(R.id.text_timer_status);
        this.switchFilterShort = view.findViewById(R.id.switch_filter_short);
        this.indicatorMinDuration = view.findViewById(R.id.indicator_min_duration);
        this.btnResetScanDirectory = view.findViewById(R.id.btn_reset_scan_directory);
        this.layoutScanDirectory = view.findViewById(R.id.layout_scan_directory);
        this.textScanDirectory = view.findViewById(R.id.text_scan_directory);
        this.textBlurStyle = view.findViewById(R.id.text_blur_style);
        this.layoutAboutMusic = view.findViewById(R.id.layout_about_music);
        this.layoutDeveloperOptions = view.findViewById(R.id.layout_developer_options);
        this.layoutTrashBin = view.findViewById(R.id.layout_trash_bin);
        this.layoutAccountManagement = view.findViewById(R.id.card_account_management);
        this.switchAutoDetectLanguage = view.findViewById(R.id.switch_auto_detect_language);
        this.switchSmartLyrics = view.findViewById(R.id.switch_smart_lyrics);
        final View reDetect = view.findViewById(R.id.layout_redetect_language);
        if (reDetect != null) {
            reDetect.setOnClickListener(v -> {
                if (this.trackViewModel == null) return;
                this.trackViewModel.reDetectLanguages();
                Toast.makeText(requireContext(), R.string.redetect_languages_started, Toast.LENGTH_SHORT).show();
            });
        }
    }

    private void loadSettings(View view) {
        this.switchSplashScreen.setChecked(this.prefs.getBoolean(KEY_SPLASH_ENABLED, true));
        this.switchHaptic.setChecked(this.prefs.getBoolean(KEY_HAPTIC_ENABLED, true));
        this.switchShowSpectrum.setChecked(new MediaPrefs(requireContext()).isShowSpectrum());
        if (this.switchAutoDetectLanguage != null) {
            this.switchAutoDetectLanguage.setChecked(this.prefs.getBoolean(KEY_AUTO_DETECT_LANGUAGE, true));
        }
        if (this.switchSmartLyrics != null) {
            this.switchSmartLyrics.setChecked(new MediaPrefs(requireContext()).isSmartLyricsEnabled());
        }
        this.switchDisableBlur.setChecked(this.prefs.getBoolean(KEY_DISABLE_GLASS_OBSCURA, false));
        this.switchKeepScreenOn.setChecked(this.prefs.getBoolean(KEY_KEEP_SCREEN_ON, false));

        if (Build.VERSION.SDK_INT >= 30) {
            boolean isManager = Environment.isExternalStorageManager();
            this.switchAllFilesAccess.setChecked(isManager);
            if (isManager) this.switchAllFilesAccess.setEnabled(false);
        } else this.switchAllFilesAccess.setVisibility(View.GONE);

        String[] themeOptions = {"Light", "Dark", "Follow System"};
        this.dropdownTheme.setItems(themeOptions);
        this.dropdownTheme.setSelection(this.themeManager.getThemeMode());
        
        if (this.dropdownLanguage != null) {
            final String[] langCodes = {"", "en", "ar", "de", "es", "fr", "hi", "in", "it", "ja", "ko", "pt", "ru", "zh-CN"};
            String[] langOptions = {"System Auto", "English", "العربية (Arabic)", "Deutsch (German)", "Español (Spanish)", "Français (French)", "हिन्दी (Hindi)", "Bahasa Indonesia (Indonesian)", "Italiano (Italian)", "日本語 (Japanese)", "한국어 (Korean)", "Português (Portuguese)", "Русский (Russian)", "中文 (Chinese)"};
            this.dropdownLanguage.setItems(langOptions);
            String currentLang = this.prefs.getString("pref_language", "");
            int langSel = 0;
            for (int i = 0; i < langCodes.length; i++) {
                if (langCodes[i].equals(currentLang)) {
                    langSel = i;
                    break;
                }
            }
            this.dropdownLanguage.setSelection(langSel);
        }

        this.switchPreferTrackArt.setChecked(this.prefs.getBoolean(KEY_PREFER_TRACK_ART, false));

        boolean crossfadeEnabled = this.prefs.getBoolean(KEY_CROSSFADE_ENABLED, true);
        this.switchCrossfade.setChecked(crossfadeEnabled);
        this.indicatorCrossfade.setVisibility(crossfadeEnabled ? View.VISIBLE : View.GONE);
        int crossfadeDuration = this.prefs.getInt(KEY_CROSSFADE_DURATION, 3);
        this.indicatorCrossfade.setProgress(crossfadeDuration);
        this.indicatorCrossfade.setLabel("Crossfade Duration: " + crossfadeDuration + "s");

        boolean normalizationEnabled = this.prefs.getBoolean(KEY_NORMALIZATION_ENABLED, true);
        this.switchNormalization.setChecked(normalizationEnabled);
        int loudness = this.prefs.getInt(KEY_NORMALIZATION_LOUDNESS, 80);
        this.indicatorNormalizationLoudness.setProgress(loudness);
        this.indicatorNormalizationLoudness.setLabel("Loudness Level: " + loudness + "%");
        MusicEngine engine = MusicEngine.getInstance(requireContext());
        engine.setNormalizationEnabled(normalizationEnabled);
        engine.setTargetLoudness(loudness / 100.0f);

        boolean sleepTimerEnabled = this.prefs.getBoolean(KEY_SLEEP_TIMER_ENABLED, false);
        this.switchSleepTimer.setChecked(sleepTimerEnabled);
        this.layoutSleepTimerDuration.setVisibility(sleepTimerEnabled ? View.VISIBLE : View.GONE);

        int sleepTimerDuration = this.prefs.getInt(KEY_SLEEP_TIMER_DURATION, 30);
        int radioId = R.id.radio_sleep_custom;
        if (sleepTimerDuration == 15) radioId = R.id.radio_sleep_15min;
        else if (sleepTimerDuration == 30) radioId = R.id.radio_sleep_30min;
        else if (sleepTimerDuration == 60) radioId = R.id.radio_sleep_1hour;
        else if (sleepTimerDuration == 120) radioId = R.id.radio_sleep_2hour;
        this.radioGroupSleepDuration.check(radioId);
        if (radioId == R.id.radio_sleep_custom)
            this.editCustomMinutes.setText(String.valueOf(sleepTimerDuration));

        boolean filterShort = this.prefs.getBoolean(KEY_FILTER_SHORT_TRACKS, false);
        this.switchFilterShort.setChecked(filterShort);
        this.indicatorMinDuration.setVisibility(filterShort ? View.VISIBLE : View.GONE);
        int minDuration = this.prefs.getInt(KEY_MIN_TRACK_DURATION, 30);
        this.indicatorMinDuration.setProgress(minDuration);
        this.indicatorMinDuration.setLabel("Min Duration: " + minDuration + "s");

        boolean developerOptionsEnabled = this.prefs.getBoolean(KEY_DEVELOPER_OPTIONS_ENABLED, false);
        this.layoutDeveloperOptions.setVisibility(developerOptionsEnabled ? View.VISIBLE : View.GONE);
        this.textScanDirectory.setText(this.prefs.getString(KEY_SCAN_DIRECTORY, Environment.getExternalStorageDirectory().getAbsolutePath()));

        
        this.blurManager = new BlurManager(requireContext());
        // Blur version is always Legacy (version selector removed); style stays user-configurable
        this.blurManager.setBlurVersion(BlurManager.VERSION_LEGACY);
        if (this.dropdownBlurStyle != null) {
            updateBlurStyleDropdown();
            updateBlurDropdownsState(this.prefs.getBoolean(KEY_DISABLE_GLASS_OBSCURA, false));
            // The style is picked here. It decides which of the two blurs the
            // panels are drawn with, so it is applied to every glass panel the
            // moment it is changed.
            this.dropdownBlurStyle.setOnItemSelectedListener((position, item) -> {
                if (this.blurManager == null) return;
                String newStyle = this.blurManager.isAdaptive()
                        ? (position == 1 ? "aura" : "obscura") : (position == 1 ? "crystal" : "glass");
                if (!newStyle.equals(this.blurManager.getBlurStyle())) {
                    this.blurManager.setBlurStyle(newStyle);
                    if (getActivity() != null) getActivity().recreate();
                }
            });
        }

        updateSleepTimerUI();
        xime.ui.view.TextView versionView = view.findViewById(R.id.text_app_version);
        if (versionView != null)
            versionView.setText(ConfigProjectBuild.getDisplayVersion(getString(R.string.app_version_format)));
    }

    private void updateBlurDropdownsState(boolean isBlurDisabled) {
        boolean enabled = !isBlurDisabled;
        if (this.dropdownBlurStyle != null) {
            this.dropdownBlurStyle.setEnabled(enabled);
        }
        if (this.textBlurStyle != null) {
            this.textBlurStyle.setAlpha(enabled ? 1.0f : 0.4f);
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        if (Build.VERSION.SDK_INT >= 30 && this.switchAllFilesAccess != null) {
            boolean isManager = Environment.isExternalStorageManager();
            this.switchAllFilesAccess.setChecked(isManager);
            if (isManager) this.switchAllFilesAccess.setEnabled(false);
        }
    }

    
    private void updateBlurStyleDropdown() {
        if (this.dropdownBlurStyle == null) return;
        boolean isAdaptive = this.blurManager.isAdaptive();
        String[] styleOptions = isAdaptive ? new String[]{"Obscura", "Aura"} : new String[]{"Glass", "Crystal"};
        this.dropdownBlurStyle.setItems(styleOptions);
        
        String currentStyle = this.blurManager.getBlurStyle();
        int sel = 0;
        if (isAdaptive && "aura".equals(currentStyle)) sel = 1;
        if (!isAdaptive && "crystal".equals(currentStyle)) sel = 1;
        this.dropdownBlurStyle.setSelection(sel);
    }
    
    public void handleFooterSettingsLongPress() {
        if (isAdded()) {
            this.prefs.edit().putBoolean(KEY_DEVELOPER_OPTIONS_ENABLED, true).apply();
            this.layoutDeveloperOptions.setVisibility(View.VISIBLE);
            Toast.makeText(requireContext(), "Developer Options Unlocked", Toast.LENGTH_SHORT).show();
        }
    }

    public void recordFooterSettingsClick() {
    }

    private void setupListeners() {
        this.switchSplashScreen.setOnCheckedChangeListener((view, isChecked) -> this.prefs.edit().putBoolean(KEY_SPLASH_ENABLED, isChecked).apply());
        this.switchHaptic.setOnCheckedChangeListener((view, isChecked) -> {
            this.prefs.edit().putBoolean(KEY_HAPTIC_ENABLED, isChecked).apply();
            HapticRuntime.getInstance(requireContext()).setEnabled(isChecked);
        });
        this.switchShowSpectrum.setOnCheckedChangeListener((view, isChecked) -> {
            new MediaPrefs(requireContext()).saveShowSpectrum(isChecked);
            Intent intent = new Intent("xime.media.SPECTRUM_VISIBILITY_CHANGED");
            intent.putExtra("visible", isChecked);
            LocalBroadcastManager.getInstance(requireContext()).sendBroadcast(intent);
        });
        this.switchDisableBlur.setOnCheckedChangeListener((view, isChecked) -> {
            this.prefs.edit().putBoolean(KEY_DISABLE_GLASS_OBSCURA, isChecked).apply();
            if (this.blurManager != null) {
                this.blurManager.setBlurDisabled(isChecked);
            }
            updateBlurDropdownsState(isChecked);
            if (getActivity() != null && getActivity().getWindow() != null) {
                getActivity().getWindow().getDecorView().invalidate();
            }
        });
        this.switchKeepScreenOn.setOnCheckedChangeListener((view, isChecked) -> {
            this.prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, isChecked).apply();
            if (getActivity() instanceof BaseActivity) {
                ((BaseActivity) getActivity()).applyKeepScreenOn();
            }
        });
        this.switchAllFilesAccess.setOnCheckedChangeListener((view, isChecked) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                if (Environment.isExternalStorageManager()) {
                    if (!isChecked) {
                        // If user tries to turn it off, we can't really do that easily from app
                        // but we should keep it checked if they have permission
                        switchAllFilesAccess.setChecked(true);
                        switchAllFilesAccess.setEnabled(false);
                    }
                } else {
                    if (isChecked) {
                        showAllFilesAccessDialog();
                        switchAllFilesAccess.setChecked(false);
                    }
                }
            }
        });
        this.dropdownTheme.setOnItemSelectedListener((position, item) -> {
            if (position == themeManager.getThemeMode()) return;
            themeManager.setThemeMode(position);
            themeManager.applyTheme();
            AppCompatDelegate.setDefaultNightMode(position == 0 ? AppCompatDelegate.MODE_NIGHT_NO : (position == 1 ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM));
            prefs.edit().putInt(KEY_THEME_MODE, position).apply();
            if (getActivity() != null) getActivity().recreate();
        });

        if (this.dropdownLanguage != null) {
            final String[] langCodes = {"", "en", "ar", "de", "es", "fr", "hi", "in", "it", "ja", "ko", "pt", "ru", "zh-CN"};
            this.dropdownLanguage.setOnItemSelectedListener((position, item) -> {
                String selectedCode = langCodes[position];
                prefs.edit().putString("pref_language", selectedCode).apply();
                LocaleListCompat appLocale = selectedCode.isEmpty() ? LocaleListCompat.getEmptyLocaleList() : LocaleListCompat.forLanguageTags(selectedCode);
                AppCompatDelegate.setApplicationLocales(appLocale);
            });
        }
        this.switchPreferTrackArt.setOnCheckedChangeListener((view, isChecked) -> {
            this.prefs.edit().putBoolean(KEY_PREFER_TRACK_ART, isChecked).apply();
            if (this.trackViewModel != null) this.trackViewModel.refreshFilteredTracks();
        });
        if (this.switchAutoDetectLanguage != null) {
            this.switchAutoDetectLanguage.setOnCheckedChangeListener((view, isChecked) -> {
                this.prefs.edit().putBoolean(KEY_AUTO_DETECT_LANGUAGE, isChecked).apply();
                if (isChecked && this.trackViewModel != null) {
                    this.trackViewModel.runAutoDetectLanguage();
                }
            });
        }
        if (this.switchSmartLyrics != null) {
            this.switchSmartLyrics.setOnCheckedChangeListener((view, isChecked) -> {
                new MediaPrefs(requireContext()).setSmartLyricsEnabled(isChecked);
                // What was resolved before is not what should be served now.
                xime.media.music.lyrics.LyricsSystem.clearCache();
            });
        }
        this.switchCrossfade.setOnCheckedChangeListener((view, isChecked) -> {
            this.prefs.edit().putBoolean(KEY_CROSSFADE_ENABLED, isChecked).apply();
            this.indicatorCrossfade.setVisibility(isChecked ? View.VISIBLE : View.GONE);
            MusicEngine.getInstance(requireContext()).setCrossfadeDuration(isChecked ? prefs.getInt(KEY_CROSSFADE_DURATION, 1) : 0);
        });
        this.indicatorCrossfade.setOnSeekBarChangeListener(new LinearProgressBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(LinearProgressBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    bar.setLabel("Crossfade Duration: " + progress + "s");
                    prefs.edit().putInt(KEY_CROSSFADE_DURATION, progress).apply();
                    if (switchCrossfade.isChecked())
                        MusicEngine.getInstance(requireContext()).setCrossfadeDuration(progress);
                }
            }

            @Override
            public void onStartTrackingTouch(LinearProgressBar bar) {
            }

            @Override
            public void onStopTrackingTouch(LinearProgressBar bar) {
            }
        });
        this.switchNormalization.setOnCheckedChangeListener((view, isChecked) -> {
            this.prefs.edit().putBoolean(KEY_NORMALIZATION_ENABLED, isChecked).apply();
            MusicEngine.getInstance(requireContext()).setNormalizationEnabled(isChecked);
        });
        this.indicatorNormalizationLoudness.setOnSeekBarChangeListener(new LinearProgressBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(LinearProgressBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    bar.setLabel("Loudness Level: " + progress + "%");
                    prefs.edit().putInt(KEY_NORMALIZATION_LOUDNESS, progress).apply();
                    MusicEngine.getInstance(requireContext()).setTargetLoudness(progress / 100.0f);
                }
            }

            @Override
            public void onStartTrackingTouch(LinearProgressBar bar) {
            }

            @Override
            public void onStopTrackingTouch(LinearProgressBar bar) {
            }
        });
        this.switchSleepTimer.setOnCheckedChangeListener((view, isChecked) -> {
            this.prefs.edit().putBoolean(KEY_SLEEP_TIMER_ENABLED, isChecked).apply();
            this.layoutSleepTimerDuration.setVisibility(isChecked ? View.VISIBLE : View.GONE);
            updateSleepTimerUI();
        });
        this.radioGroupSleepDuration.setOnCheckedChangeListener((group, checkedId) -> {
            int duration = 30;
            if (checkedId == R.id.radio_sleep_15min) duration = 15;
            else if (checkedId == R.id.radio_sleep_30min) duration = 30;
            else if (checkedId == R.id.radio_sleep_1hour) duration = 60;
            else if (checkedId == R.id.radio_sleep_2hour) duration = 120;
            else if (checkedId == R.id.radio_sleep_custom) {
                layoutCustomDuration.setVisibility(View.VISIBLE);
                String customText = editCustomMinutes.getText();
                duration = customText.isEmpty() ? 30 : Integer.parseInt(customText);
            }
            if (checkedId != R.id.radio_sleep_custom) layoutCustomDuration.setVisibility(View.GONE);
            this.prefs.edit().putInt(KEY_SLEEP_TIMER_DURATION, duration).apply();
        });
        this.editCustomMinutes.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (radioGroupSleepDuration.getCheckedRadioButtonId() == R.id.radio_sleep_custom) {
                    try {
                        int dur = Integer.parseInt(s.toString());
                        if (dur > 0 && dur <= 480)
                            prefs.edit().putInt(KEY_SLEEP_TIMER_DURATION, dur).apply();
                    } catch (Exception ignored) {
                    }
                }
            }
        });
        this.buttonSleepTimerAction.setOnClickListener(v -> {
            if (SleepTimerManager.isTimerActive()) {
                SleepTimerManager.cancelTimer();
                updateSleepTimerUI();
                Toast.makeText(requireContext(), "Sleep timer cancelled", Toast.LENGTH_SHORT).show();
            } else {
                int dur = prefs.getInt(KEY_SLEEP_TIMER_DURATION, 30);
                SleepTimerManager.startTimer(requireContext(), dur);
                updateSleepTimerUI();
                Toast.makeText(requireContext(), "Sleep timer started for " + dur + " minutes", Toast.LENGTH_SHORT).show();
            }
        });
        this.switchFilterShort.setOnCheckedChangeListener((view, isChecked) -> {
            this.prefs.edit().putBoolean(KEY_FILTER_SHORT_TRACKS, isChecked).apply();
            this.indicatorMinDuration.setVisibility(isChecked ? View.VISIBLE : View.GONE);
            if (this.trackViewModel != null) {
                this.trackViewModel.refreshFilteredTracks();
                this.trackViewModel.refreshTracks();
            }
        });
        this.indicatorMinDuration.setOnSeekBarChangeListener(new LinearProgressBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(LinearProgressBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    bar.setLabel("Min Duration: " + progress + "s");
                    prefs.edit().putInt(KEY_MIN_TRACK_DURATION, progress).apply();
                }
            }

            @Override
            public void onStartTrackingTouch(LinearProgressBar bar) {
            }

            @Override
            public void onStopTrackingTouch(LinearProgressBar bar) {
                if (trackViewModel != null) {
                    trackViewModel.refreshFilteredTracks();
                    trackViewModel.refreshTracks();
                }
            }
        });
        this.layoutAboutMusic.setOnClickListener(v -> handleAboutMusicClick());
        View dlGen = getView() != null ? getView().findViewById(R.id.layout_dl_general) : null;
        if (dlGen != null) dlGen.setOnClickListener(v -> com.xoeris.android.app.musify.utils.DownloadSettingsSheetHelper.showGeneralSheet(getActivity()));
        View dlDir = getView() != null ? getView().findViewById(R.id.layout_dl_directory) : null;
        if (dlDir != null) dlDir.setOnClickListener(v -> com.xoeris.android.app.musify.utils.DownloadSettingsSheetHelper.showDirectorySheet(getActivity()));
        View dlFmt = getView() != null ? getView().findViewById(R.id.layout_dl_format) : null;
        if (dlFmt != null) dlFmt.setOnClickListener(v -> com.xoeris.android.app.musify.utils.DownloadSettingsSheetHelper.showFormatSheet(getActivity()));
        View dlNet = getView() != null ? getView().findViewById(R.id.layout_dl_network) : null;
        if (dlNet != null) dlNet.setOnClickListener(v -> com.xoeris.android.app.musify.utils.DownloadSettingsSheetHelper.showNetworkSheet(getActivity()));
        View dlCmd = getView() != null ? getView().findViewById(R.id.layout_dl_custom_cmd) : null;
        if (dlCmd != null) dlCmd.setOnClickListener(v -> com.xoeris.android.app.musify.utils.DownloadSettingsSheetHelper.showCustomCommandSheet(getActivity()));
        
        this.layoutTrashBin.setOnClickListener(v -> startActivity(new Intent(requireContext(), TrashBinActivity.class)));
        if (this.layoutAccountManagement != null) {
            this.layoutAccountManagement.setVisibility(View.GONE);
        }
        this.btnResetScanDirectory.setOnClickListener(v -> {
            String defaultDir = Environment.getExternalStorageDirectory().getAbsolutePath();
            prefs.edit().putString(KEY_SCAN_DIRECTORY, defaultDir).apply();
            textScanDirectory.setText(defaultDir);
            Toast.makeText(requireContext(), "Scan directory reset", Toast.LENGTH_SHORT).show();
            Intent scanner = new Intent(requireContext(), MusicScannerService.class);
            requireContext().stopService(scanner);
            requireContext().startService(scanner);
        });
        this.layoutScanDirectory.setOnClickListener(v -> {
            String curDir = prefs.getString(KEY_SCAN_DIRECTORY, Environment.getExternalStorageDirectory().getAbsolutePath());
            com.xoeris.android.app.musify.utils.DownloadSettingsSheetHelper.showScanDirectoryBottomSheet(
                    getActivity(),
                    curDir,
                    newPath -> {
                        prefs.edit().putString(KEY_SCAN_DIRECTORY, newPath).apply();
                        textScanDirectory.setText(newPath);
                        Toast.makeText(requireContext(), "Scan directory updated to: " + newPath, Toast.LENGTH_SHORT).show();
                        Intent scanner = new Intent(requireContext(), MusicScannerService.class);
                        requireContext().stopService(scanner);
                        requireContext().startService(scanner);
                        if (trackViewModel != null) trackViewModel.refreshTracks();
                    },
                    () -> {
                        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
                            showAllFilesAccessDialog();
                        } else {
                            showManualDirectoryPicker();
                        }
                    });
        });
    }

    private void showAllFilesAccessDialog() {
        Window.showCrystalPanel(requireContext(), requireActivity().getWindow().getDecorView().getWindowToken(), requireActivity().getWindow().getDecorView(), "All Files Access", "Enable root directory scanning?", "YES", "NO", this::openAllFilesAccessSettings, null);
    }

    private void openAllFilesAccessSettings() {
        try {
            Intent intent = new Intent("android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION");
            intent.setData(Uri.parse("package:" + requireContext().getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            startActivity(new Intent("android.settings.MANAGE_ALL_FILES_ACCESS_PERMISSION"));
        }
    }

    private void showManualDirectoryPicker() {
        try {
            this.directoryPickerLauncher.launch(null);
        } catch (Exception e) {
            Toast.makeText(requireContext(), "Unable to open picker", Toast.LENGTH_SHORT).show();
        }
    }

    private void updateSleepTimerUI() {
        boolean active = SleepTimerManager.isTimerActive();
        this.buttonSleepTimerAction.setText(active ? "Cancel Timer" : "Start Timer");
        if (active) {
            long rem = SleepTimerManager.getRemainingTime();
            this.textTimerStatus.setText(String.format(Locale.getDefault(), "Timer active: %02d:%02d remaining", (rem / 60000), (rem % 60000) / 1000));
            this.textTimerStatus.setVisibility(View.VISIBLE);
        } else this.textTimerStatus.setVisibility(View.GONE);
        this.layoutCustomDuration.setVisibility(this.radioGroupSleepDuration.getCheckedRadioButtonId() == R.id.radio_sleep_custom ? View.VISIBLE : View.GONE);
    }

    private void handleAboutMusicClick() {
        long now = System.currentTimeMillis();
        if (now - lastAboutClickTime > 2000) aboutMusicClickCount = 0;
        aboutMusicClickCount++;
        lastAboutClickTime = now;
        if (aboutMusicClickCount >= 7) {
            prefs.edit().putBoolean(KEY_DEVELOPER_OPTIONS_ENABLED, true).apply();
            layoutDeveloperOptions.setVisibility(View.VISIBLE);
            Toast.makeText(requireContext(), "Developer Options Enabled", Toast.LENGTH_SHORT).show();
            aboutMusicClickCount = 0;
        }
    }

    private String getPathFromTreeUri(Uri uri) {
        if (uri == null || !"com.android.externalstorage.documents".equals(uri.getAuthority()))
            return null;
        String[] split = DocumentsContract.getTreeDocumentId(uri).split(":");
        if (split.length < 2) return "";
        if ("primary".equalsIgnoreCase(split[0]))
            return Environment.getExternalStorageDirectory() + "/" + split[1];
        return "/storage/" + split[0] + "/" + split[1];
    }

    private void handleHeaderTitleClick() {
        if (isAdded()) {
            long now = System.currentTimeMillis();
            if (now - lastHeaderClickTime > 2000) headerTitleClickCount = 0;
            headerTitleClickCount++;
            lastHeaderClickTime = now;
            if (headerTitleClickCount >= 7) {
                headerTitleClickCount = 0;
                showNameInputDialog();
            } else if (headerTitleClickCount > 2) {
                Toast.makeText(requireContext(), "Tap " + (7 - headerTitleClickCount) + " more times to change your name", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void showNameInputDialog() {
        final Context context = getContext();
        if (context == null) return;
        View dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_set_name, null);
        final TextField nameInput = dialogView.findViewById(R.id.nameInput);
        nameInput.setText(AccountManager.getUserDisplayName(context));
        final Dialog dialog = new Dialog(context);
        dialog.setContentView(dialogView);
        if (getActivity() != null)
            dialog.setToken(getActivity().getWindow().getDecorView().getWindowToken());
        android.view.WindowManager.LayoutParams params = dialog.getLayoutParams2();
        params.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
        dialogView.findViewById(R.id.btn_save).setOnClickListener(v -> {
            String name = nameInput.getText().trim();
            if (!name.isEmpty()) {
                AccountManager.setUserName(context, name);
                Toast.makeText(context, "Name updated: " + name, Toast.LENGTH_SHORT).show();
                dialog.dismiss();
            }
        });
        dialogView.findViewById(R.id.btn_cancel).setOnClickListener(v -> dialog.dismiss());
        dialogView.findViewById(R.id.btn_system).setOnClickListener(v -> {
            AccountManager.clearUserName(context);
            Toast.makeText(context, "Reset to system name", Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });
        dialog.show();
        Window.applyGlassToPanel(dialog, getActivity().getWindow().getDecorView());
    }

    private void hideFab() {
        if (getActivity() instanceof MainActivity) {
            View fab = ((MainActivity) getActivity()).getFab();
            if (fab != null) fab.setVisibility(View.GONE);
        }
    }

    private void setupHeader(View view) {
        if (getActivity() instanceof MainActivity) {
            MainActivity activity = (MainActivity) getActivity();
            activity.onFragmentAttached("Settings", view.findViewById(R.id.nestedScrollView), null);
            HeaderMenu header = activity.getHeaderAction();
            if (header != null && header.getBigTitle() != null)
                header.getBigTitle().setOnClickListener(v -> handleHeaderTitleClick());
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (this.prefs != null)
            this.prefs.edit().putBoolean(KEY_DEVELOPER_OPTIONS_ENABLED, false).apply();
    }
}

