package com.xoeris.android.app.musify.activity;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.SeekBar;
import xime.ui.view.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.manager.ThemeManager;
import com.xoeris.android.app.musify.optimization.AdvancedRecyclerViewOptimizer;
import com.xoeris.android.app.musify.optimization.DataBindingOptimizer;
import com.xoeris.android.app.musify.optimization.GlideImageOptimizer;
import com.xoeris.android.app.musify.utils.GlobalMiniPlayerManager;
import com.xoeris.android.app.musify.fragment.SettingsFragment;

import java.util.WeakHashMap;

import xime.ui.layout.BlurLayout;
import xime.ui.layout.ReflectLayout;
import xime.media.ui.MediaPlayerView;
import xime.ui.menu.FooterMenu;
import xime.ui.menu.HeaderMenu;
import xime.media.ui.OrbitLayout;
import xime.animation.SpringAnimator;
import xime.haptic.HapticEngine;
import xime.haptic.HapticRuntime;
import xime.ui.activity.Activity;

/* Pure logic base activity restoration. */
public abstract class BaseActivity extends Activity {
    private static BaseActivity activeActivity;
    private static int activeActivityCount = 0;
    private static boolean permissionRequested = false;
    private static final WeakHashMap<ReflectLayout, Boolean> boundReloadEngines = new WeakHashMap<>();
    protected DataBindingOptimizer dataBindingOptimizer;
    protected HapticEngine engineHaptic;
    protected GlideImageOptimizer glideOptimizer;
    protected int onBackgroundColor;
    protected int onPrimaryColor;
    protected int onSurfaceColor;
    protected int primaryColor;
    protected int cardColor;
    protected AdvancedRecyclerViewOptimizer recyclerViewOptimizer;
    protected boolean shouldAnimateOnResume = true;
    protected int surfaceColor;
    protected ThemeManager themeManager;

