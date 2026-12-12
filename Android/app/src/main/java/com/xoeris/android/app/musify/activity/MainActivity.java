package com.xoeris.android.app.musify.activity;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import com.xoeris.android.app.musify.R;
import com.bumptech.glide.Glide;
import com.xoeris.android.app.musify.databinding.ActivityMainBinding;
import com.xoeris.android.app.musify.manager.MusicManager;
import com.xoeris.android.app.musify.utils.GlobalMiniPlayerManager;
import com.xoeris.android.app.musify.viewmodel.TrackViewModel;
import com.xoeris.android.app.musify.fragment.LyricsManagerFragment;
import com.xoeris.android.app.musify.fragment.DownloadFragment;
import com.xoeris.android.app.musify.fragment.HomeFragment;
import com.xoeris.android.app.musify.fragment.SelectionActionHandler;
import com.xoeris.android.app.musify.fragment.LanguageFragment;
import com.xoeris.android.app.musify.fragment.LibraryFragment;
import com.xoeris.android.app.musify.fragment.PlaylistFragment;
import com.xoeris.android.app.musify.fragment.SettingsFragment;

import xime.ui.menu.FloatingMenu;
import xime.ui.menu.SubHeaderMenu;
import xime.media.ui.MediaPlayerView;
import xime.ui.menu.HeaderMenu;
import xime.ui.menu.SideHeaderMenu;
import xime.ui.menu.FooterMenu;
import xime.media.ui.OrbitLayout;
import xime.ui.layout.FlowLayout;
import java.util.ArrayList;
import java.util.List;

import xime.media.entity.TrackEntity;
import xime.media.music.MusicEngine;
import xime.media.Metadata;
import com.xoeris.android.app.musify.viewmodel.MusicViewModel;

/* MainActivity restoration. */
public class MainActivity extends BaseActivity implements xime.media.ui.PlayerActivityLifecycleCallbacks.PlayerHost {
    private static final int PERMISSION_REQUEST_CODE = 101;
    private static final String TAG = "MainActivity";
    private SettingsFragment settingsFragment;
    private DownloadFragment downloadFragment;
    private ActivityMainBinding binding;
    private LyricsManagerFragment lyricsManagerFragment;
    private HomeFragment homeFragment;
    private LibraryFragment libraryFragment;
    private MusicEngine musicEngine;
    private PlaylistFragment playlistFragment;
    private LanguageFragment languageFragment;
    private MusicViewModel musicViewModel;

    public HeaderMenu getHeaderAction() {
        return this.binding.headerAction;
    }

    /** The bar at the bottom of the screen, with the navigation in it. */
    public xime.ui.menu.FooterMenu getBottomNavigation() {
        return this.binding.bottomNavigation;
    }

    public View getFab() {
        return null;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        xime.ui.menu.BackNavigation.toHomeTab(this, R.id.bottom_navigation, R.id.nav_home);
        super.onCreate(savedInstanceState);
        this.binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(this.binding.getRoot());
        this.musicEngine = MusicEngine.getInstance(this);

        // Initialize ViewModel to get access to the Music Service binder
        this.musicViewModel = new ViewModelProvider(this).get(MusicViewModel.class);

        if (savedInstanceState != null) {
            this.selectedTabId = savedInstanceState.getInt("KEY_SELECTED_TAB_ID", R.id.nav_home);
        }
        setupInsets();
        // SideHeaderMenu removed in open-source build.
        checkPermissions();
        setupBottomNavigation();
        setupToolbar();
        setupObservers();

        setupGlassBlur();
        handleIntent(getIntent());
        startMusicScanner();
        setupAssistantFab();

    }

    private void startMusicScanner() {
        Intent intent = new Intent(this, com.xoeris.android.app.musify.service.MusicScannerService.class);
        startService(intent);
    }