    public static BaseActivity getActiveActivity() {
        return activeActivity;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        this.themeManager = ThemeManager.getInstance(this);
        this.themeManager.applyTheme();
        updateColors();
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        super.onCreate(savedInstanceState);
        initializeOptimizationComponents();
        this.engineHaptic = new HapticEngine(this);
        HapticRuntime.getInstance(this).setEnabled(SettingsFragment.isHapticEnabled(this));
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(this::applyDynamicColors);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                // A list that is picking rows leaves the selection first, and
                // the screen after that. This has to happen here and not in
                // onBackPressed, because the dispatcher takes the press
                // before onBackPressed is ever reached.
                if (leaveSelectionIfAny()) return;
                MediaPlayerView miniPlayer = GlobalMiniPlayerManager.getMiniPlayer(BaseActivity.this);
                if (miniPlayer != null && miniPlayer.handleBackPressed()) {
                    return;
                }
                if (com.xoeris.android.app.musify.utils.ActivityMorph.finish(BaseActivity.this)) return;
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
                setEnabled(true);
            }
        });
    }

    /**
     * Lets the screen that is showing leave its multi selection.
     *
     * @return true when there was a selection to leave.
     */
    protected boolean leaveSelectionIfAny() {
        // A screen with a list of its own leaves that selection.
        if (leaveOwnSelection()) return true;
        try {
            final androidx.fragment.app.Fragment current =
                    getSupportFragmentManager().findFragmentById(R.id.nav_host_fragment);
            if (current instanceof com.xoeris.android.app.musify.fragment.SelectionBackHandler) {
                return ((com.xoeris.android.app.musify.fragment.SelectionBackHandler) current)
                        .onBackForSelection();
            }
        } catch (Exception ignored) {}
        return false;
    }

    /**
     * Leaves the multi selection of a list that belongs to this screen.
     *
     * <p>Only the screens that have a list of their own say anything here.
     *
     * @return true when there was a selection to leave.
     */
    protected boolean leaveOwnSelection() {
        return false;
    }

    protected void applyStatusBarPadding(View view) {
        if (view == null) return;
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            int statusBarHeight = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
            v.setPadding(v.getPaddingLeft(), statusBarHeight, v.getPaddingRight(), v.getPaddingBottom());
            return insets;
        });
    }

    protected void applyNavigationBarPadding(View view) {
        if (view == null) return;
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            int navigationBarHeight = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), navigationBarHeight);
            return insets;
        });
    }

    protected void applyStatusBarMargin(View view) {
        if (view == null) return;
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            int statusBarHeight = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
            lp.topMargin = statusBarHeight;
            v.setLayoutParams(lp);
            return insets;
        });
    }

    @Override
    public void setContentView(int layoutResID) {
        super.setContentView(layoutResID);
        autoApplyInsets();
        applyDynamicColors();
    }

    @Override
    public void setContentView(View view) {
        super.setContentView(view);
        autoApplyInsets();
        applyDynamicColors();
    }

    @Override
    public void setContentView(View view, ViewGroup.LayoutParams params) {
        super.setContentView(view, params);
        autoApplyInsets();
        applyDynamicColors();
    }

    private void autoApplyInsets() {}

    private void applyCheckBoxColors() {
        applyCheckBoxColorsToViewGroup((ViewGroup) findViewById(android.R.id.content));
    }

    private void applyCheckBoxColorsToViewGroup(ViewGroup viewGroup) {
        if (viewGroup == null) return;
        for (int i = 0; i < viewGroup.getChildCount(); i++) {
            View child = viewGroup.getChildAt(i);
            if (child instanceof CheckBox && !child.getClass().getSimpleName().contains("Chip")) {
                CheckBox checkBox = (CheckBox) child;
                checkBox.setButtonTintList(ColorStateList.valueOf(this.primaryColor));
                checkBox.setTextColor(this.onSurfaceColor);
            } else if (child instanceof RadioButton) {
                RadioButton radioButton = (RadioButton) child;
                radioButton.setButtonTintList(ColorStateList.valueOf(this.primaryColor));
                radioButton.setTextColor(this.onSurfaceColor);
            } else if (child.getClass().getSimpleName().equals("MaterialRadioButton")) {
                try {
                    RadioButton materialRadioButton = (RadioButton) child;
                    materialRadioButton.setButtonTintList(ColorStateList.valueOf(this.primaryColor));
                    materialRadioButton.setTextColor(this.onSurfaceColor);
                } catch (ClassCastException ignored) {}
            } else if (child instanceof ViewGroup) {
                applyCheckBoxColorsToViewGroup((ViewGroup) child);
            }
        }
    }

    private void applySwitchColors() {
        applySwitchColorsToViewGroup((ViewGroup) findViewById(android.R.id.content));
    }

    private void applySwitchColorsToViewGroup(ViewGroup viewGroup) {
        if (viewGroup == null) return;
        for (int i = 0; i < viewGroup.getChildCount(); i++) {
            View child = viewGroup.getChildAt(i);
            if (child instanceof SwitchMaterial) {
                SwitchMaterial switchMaterial = (SwitchMaterial) child;
                switchMaterial.setThumbTintList(ColorStateList.valueOf(this.primaryColor));
                switchMaterial.setTrackTintList(ColorStateList.valueOf(this.surfaceColor));
            } else if (child instanceof ViewGroup) {
                applySwitchColorsToViewGroup((ViewGroup) child);
            }
        }
    }

    private void applyEditTextColors() {
        applyEditTextColorsToViewGroup((ViewGroup) findViewById(android.R.id.content));
    }

    private void applyEditTextColorsToViewGroup(ViewGroup viewGroup) {
        if (viewGroup == null) return;
        for (int i = 0; i < viewGroup.getChildCount(); i++) {
            View child = viewGroup.getChildAt(i);
            if (child instanceof EditText) {
                EditText editText = (EditText) child;
                editText.setTextColor(this.onSurfaceColor);
                editText.setHintTextColor(this.onSurfaceColor);
                editText.setBackgroundTintList(ColorStateList.valueOf(this.primaryColor));
            } else if (child instanceof ViewGroup) {
                applyEditTextColorsToViewGroup((ViewGroup) child);
            }
        }
    }

    private void applySeekBarColors() {
        applySeekBarColorsToViewGroup((ViewGroup) findViewById(android.R.id.content));
    }

    private void applySeekBarColorsToViewGroup(ViewGroup viewGroup) {
        if (viewGroup == null) return;
        for (int i = 0; i < viewGroup.getChildCount(); i++) {
            View child = viewGroup.getChildAt(i);
            if (child instanceof SeekBar) {
                SeekBar seekBar = (SeekBar) child;
                seekBar.setProgressTintList(ColorStateList.valueOf(this.primaryColor));
                seekBar.setThumbTintList(ColorStateList.valueOf(this.primaryColor));
                seekBar.setProgressBackgroundTintList(ColorStateList.valueOf(this.surfaceColor));
            } else if (child instanceof ViewGroup) {
                applySeekBarColorsToViewGroup((ViewGroup) child);
            }
        }
    }

    private void applyBottomNavigationColors() {
        FooterMenu bottomNav = findViewById(R.id.bottom_navigation);
        if (bottomNav != null) {
            bottomNav.setBackgroundColor(0);
        }
    }

    private void applyColorsToViewGroup(ViewGroup viewGroup) {
        if (viewGroup == null) return;
        for (int i = 0; i < viewGroup.getChildCount(); i++) {
            View child = viewGroup.getChildAt(i);
            if (child instanceof MaterialCardView) {
                MaterialCardView cardView = (MaterialCardView) child;
                if (cardView.getId() == R.id.trackCard || cardView.getId() == R.id.playlistCard) {
                    cardView.setCardBackgroundColor(this.surfaceColor);
                    cardView.setStrokeColor(this.primaryColor);
                    cardView.setStrokeWidth(3);
                    cardView.setRippleColor(ColorStateList.valueOf(this.primaryColor));
                }
            } else if (child instanceof ViewGroup) {
                applyColorsToViewGroup((ViewGroup) child);
            }
        }
    }

    private void applyButtonColors() {
        applyButtonColorsToViewGroup((ViewGroup) findViewById(android.R.id.content));
    }

    private void applyButtonColorsToViewGroup(ViewGroup viewGroup) {
        if (viewGroup == null) return;
        for (int i = 0; i < viewGroup.getChildCount(); i++) {
            View child = viewGroup.getChildAt(i);
            if (child instanceof MaterialButton) {
                MaterialButton button = (MaterialButton) child;
                if (button.getId() == R.id.moreOptionsButton || button.getId() == R.id.moreButton) {
                    button.setIconTint(ColorStateList.valueOf(this.primaryColor));
                    button.setTextColor(this.onSurfaceColor);
                }
            } else if (child instanceof ViewGroup) {
                applyButtonColorsToViewGroup((ViewGroup) child);
            }
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        activeActivityCount++;
        if (activeActivityCount == 1) {
            setupGlobalMiniPlayer();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        activeActivityCount--;
        if (activeActivityCount == 0) {
            GlobalMiniPlayerManager.hide();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        activeActivity = this;
        applyKeepScreenOn();
        applyDynamicColors();
        findViewById(android.R.id.content).postDelayed(this::applyDynamicColors, 100L);
        findViewById(android.R.id.content).postDelayed(this::applyDynamicColors, 500L);
        if (this.shouldAnimateOnResume && !com.xoeris.android.app.musify.utils.ActivityMorph.isActive(this) && !com.xoeris.android.app.musify.utils.ActivityMorph.consumeReturn(this)) {
            applyEntryBounceAnimation();
        }
        View contentLayer = findViewById(R.id.mainContentLayer);
        View activityRoot = findViewById(android.R.id.content);
        if (contentLayer != null) {
            contentLayer.setBackgroundColor(this.surfaceColor);
        }
        GlobalMiniPlayerManager.updateBlurRoot(activityRoot);
        setupAllBlurViews((ViewGroup) activityRoot, activityRoot);
        attachDefaultReloadHandlers((ViewGroup) activityRoot);
        // Mini player shows on every activity except SignIn and Splash
        // (SplashActivity extends xime's base, so match it by name)
        if ("SplashActivity".equals(getClass().getSimpleName())) {
            GlobalMiniPlayerManager.hide(this);
        } else {
            GlobalMiniPlayerManager.show(this);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (activeActivity == this) {
            activeActivity = null;
        }
    }

    protected void applyEntryBounceAnimation() {
        ViewGroup rootView = findViewById(android.R.id.content);
        findAndAnimateSineReflectEngine(rootView);
    }

    private void attachDefaultReloadHandlers(ViewGroup root) {
        if (root == null) return;
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child instanceof ReflectLayout) {
                ReflectLayout engine = (ReflectLayout) child;
                if (!boundReloadEngines.containsKey(engine)) {
                    boundReloadEngines.put(engine, Boolean.TRUE);
                    engine.setOnReloadListener(() -> onReflectLayoutReload(engine));
                }
            } else if (child instanceof ViewGroup) {
                attachDefaultReloadHandlers((ViewGroup) child);
            }
        }
    }

    protected void onReflectLayoutReload(ReflectLayout engine) {
        engine.postDelayed(() -> engine.setReloading(false), 800L);
    }

    private void findAndAnimateSineReflectEngine(ViewGroup root) {
        if (root == null) return;
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child instanceof ReflectLayout) {
                animateChildrenBounce((ViewGroup) child);
            } else if (child instanceof ViewGroup) {
                findAndAnimateSineReflectEngine((ViewGroup) child);
            }
        }
    }

    private void animateChildrenBounce(ViewGroup parent) {
        ViewGroup animationRoot = parent;
        if (parent.getChildCount() == 1 && (parent.getChildAt(0) instanceof ViewGroup)) {
            animationRoot = (ViewGroup) parent.getChildAt(0);
        }
        if (animationRoot.getChildCount() > 0 && ((animationRoot instanceof ScrollView) || animationRoot.getClass().getSimpleName().contains("Nested"))) {
            View scrollChild = animationRoot.getChildAt(0);
            if (scrollChild instanceof ViewGroup) {
                animationRoot = (ViewGroup) scrollChild;
            }
        }
        for (int i = 0; i < animationRoot.getChildCount(); i++) {
            final View child = animationRoot.getChildAt(i);
            if (child.getVisibility() == View.VISIBLE && (child.getHeight() != 0 || child.getWidth() != 0)) {
                child.setTranslationY(120.0f);
                child.setScaleX(0.92f);
                child.setScaleY(0.92f);
                child.setAlpha(0.0f);
                child.postDelayed(() -> {
                    if (child.getContext() != null) {
                        if ((child.getContext() instanceof android.app.Activity) && ((android.app.Activity) child.getContext()).isDestroyed()) return;
                        child.animate().alpha(1.0f).scaleX(1.0f).scaleY(1.0f).setDuration(com.xoeris.android.app.musify.utils.Motion.RESIZE_MS).setInterpolator(com.xoeris.android.app.musify.utils.Motion.RESIZE).withEndAction(() -> {
                            child.setTranslationY(0.0f);
                            child.setScaleX(1.0f);
                            child.setScaleY(1.0f);
                            child.setAlpha(1.0f);
                        }).start();
                        SpringAnimator.of(child).setStiffness(180.0f).setDampingRatio(0.75f).translateY(0.0f);
                    }
                }, (long) i * 35);
            }
        }
    }

    private void updateColors() {
        this.primaryColor = this.themeManager.getPrimaryColor();
        this.onPrimaryColor = this.themeManager.getOnPrimaryColor();
        this.surfaceColor = this.themeManager.getSurfaceColor(this);
        this.cardColor = this.themeManager.getCardColor(this);
        this.onSurfaceColor = this.themeManager.getOnSurfaceColor(this);
        this.onBackgroundColor = this.themeManager.getOnBackgroundColor(this);
    }

    public void applyDynamicColors() {
        updateColors();
        applyToolbarColors();
        applyFabColors();
        applyStatusBarColors();
        applyRecyclerViewColors();
        applyCardViewColors();
        applyButtonColors();
        applyTextViewColors();
        applyCheckBoxColors();
        applySwitchColors();
        applyEditTextColors();
        applySeekBarColors();
        applyBottomNavigationColors();
        applyPopupMenuColors();
    }

    private void applyPopupMenuColors() {
        TypedValue typedValue = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.popupMenuStyle, typedValue, true);
        getTheme().applyStyle(R.style.Theme_Musify, true);
    }

    private void applyToolbarColors() {
        HeaderMenu headerAction = findViewById(R.id.headerAction);
        if (headerAction != null) {
            headerAction.setTitleColor(this.onBackgroundColor);
        }
        View backButton = findViewById(R.id.backButton);
        if (backButton != null) {
            if (!(backButton instanceof ImageView)) {
                if (backButton.getClass().getSimpleName().contains("IconTriggerControl")) {
                    backButton.setBackgroundTintList(ColorStateList.valueOf(this.onBackgroundColor));
                }
            } else {
                ((ImageView) backButton).setImageTintList(ColorStateList.valueOf(this.onBackgroundColor));
            }
        }
        View navExitButton = findViewById(R.id.navExitButton);
        if (navExitButton != null) {
            if (!(navExitButton instanceof ImageView)) {
                if (navExitButton.getClass().getSimpleName().contains("IconTriggerControl")) {
                    navExitButton.setBackgroundTintList(ColorStateList.valueOf(this.onBackgroundColor));
                }
            } else {
                ((ImageView) navExitButton).setImageTintList(ColorStateList.valueOf(this.onBackgroundColor));
            }
        }
    }

    private void applyFabColors() {
        int[] fabIds = {R.id.fabCreatePlaylist};
        for (int fabId : fabIds) {
            View view = findViewById(fabId);
            if (view instanceof FloatingActionButton) {
                FloatingActionButton fab = (FloatingActionButton) view;
                fab.setBackgroundTintList(ColorStateList.valueOf(this.primaryColor));
                fab.setImageTintList(ColorStateList.valueOf(this.onPrimaryColor));
            } else if (view instanceof MaterialButton) {
                MaterialButton btn = (MaterialButton) view;
                btn.setBackgroundTintList(ColorStateList.valueOf(this.primaryColor));
                btn.setIconTint(ColorStateList.valueOf(this.onPrimaryColor));
                btn.setTextColor(this.onPrimaryColor);
            }
        }
    }

    private void applyStatusBarColors() {
        View decorView = getWindow().getDecorView();
        int flags = decorView.getSystemUiVisibility() | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (!this.themeManager.isDarkMode(this)) {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        } else {
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        }
        decorView.setSystemUiVisibility(flags);
    }

    private void applyRecyclerViewColors() {
        ViewGroup rootView = findViewById(android.R.id.content);
        applyRecyclerViewColorsRecursively(rootView);
    }

    private void applyRecyclerViewColorsRecursively(ViewGroup viewGroup) {
        if (viewGroup == null) return;
        for (int i = 0; i < viewGroup.getChildCount(); i++) {
            View child = viewGroup.getChildAt(i);
            if (child instanceof OrbitLayout) {
                OrbitLayout recyclerView = (OrbitLayout) child;
                recyclerView.applyTheme(this.primaryColor, this.onPrimaryColor, this.cardColor, this.onSurfaceColor);
            } else if (child instanceof ViewGroup) {
                applyRecyclerViewColorsRecursively((ViewGroup) child);
            }
        }
    }

    public int getCardColor() { return this.cardColor; }

    private void applyCardViewColors() {
        applyColorsToViewGroup((ViewGroup) findViewById(android.R.id.content));
    }

    private void applyTextViewColors() {
        applyTextViewColorsToViewGroup((ViewGroup) findViewById(android.R.id.content));
    }

    private void applyTextViewColorsToViewGroup(ViewGroup viewGroup) {
        if (viewGroup == null) return;
        for (int i = 0; i < viewGroup.getChildCount(); i++) {
            View child = viewGroup.getChildAt(i);
            if ((child instanceof TextView) && !(child instanceof Button) && !child.getClass().getSimpleName().contains("Chip")) {
                TextView textView = (TextView) child;
                if (!isViewInsideRecyclerView(textView)) {
                    if (textView.getId() == R.id.titleTextView || textView.getId() == R.id.artistTextView || textView.getId() == R.id.albumTextView || textView.getId() == R.id.durationTextView || textView.getId() == R.id.playlistName) {
                        textView.setTextColor(this.onSurfaceColor);
                    } else {
                        textView.setTextColor(this.onSurfaceColor);
                    }
                }
            } else if (child instanceof ViewGroup) {
                applyTextViewColorsToViewGroup((ViewGroup) child);
            }
        }
    }

    private boolean isViewInsideRecyclerView(View view) {
        for (ViewParent parent = view.getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof OrbitLayout) return true;
        }
        return false;
    }

    protected void applyColorToView(View view, int colorResId) {
        if (view != null) view.setBackgroundColor(this.primaryColor);
    }

    protected void applyTintToView(View view) {
        if (view != null) view.setBackgroundTintList(ColorStateList.valueOf(this.primaryColor));
    }

    public void refreshRecyclerViewColors() {
        applyRecyclerViewColors();
    }

    public int getPrimaryColor() { return this.primaryColor; }
    public int getOnPrimaryColor() { return this.onPrimaryColor; }
    public int getSurfaceColor() { return this.surfaceColor; }
    public int getOnSurfaceColor() { return this.onSurfaceColor; }

    protected void initializeOptimizationComponents() {
        this.glideOptimizer = new GlideImageOptimizer(this);
        this.recyclerViewOptimizer = new AdvancedRecyclerViewOptimizer(this);
        this.dataBindingOptimizer = DataBindingOptimizer.getInstance(this);
    }

    protected void setupGlobalMiniPlayer() {
        // Mini player shows on every activity except SignIn and Splash
        if (!"SplashActivity".equals(getClass().getSimpleName())) {
            GlobalMiniPlayerManager.show(this);
        }
    }

    @Override
    protected void onDestroy() {
        if (this.glideOptimizer != null) this.glideOptimizer.clearMemoryCache();
        if (this.recyclerViewOptimizer != null) this.recyclerViewOptimizer.cleanup();
        if (this.dataBindingOptimizer != null) this.dataBindingOptimizer.cleanup();
        super.onDestroy();
    }

    private void setupAllBlurViews(ViewGroup root, View blurTarget) {
        if (root == null || blurTarget == null) return;
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child instanceof BlurLayout) {
                ((BlurLayout) child).setBlurRootView(blurTarget);
                ((BlurLayout) child).refreshImmediately();
            } else if (child instanceof FooterMenu) {
                // FooterMenu wraps its glass in an inner BlurLayout, so wire it explicitly
                ((FooterMenu) child).setBlurRootView(blurTarget);
                ((FooterMenu) child).refreshImmediately();
            } else if (child instanceof HeaderMenu) {
                ((HeaderMenu) child).setBlurRootView(blurTarget);
                ((HeaderMenu) child).refreshImmediately();
            }
            if (child instanceof ViewGroup) {
                setupAllBlurViews((ViewGroup) child, blurTarget);
            }
        }
    }

    public void applyKeepScreenOn() {
        if (SettingsFragment.isKeepScreenOn(this)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    public HapticEngine getHapticEngine() { return this.engineHaptic; }
}