    @Override
    protected void onReflectLayoutReload(xime.ui.layout.ReflectLayout engine) {
        new ViewModelProvider(this).get(TrackViewModel.class).scanDeviceForMusic();
        engine.postDelayed(() -> engine.setReloading(false), 500L);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    /** The tab a screen's main bar asked for. */
    public static final String EXTRA_OPEN_TAB = "open_tab";

    private void handleIntent(Intent intent) {
        final int tab = intent == null ? 0 : intent.getIntExtra(EXTRA_OPEN_TAB, 0);
        if (tab != 0) {
            intent.removeExtra(EXTRA_OPEN_TAB);
            this.binding.bottomNavigation.post(() -> this.binding.bottomNavigation.performItemSelection(tab));
        }
        Uri uri;
        if (intent != null && Intent.ACTION_VIEW.equals(intent.getAction()) && (uri = intent.getData()) != null) {
            Log.d(TAG, "Handling VIEW intent for URI: " + uri);
            Metadata metadata = Metadata.fromUri(this, uri);
            if (metadata != null) {
                MusicManager.getInstance(this).play(metadata);
            }
        }
    }

    private void setupToolbar() {
        this.binding.headerAction.setTitle("musify");
        updateHeaderButton(R.id.nav_home);
    }

    public enum NavType { EXIT, BACK, NONE }

    private void updateHeaderButton(int fragmentId) {
        if (fragmentId == R.id.nav_home) {
            setNavButtonType(NavType.EXIT);
        } else {
            setNavButtonType(NavType.BACK);
        }
    }

    private void setNavButtonType(NavType type) {
        if (this.binding.navExitButton == null) return;
        
        switch (type) {
            case EXIT:
                this.binding.navExitButton.setVisibility(View.VISIBLE);
                this.binding.navExitButton.setImageResource(R.drawable.ic_exit);
                this.binding.navExitButton.setContentDescription("Exit App");
                this.binding.navExitButton.setOnClickListener(v -> {
                    if (leaveSelectionIfAny()) return;
                    finishAffinity();
                });
                break;
            case BACK:
                this.binding.navExitButton.setVisibility(View.VISIBLE);
                this.binding.navExitButton.setImageResource(R.drawable.ic_arrow_back);
                this.binding.navExitButton.setContentDescription("Go to Home");
                this.binding.navExitButton.setOnClickListener(v -> {
                    if (leaveSelectionIfAny()) return;
                    this.binding.bottomNavigation.performItemSelection(R.id.nav_home);
                });
                break;
            case NONE:
                this.binding.navExitButton.setVisibility(View.GONE);
                break;
        }
    }

    /**
     * Lets the screen that is showing leave its multi selection.
     *
     * @return true when there was a selection to leave.
     */
    @Override
    public void onBackPressed() {
        // The back button leaves the multi selection first, and the screen
        // after that.
        if (leaveSelectionIfAny()) return;
        super.onBackPressed();
    }

    private void setupGlassBlur() {
        View activityRoot = findViewById(android.R.id.content);
        View contentLayer = this.binding.mainContentLayer;
        if (contentLayer != null) {
            contentLayer.setBackgroundColor(this.surfaceColor);
        }
        if (activityRoot != null) {
            this.binding.headerAction.setBlurRootView(activityRoot);
            // SideHeaderMenu removed in open-source build.
            this.binding.bottomNavigation.setBlurRootView(activityRoot);
            GlobalMiniPlayerManager.updateBlurRoot(activityRoot);
            this.binding.headerAction.refreshImmediately();
            // SideHeaderMenu removed in open-source build.
            this.binding.bottomNavigation.refreshImmediately();
        }
    }

    @Override
    protected void onResume() {
        this.shouldAnimateOnResume = false;
        super.onResume();
        applyDynamicColors();
        setupGlassBlur();
        this.binding.headerAction.setTitleColor(this.onBackgroundColor);
        updateHeaderButton(this.binding.bottomNavigation.getSelectedItemId());
        GlobalMiniPlayerManager.setExtraBottomOffset(this, dpToPx(8));
        GlobalMiniPlayerManager.bringToFront(this);
        if (this.musicEngine != null) {
            com.xoeris.android.app.musify.cloud.MusifySyncClient.getInstance(this).start(this.musicEngine);
        }
        
        this.binding.getRoot().postDelayed(() -> this.shouldAnimateOnResume = true, 500L);
        updateAccountProfileIcon();
    }


    private void updateAccountProfileIcon() {
        // SideHeaderMenu removed in open-source build.
        return;
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(this.binding.staticBottomContainer, (v, insets) -> {
            int navigationBarHeight = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), navigationBarHeight);
            return insets;
        });
    }

    private void setupBottomNavigation() {
        // This activity uses the full-width floating bar; keep that width mode
        // even when the MPW overlay later docks beside it.
        this.binding.bottomNavigation.setMenuType(FooterMenu.MenuType.FLOATING_DEFAULT);
        this.binding.bottomNavigation.setOnItemSelectedListener(new FooterMenu.OnItemSelectedListener() {
            @Override
            public boolean onNavigationItemSelected(MenuItem item) {
                Fragment selectedFragment = null;
                int id = item.getItemId();
                Fragment currentFragment = getSupportFragmentManager().findFragmentById(R.id.nav_host_fragment);
                if ((currentFragment instanceof SettingsFragment) && id == R.id.nav_settings) {
                    ((SettingsFragment) currentFragment).recordFooterSettingsClick();
                }
                // An action of a list that is picking rows belongs to the
                // screen that is showing, not to the navigation.
                if (currentFragment instanceof SelectionActionHandler
                        && ((SelectionActionHandler) currentFragment).onSelectionAction(id)) {
                    return true;
                }
                // Moving to another tab ends the selection, which also removes its bar.
                if (currentFragment instanceof com.xoeris.android.app.musify.fragment.SelectionBackHandler) {
                    ((com.xoeris.android.app.musify.fragment.SelectionBackHandler) currentFragment).onBackForSelection();
                }
                updateHeaderButton(id);
                if (id == R.id.nav_home) {
                    if (homeFragment == null) homeFragment = new HomeFragment();
                    selectedFragment = homeFragment;
                } else if (id == R.id.nav_playlists) {
                    if (playlistFragment == null) playlistFragment = new PlaylistFragment();
                    selectedFragment = playlistFragment;
                } else if (id == R.id.nav_languages) {
                    if (languageFragment == null) languageFragment = new LanguageFragment();
                    selectedFragment = languageFragment;
                } else if (id == R.id.nav_library) {
                    if (libraryFragment == null) libraryFragment = new LibraryFragment();
                    selectedFragment = libraryFragment;
                } else if (id == R.id.nav_lyrics) {
                    if (lyricsManagerFragment == null) lyricsManagerFragment = new LyricsManagerFragment();
                    selectedFragment = lyricsManagerFragment;
                } else if (id == R.id.nav_download) {
                    if (downloadFragment == null) downloadFragment = new DownloadFragment();
                    selectedFragment = downloadFragment;
                } else if (id == R.id.nav_settings) {
                    if (settingsFragment == null) settingsFragment = new SettingsFragment();
                    selectedFragment = settingsFragment;
                }
                if (selectedFragment != null) {
                    selectedTabId = id;
                    loadFragment(selectedFragment);
                    return true;
                }
                return false;
            }

            @Override
            public void onItemLongPressed(MenuItem item) {
                if (item.getItemId() == R.id.nav_settings) {
                    Fragment current = getSupportFragmentManager().findFragmentById(R.id.nav_host_fragment);
                    if (current instanceof SettingsFragment) {
                        ((SettingsFragment) current).handleFooterSettingsLongPress();
                    }
                }
            }
        });
        
        int initialTab = selectedTabId;
        this.binding.bottomNavigation.setSelectedItemId(initialTab);
        Fragment initialFragment = null;
        if (initialTab == R.id.nav_playlists) {
            if (playlistFragment == null) playlistFragment = new PlaylistFragment();
            initialFragment = playlistFragment;
        } else if (initialTab == R.id.nav_languages) {
            if (languageFragment == null) languageFragment = new LanguageFragment();
            initialFragment = languageFragment;
        } else if (initialTab == R.id.nav_library) {
            if (libraryFragment == null) libraryFragment = new LibraryFragment();
            initialFragment = libraryFragment;
        } else if (initialTab == R.id.nav_lyrics) {
            if (lyricsManagerFragment == null) lyricsManagerFragment = new LyricsManagerFragment();
            initialFragment = lyricsManagerFragment;
        } else if (initialTab == R.id.nav_download) {
            if (downloadFragment == null) downloadFragment = new DownloadFragment();
            initialFragment = downloadFragment;
        } else if (initialTab == R.id.nav_settings) {
            if (settingsFragment == null) settingsFragment = new SettingsFragment();
            initialFragment = settingsFragment;
        } else {
            if (this.homeFragment == null) this.homeFragment = new HomeFragment();
            initialFragment = this.homeFragment;
        }
        loadFragment(initialFragment);
    }

    private int selectedTabId = R.id.nav_home;

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("KEY_SELECTED_TAB_ID", selectedTabId);
    }

    public void onFragmentAttached(String title, View scrollRoot, View linkedSearchView) {
        onFragmentAttached(title, scrollRoot, linkedSearchView, 0, null, null, NavType.BACK);
    }

    public void onFragmentAttached(String title, View scrollRoot, View linkedSearchView, NavType navType) {
        onFragmentAttached(title, scrollRoot, linkedSearchView, 0, null, null, navType);
    }

    public void onFragmentAttached(String title, View scrollRoot, View linkedSearchView, int faIcon, int[] faRadialIcons, FloatingMenu.OnLayerSelectedListener faListener) {
        onFragmentAttached(title, scrollRoot, linkedSearchView, faIcon, faRadialIcons, faListener, NavType.BACK);
    }

    public void onFragmentAttached(String title, View scrollRoot, View linkedSearchView, int faIcon, int[] faRadialIcons, FloatingMenu.OnLayerSelectedListener faListener, NavType navType) {
        if (this.binding.headerAction == null) return;
        if ("Home".equals(title)) {
            this.binding.headerAction.setTitles("Welcome Back", "Musify");
        } else {
            this.binding.headerAction.setTitle(title);
        }
        this.binding.headerAction.useSearchControl(linkedSearchView);
        this.binding.headerAction.useFloatingMenu(faIcon, faRadialIcons, faListener);
        setNavButtonType(navType);
        
        if (this.binding.sineReflectEngine != null) {
            this.binding.sineReflectEngine.setReloadUIEnabled(!"Settings".equals(title));
        }
        if (scrollRoot != null) {
            View subHeader = null;
            if (linkedSearchView != null) {
                // Improved detection of SubHeaderAction: climb up from search control
                View parent = (View) linkedSearchView.getParent();
                while (parent != null) {
                    if (parent instanceof SubHeaderMenu) {
                        subHeader = parent;
                        ((SubHeaderMenu) subHeader).setToolbarHeight(this.binding.headerAction.getCollapsedHeight());
                        break;
                    }
                    if (parent.getParent() instanceof View) parent = (View) parent.getParent();
                    else break;
                }
            }
            setupScrollSync(this.binding.headerAction, scrollRoot, subHeader);
        }
    }

    private void setupScrollSync(final HeaderMenu header, View scrollRoot, View subHeader) {
        if (scrollRoot instanceof ViewGroup) {
            ((ViewGroup) scrollRoot).setClipToPadding(false);
        }
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            if (scrollRoot.getParent() == null) return;
            int navHeight = binding.staticBottomContainer.getHeight();
            int overlayHeight = GlobalMiniPlayerManager.getTotalReservedHeight(MainActivity.this);
            int reservedBottom = Math.max(navHeight, overlayHeight);
            int padding = dpToPx(16) + reservedBottom;
            if (scrollRoot.getPaddingBottom() != padding) {
                scrollRoot.setPadding(scrollRoot.getPaddingLeft(), scrollRoot.getPaddingTop(), scrollRoot.getPaddingRight(), padding);
            }

            if (scrollRoot instanceof OrbitLayout) {
                float density = getResources().getDisplayMetrics().density;
                int bottomDp = (int) (padding / density);
                ((OrbitLayout) scrollRoot).setScrollOffsets(100, bottomDp);
            }
        });

        android.view.View.OnScrollChangeListener scrollListener = (v, sx, sy, ox, oy) -> {
            header.updateScroll(sy);
            if (subHeader instanceof SubHeaderMenu) {
                ((SubHeaderMenu) subHeader).updateScroll(sy);
            }
        };

        if (scrollRoot instanceof FlowLayout) {
            scrollRoot.setOnScrollChangeListener(scrollListener);
        } else if (scrollRoot instanceof OrbitLayout) {
            ((OrbitLayout) scrollRoot).clearOnScrollListeners(); // Prevent duplicate listeners
            ((OrbitLayout) scrollRoot).addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                    int scrollY = recyclerView.computeVerticalScrollOffset();
                    header.updateScroll(scrollY);
                    if (subHeader instanceof SubHeaderMenu) {
                        ((SubHeaderMenu) subHeader).updateScroll(scrollY);
                    }
                }
            });
        } else {
            scrollRoot.setOnScrollChangeListener(scrollListener);
        }
        
        // Initial update
        int initialScroll = 0;
        if (scrollRoot instanceof RecyclerView) initialScroll = ((RecyclerView) scrollRoot).computeVerticalScrollOffset();
        else initialScroll = scrollRoot.getScrollY();
        
        header.updateScroll(initialScroll);
        if (subHeader instanceof SubHeaderMenu) {
            ((SubHeaderMenu) subHeader).updateScroll(initialScroll);
        }
    }

    public void openEditorWithTrack(TrackEntity trackEntity) {
        Intent intent = new Intent(this, EditorActivity.class);
        intent.putExtra("trackEntity", (android.os.Parcelable) trackEntity);
        startActivity(intent);
    }

    private void loadFragment(Fragment fragment) {
        getSupportFragmentManager().beginTransaction().replace(R.id.nav_host_fragment, fragment).commit();
    }

    private void setupObservers() {}

    /** Says why before asking; nothing is requested until Continue is pressed. */
    private void checkPermissions() {
        if (!(android.os.Build.VERSION.SDK_INT >= 33
                ? androidx.core.content.ContextCompat.checkSelfPermission(this, "android.permission.READ_MEDIA_AUDIO") != android.content.pm.PackageManager.PERMISSION_GRANTED || androidx.core.content.ContextCompat.checkSelfPermission(this, "android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED || androidx.core.content.ContextCompat.checkSelfPermission(this, "android.permission.RECORD_AUDIO") != android.content.pm.PackageManager.PERMISSION_GRANTED
                : androidx.core.content.ContextCompat.checkSelfPermission(this, "android.permission.READ_EXTERNAL_STORAGE") != android.content.pm.PackageManager.PERMISSION_GRANTED || androidx.core.content.ContextCompat.checkSelfPermission(this, "android.permission.RECORD_AUDIO") != android.content.pm.PackageManager.PERMISSION_GRANTED)) {
            checkPermissionsNow();
            return;
        }
        getWindow().getDecorView().post(() -> xime.ui.dialog.PopupDialog.showChoice(this,
                "Allow access", "Musify needs your audio files, notifications for playback controls, and audio recording for its sound features.",
                "Continue", this::checkPermissionsNow, "Not now", () -> {
                }));
    }

    private void checkPermissionsNow() {
        try {
            android.content.pm.PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), android.content.pm.PackageManager.GET_PERMISSIONS);
            String[] requestedPermissions = info.requestedPermissions;
            if (requestedPermissions != null) {
                List<String> listPermissionsNeeded = new ArrayList<>();
                for (String p : requestedPermissions) {
                    // Filter for common dangerous permissions to avoid requesting signature/normal/special ones
                    // Although requestPermissions is safe for all, filtering keeps it clean.
                    if (ContextCompat.checkSelfPermission(this, p) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        // Skip special permissions that require deep linking to settings
                        if (p.equals("android.permission.MANAGE_EXTERNAL_STORAGE") ||
                            p.equals("android.permission.SYSTEM_ALERT_WINDOW") ||
                            p.equals("android.permission.WRITE_SETTINGS") ||
                            p.equals("android.permission.REQUEST_INSTALL_PACKAGES")) {
                            continue;
                        }
                        listPermissionsNeeded.add(p);
                    }
                }
                if (!listPermissionsNeeded.isEmpty()) {
                    ActivityCompat.requestPermissions(this, listPermissionsNeeded.toArray(new String[0]), PERMISSION_REQUEST_CODE);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Dynamic permission check failed, using fallback", e);
            List<String> fallback = new ArrayList<>();
            fallback.add("android.permission.RECORD_AUDIO");
            if (Build.VERSION.SDK_INT >= 33) {
                fallback.add("android.permission.READ_MEDIA_AUDIO");
                fallback.add("android.permission.POST_NOTIFICATIONS");
            } else {
                fallback.add("android.permission.READ_EXTERNAL_STORAGE");
            }
            List<String> listPermissionsNeeded = new ArrayList<>();
            for (String p : fallback) {
                if (ContextCompat.checkSelfPermission(this, p) != 0) {
                    listPermissionsNeeded.add(p);
                }
            }
            if (!listPermissionsNeeded.isEmpty()) {
                ActivityCompat.requestPermissions(this, listPermissionsNeeded.toArray(new String[0]), PERMISSION_REQUEST_CODE);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 101 && grantResults.length > 0 && grantResults[0] == 0) {
            new ViewModelProvider(this).get(TrackViewModel.class).scanDeviceForMusic();
        }
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
    @Override public boolean isMediaPlayerVisible() { return true; }

    // ── Assistant + Musify Sync ───────────────────────────────────────────────────

    private void setupAssistantFab() {
        xime.ui.layout.BlurLayout assistantFab = findViewById(R.id.fabAssistant);
        if (assistantFab != null) {
            assistantFab.setBlurRootView(findViewById(android.R.id.content));
            assistantFab.setOnClickListener(v -> xesc.ai.assistant.AssistantDialog.show(this));
        }
        setupDevicesButton();
    }

    private void setupDevicesButton() {
        // Devices sync FAB removed in open-source build.
        final android.view.View devicesPill = findViewById(R.id.btnDevicesSync);
        if (devicesPill != null) devicesPill.setVisibility(View.GONE);
        return;
    }

    private void _unused_setupDevicesButton() {
        final xime.ui.layout.BlurLayout devicesPill = findViewById(R.id.btnDevicesSync);
        final android.widget.TextView btnDevices = findViewById(R.id.btnDevicesLabel);
        if (devicesPill == null || btnDevices == null) return;
        devicesPill.setBlurRootView(findViewById(android.R.id.content));

        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(dpToPx(16));
        // Only a light shade over the blurred backdrop; the XIME rim draws the edge.
        bg.setColor(0x401E1E28);
        btnDevices.setBackground(bg);
        devicesPill.setOnClickListener(v ->
                com.xoeris.android.app.musify.cloud.MusifySyncClient.getInstance(this).showDevicePickerDialog(this));

        com.xoeris.android.app.musify.cloud.MusifySyncClient.getInstance(this).addDevicesListener((devs, activeId, other) -> {
            btnDevices.setText(other ? "Muted • Other" : "Devices");
            btnDevices.setTextColor(other ? 0xFF14110A : 0xFFF0F0F5);
            bg.setColor(other ? 0xFFFFC94A : 0x401E1E28);
        });
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Keep MusifySyncClient running across PlaylistActivity / PlayerActivity / background playback.
    }
}
