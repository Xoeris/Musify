package com.xoeris.android.app.musify.utils;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

import java.lang.ref.WeakReference;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.xoeris.android.app.musify.R;

import xime.media.ui.MediaPlayerView;
import xime.media.ui.PlayerFooterDocking;
import xime.media.InternalPlaybackSession;
import xime.media.music.MusicEngine;
import xime.ui.layout.BlurLayout;
import xime.ui.menu.FooterMenu;

/**
 * GlobalMiniPlayerManager. Manages the persistent MiniPlayer across scenes.
 */
public class GlobalMiniPlayerManager {

    /**
     * The gap the player keeps from the edge of the screen.
     *
     * <p>At the bottom it is the space between the mini player and the
     * navigation bar, at the top it is the space between the expanded player
     * and the header. Both edges are framed the same way.
     */
    private static final int PLAYER_EDGE_GAP_DP = 16;

    public static class PlayerLayoutState {
        public MediaPlayerView miniPlayer;
        public FrameLayout playerArea;
        public int navInsetsHeight = 0;
        public int bottomNavViewHeight = 0;
        public int extraBottomOffset = 0;
        public View footerMenu;
        public View footerParent;
        public View.OnLayoutChangeListener footerLayoutListener;
        public int footerBaseStartMargin;
        public int footerBaseEndMargin;
        public boolean footerMarginsCaptured = false;
        public boolean footerCompactWidthApplied = false;
        /** The footer whose inset has been set once; later changes to it are animated. */
        public View insetAppliedTo;
        /** The activity the player lives in, used to find the header. */
        public WeakReference<Activity> activityRef;
        /** The header the expanded player has to sit under. */
        public View header;
        /** Watches the header, so the player follows it when it moves. */
        public View.OnLayoutChangeListener headerListener;
    }

    /** Room taken above the main footer by a selection bar, per activity. */
    private static final java.util.WeakHashMap<Activity, Integer> ACTION_BAR_OFFSETS = new java.util.WeakHashMap<>();

    private static int actionBarOffset(Activity activity) {
        Integer offset = activity == null ? null : ACTION_BAR_OFFSETS.get(activity);
        return offset == null ? 0 : offset;
    }

    /** Slides the player and the floating buttons up by {@code offset}, or back down for 0. */
    public static void setActionBarOffset(Activity activity, int offset) {
        if (activity == null) return;
        int before = actionBarOffset(activity);
        if (before == offset) return;
        ACTION_BAR_OFFSETS.put(activity, offset);
        FrameLayout playerHost = (FrameLayout) activity.getWindow().getDecorView();
        for (int i = 0; i < playerHost.getChildCount(); i++) {
            View child = playerHost.getChildAt(i);
            if (child instanceof FrameLayout && child.getTag() instanceof PlayerLayoutState) {
                PlayerLayoutState state = (PlayerLayoutState) child.getTag();
                updateMarginsForContainer((FrameLayout) child, state);
                // The docked square sits beside the main footer and does not move.
                if (state.miniPlayer != null && !state.miniPlayer.isPausedCompact()) {
                    // The margin jumps, so start where the player was and glide to where it belongs.
                    child.setTranslationY(offset - before);
                    child.animate().translationY(0f).setDuration(FLOATING_ANIM_DURATION_MS)
                            .setInterpolator(PLAYER_CURVE).start();
                }
                notifyLayoutChange(activity);
                return;
            }
        }
        // No player on this screen: only the floating buttons have to move.
        applySmoothTranslationY(activity.findViewById(R.id.fabSarah), -offset);
        applySmoothTranslationY(activity.findViewById(R.id.btnDevicesSync), -offset);
    }

    public static void setExtraBottomOffset(Activity activity, int offset) {
        FrameLayout playerHost = (FrameLayout) activity.getWindow().getDecorView();
        for (int i = 0; i < playerHost.getChildCount(); i++) {
            View child = playerHost.getChildAt(i);
            if (child instanceof FrameLayout && child.getTag() instanceof PlayerLayoutState) {
                PlayerLayoutState state = (PlayerLayoutState) child.getTag();
                state.extraBottomOffset = offset;
                updateMarginsForContainer((FrameLayout) child, state);
                notifyLayoutChange(activity);
                return;
            }
        }
    }

    public static MediaPlayerView getMiniPlayer(Activity activity) {
        FrameLayout playerHost = (FrameLayout) activity.getWindow().getDecorView();
        for (int i = 0; i < playerHost.getChildCount(); i++) {
            View child = playerHost.getChildAt(i);
            if (child instanceof FrameLayout && child.getTag() instanceof PlayerLayoutState) {
                return ((PlayerLayoutState) child.getTag()).miniPlayer;
            }
        }
        return null;
    }

    public static void bringToFront(Activity activity) {
        if (activity == null) return;
        FrameLayout playerHost = (FrameLayout) activity.getWindow().getDecorView();
        for (int i = 0; i < playerHost.getChildCount(); i++) {
            View child = playerHost.getChildAt(i);
            if (child instanceof FrameLayout && child.getTag() instanceof PlayerLayoutState) {
                child.bringToFront();
                child.setZ(9999f);
                child.setTranslationZ(1000f);
                return;
            }
        }
    }

    public static void show(final Activity activity) {
        if (!xime.media.ui.PlayerActivityLifecycleCallbacks.isPlayerEnabled(activity)
                || TabletSplitManager.isEmbeddedSecondary(activity)) {
            hide(activity);
            return;
        }
        final FrameLayout playerHost = (FrameLayout) activity.getWindow().getDecorView();
        FrameLayout container = null;
        
        for (int i = 0; i < playerHost.getChildCount(); i++) {
            View child = playerHost.getChildAt(i);
            if (child instanceof FrameLayout && child.getTag() instanceof PlayerLayoutState) {
                container = (FrameLayout) child;
                break;
            }
        }

        final PlayerLayoutState state;
        if (container == null) {
            state = new PlayerLayoutState();
            final FrameLayout finalContainer = new FrameLayout(activity) {
                @Override
                public boolean onInterceptTouchEvent(MotionEvent ev) {
                    MediaPlayerView player = state.miniPlayer;
                    if (isPlayerHit(player, ev)) return super.onInterceptTouchEvent(ev);
                    return false;
                }

                @Override
                public boolean onTouchEvent(MotionEvent event) {
                    MediaPlayerView player = state.miniPlayer;
                    if (isPlayerHit(player, event)) return super.onTouchEvent(event);
                    return false;
                }

                private boolean isPlayerHit(View v, MotionEvent ev) {
                    if (v == null || v.getVisibility() != View.VISIBLE) return false;
                    int[] loc = new int[2];
                    v.getLocationOnScreen(loc);
                    float x = ev.getRawX();
                    float y = ev.getRawY();
                    return x >= loc[0] && x <= loc[0] + v.getWidth() && y >= loc[1] && y <= loc[1] + v.getHeight();
                }
            };
            
            container = finalContainer;
            container.setClipChildren(false);
            container.setClipToPadding(false);
            container.setTag(state);
            container.setZ(999f);
            container.setElevation(dpToPx(activity, 16));
            container.setTranslationZ(100f);

            FrameLayout playerArea = new FrameLayout(activity);
            playerArea.setClipChildren(false);
            playerArea.setClipToPadding(false);
            state.playerArea = playerArea;

            MediaPlayerView miniPlayer = new MediaPlayerView(activity);
            miniPlayer.setId(R.id.miniPlayer);
            miniPlayer.setTransitionName("mini_player_morph");
            miniPlayer.setThemeMode(BlurLayout.ThemeMode.AUTO);
            miniPlayer.setPausedCompactEnabled(true);
            miniPlayer.initializeSessionState(MediaPlayerView.State.MINI);
            state.miniPlayer = miniPlayer;
            
            miniPlayer.setOnExpandStateChangeListener(isExpanded -> {
                updateMarginsForContainer(finalContainer, state);
                notifyLayoutChange(activity);
            });
            miniPlayer.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                if ((bottom - top) != (oldBottom - oldTop) || (right - left) != (oldRight - oldLeft) || top != oldTop) {
                    Activity host = state.activityRef != null ? state.activityRef.get() : null;
                    if (host != null) {
                        updateFloatingActionOffsets(host, finalContainer, state);
                    }
                }
            });

            // Bind the default InternalPlaybackSession so MediaPlayerView
            // drives transport via the clean PlaybackSession abstraction.
            try {
                MusicEngine engine = MusicEngine.getInstance(activity);
                InternalPlaybackSession session = new InternalPlaybackSession(engine);
                miniPlayer.bindSession(session);
            } catch (Exception ignored) {}

            FrameLayout.LayoutParams playerLp = new FrameLayout.LayoutParams(-1, -2);
            playerLp.gravity = android.view.Gravity.BOTTOM;
            playerLp.setMargins(0, 0, 0, dpToPx(activity, 8));
            
            playerArea.addView(miniPlayer, playerLp);
            container.addView(playerArea, new FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM));

        } else {
            state = (PlayerLayoutState) container.getTag();
        }

        state.activityRef = new WeakReference<>(activity);
        attachHeader(activity, state, container);

        if (container.getParent() == null) {
            playerHost.addView(container, new FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM));
            playerHost.postDelayed(() -> updateBlurRoot(activity, playerHost.findViewById(android.R.id.content)), 300);
        }
        
        container.bringToFront();
        container.setZ(9999f);
        container.setTranslationZ(1000f);
        container.setElevation(dpToPx(activity, 32));

        final FrameLayout finalContainer = container;
        
        View bottomNav = findBottomNavigationView(playerHost);
        if (bottomNav != null && bottomNav.getVisibility() == View.VISIBLE) {
            state.bottomNavViewHeight = bottomNav.getHeight();
            if (state.bottomNavViewHeight == 0) {
                bottomNav.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                    @Override
                    public void onLayoutChange(View v, int left, int top, int right, int bottom, int oldLeft, int oldTop, int oldRight, int oldBottom) {
                        state.bottomNavViewHeight = v.getHeight();
                        updateMarginsForContainer(finalContainer, state);
                        v.removeOnLayoutChangeListener(this);
                    }
                });
            }
        }
        
        ViewCompat.setOnApplyWindowInsetsListener(activity.getWindow().getDecorView(), (v, insets) -> {
            state.navInsetsHeight = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
            updateMarginsForContainer(finalContainer, state);
            return insets;
        });

        updateMarginsForContainer(container, state);
        notifyLayoutChange(activity);
    }

    public static void notifyLayoutChange(Activity activity) {
        View content = activity.findViewById(android.R.id.content);
        if (content != null) content.requestLayout();
    }

    /**
     * Where the expanded player has to start so that it keeps the same gap
     * under the header that the mini player keeps above the navigation bar.
     *
     * <p>The header's bottom is not a fixed number. Its glass card floats
     * below the status bar, and the status bar is not 24dp on every device,
     * so an offset worked out from an assumed status bar height puts the
     * card straight against the header on the devices where the status bar
     * is taller. Reading the header's real bottom keeps the gap the same
     * size everywhere.
     */
    private static int resolveHeaderGap(FrameLayout container, PlayerLayoutState state) {
        final int gap = dpToPx(container.getContext(), PLAYER_EDGE_GAP_DP);
        final View header = state.header;
        if (header == null || header.getHeight() <= 0) {
            // The header has not been laid out yet. Fall back to the height it
            // usually has, so the first frame is not wildly off.
            return dpToPx(container.getContext(), 80 + PLAYER_EDGE_GAP_DP);
        }

        final int[] headerLoc = new int[2];
        final int[] parentLoc = new int[2];
        header.getLocationInWindow(headerLoc);
        final ViewParent parent = container.getParent();
        if (parent instanceof View) {
            ((View) parent).getLocationInWindow(parentLoc);
        }
        // The offset is a margin on the container, so it is measured from the
        // container's own parent, not from the window.
        final int headerBottom = headerLoc[1] + header.getHeight() - parentLoc[1];
        return Math.max(0, headerBottom) + gap;
    }

    /**
     * Finds the header of the scene the player is in and watches it, so the
     * expanded player follows the header when it is measured or moved.
     */
    private static void attachHeader(final Activity activity, final PlayerLayoutState state,
                                      final FrameLayout container) {
        final View header = activity.findViewById(R.id.headerAction);
        if (state.header == header && state.headerListener != null) return;

        if (state.header != null && state.headerListener != null) {
            state.header.removeOnLayoutChangeListener(state.headerListener);
        }
        state.header = header;
        if (header == null) return;

        state.headerListener = new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                updateMarginsForContainer(container, state);
            }
        };
        header.addOnLayoutChangeListener(state.headerListener);
    }

    private static void updateMarginsForContainer(FrameLayout container, PlayerLayoutState state) {
        FrameLayout.LayoutParams clp = (FrameLayout.LayoutParams) container.getLayoutParams();
        if (clp == null) return;

        // The player can be attached before the scene is inflated, in which case
        // there was no header to find yet. Look again now that one may exist.
        if (state.header == null && state.activityRef != null) {
            Activity activity = state.activityRef.get();
            if (activity != null) attachHeader(activity, state, container);
        }

        boolean isBigIcon = (state.miniPlayer != null && !state.miniPlayer.isProgressCollapsed());
        boolean isPausedSquare = state.miniPlayer != null && state.miniPlayer.isPausedCompact();

        Activity activity = state.activityRef == null ? null : state.activityRef.get();
        View currentFooter = activity == null ? null : activity.findViewById(R.id.bottom_navigation);
        if (currentFooter == null && activity != null) {
            currentFooter = PlayerFooterDocking.findFooter(activity.findViewById(android.R.id.content));
        }
        // Keep the same FooterMenu and its original margin baseline through
        // transient scene/layout passes where findViewById briefly returns null.
        // Otherwise a later swipe can treat the already-shifted margin as the
        // new baseline and progressively clip the menu.
        if (currentFooter != null && currentFooter != state.footerMenu) {
            if (state.footerLayoutListener != null) {
                if (state.footerMenu != null) state.footerMenu.removeOnLayoutChangeListener(state.footerLayoutListener);
                if (state.footerParent != null) state.footerParent.removeOnLayoutChangeListener(state.footerLayoutListener);
            }
            state.footerMenu = currentFooter;
            state.footerCompactWidthApplied = false;
            state.footerLayoutListener = (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                if (left != oldLeft || top != oldTop || right != oldRight || bottom != oldBottom) {
                    updateMarginsForContainer(container, state);
                }
            };
            currentFooter.addOnLayoutChangeListener(state.footerLayoutListener);
            state.footerParent = currentFooter.getParent() instanceof View
                    ? (View) currentFooter.getParent() : null;
            if (state.footerParent != null) state.footerParent.addOnLayoutChangeListener(state.footerLayoutListener);
        }
        configureFooterWidthForPlayer(state, isPausedSquare);

        clp.bottomMargin = Math.max(state.navInsetsHeight, state.bottomNavViewHeight) + state.extraBottomOffset;
        if (isPausedSquare && activity != null && state.footerMenu != null
                && state.footerMenu.getHeight() > 0
                && activity.getWindow().getDecorView().getHeight() > 0) {
            View decor = activity.getWindow().getDecorView();
            int[] footerLocation = new int[2];
            int[] decorLocation = new int[2];
            state.footerMenu.getLocationInWindow(footerLocation);
            decor.getLocationInWindow(decorLocation);
            int footerCenterY = footerLocation[1] - decorLocation[1] + state.footerMenu.getHeight() / 2;
            int squareSize = dpToPx(container.getContext(), 64);
            clp.bottomMargin = PlayerFooterDocking.playerBottomMargin(decor.getHeight(), footerCenterY,
                    squareSize, 0);
        }
        if (!isPausedSquare) clp.bottomMargin += actionBarOffset(activity);
        // Keep the MPW transition host full-width in every state. Resizing this
        // parent to the paused tile's bounds interrupts the player's bounds
        // morph when it expands or collapses.
        clp.width = ViewGroup.LayoutParams.MATCH_PARENT;
        clp.height = isBigIcon ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT;
        clp.gravity = android.view.Gravity.BOTTOM | (isPausedSquare ? android.view.Gravity.START : android.view.Gravity.CENTER_HORIZONTAL);

        if (isBigIcon) {
            clp.topMargin = resolveHeaderGap(container, state);
        } else {
            clp.topMargin = 0;
        }

        if (state.playerArea != null) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) state.playerArea.getLayoutParams();
            int hMargin = dpToPx(container.getContext(), 16);
            lp.setMargins(hMargin, 0, isPausedSquare ? 0 : hMargin,
                    isPausedSquare ? 0 : dpToPx(container.getContext(), 8));
            lp.width = isPausedSquare ? dpToPx(container.getContext(), 64)
                    : ViewGroup.LayoutParams.MATCH_PARENT;
            lp.height = isBigIcon ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT;
            lp.gravity = isBigIcon ? android.view.Gravity.TOP
                    : (isPausedSquare ? android.view.Gravity.BOTTOM | android.view.Gravity.START
                    : android.view.Gravity.BOTTOM);
            state.playerArea.setLayoutParams(lp);

            if (state.miniPlayer != null) {
                ViewGroup.LayoutParams mlp = state.miniPlayer.getLayoutParams();
                if (mlp instanceof FrameLayout.LayoutParams) {
                    FrameLayout.LayoutParams playerParams = (FrameLayout.LayoutParams) mlp;
                    // Reassert the actual stage width during every manager
                    // relayout. The overlay can otherwise retain the previous
                    // MATCH_PARENT width after the player enters Very Compact.
                    playerParams.width = isPausedSquare ? dpToPx(container.getContext(), 64)
                            : ViewGroup.LayoutParams.MATCH_PARENT;
                    playerParams.height = isBigIcon ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT;
                    playerParams.gravity = isBigIcon ? android.view.Gravity.TOP
                            : (isPausedSquare ? android.view.Gravity.BOTTOM | android.view.Gravity.START
                            : android.view.Gravity.BOTTOM);
                    playerParams.bottomMargin = isPausedSquare ? 0 : dpToPx(container.getContext(), 8);
                    state.miniPlayer.setLayoutParams(mlp);
                }
            }
        }
        container.setLayoutParams(clp);
        if (activity != null) {
            updateFloatingActionOffsets(activity, container, state);
        }
    }

    /**
     * Keeps floating action controls (Devices button and Sarah FAB) positioned cleanly above
     * the Dynamic PlayerView when it expands from compact circle to full-width mini player bar.
     */
    private static void updateFloatingActionOffsets(Activity activity, FrameLayout container, PlayerLayoutState state) {
        if (activity == null) return;
        View fabSarah = activity.findViewById(R.id.fabSarah);
        View btnDevices = activity.findViewById(R.id.btnDevicesSync);
        View editorToolbar = activity.findViewById(R.id.editorFloatingToolbar);
        if (fabSarah == null && btnDevices == null && editorToolbar == null) return;

        boolean isBigIcon = state.miniPlayer != null && !state.miniPlayer.isProgressCollapsed();
        boolean isPausedSquare = state.miniPlayer != null && state.miniPlayer.isPausedCompact();
        boolean isMiniBarVisible = state.miniPlayer != null
                && state.miniPlayer.getVisibility() == View.VISIBLE
                && !isPausedSquare
                && !isBigIcon;

        int baseXmlBottom = dpToPx(activity, 96);
        int targetBottom = baseXmlBottom;
        int editorBaseBottom = dpToPx(activity, 20);
        // The toolbar sits at its own margin, so on a screen with the main bar it has to be lifted over it.
        View mainBar = activity.findViewById(R.id.staticBottomContainer);
        int editorLift = editorToolbar != null && mainBar != null ? mainBar.getHeight() : 0;
        int editorTargetBottom = editorBaseBottom;
        // With the mini bar showing, its container margin already includes the selection bar.
        targetBottom += actionBarOffset(activity);
        editorTargetBottom += actionBarOffset(activity) + editorLift;

        if (isMiniBarVisible) {
            FrameLayout.LayoutParams clp = (FrameLayout.LayoutParams) container.getLayoutParams();
            int containerBottom = clp != null ? clp.bottomMargin : Math.max(state.navInsetsHeight, state.bottomNavViewHeight);
            int playerAreaBottom = dpToPx(activity, 8);
            int playerBottom = dpToPx(activity, 8);
            int miniHeight = state.miniPlayer.getReservedTotalHeight();
            if (miniHeight <= 0) {
                miniHeight = state.miniPlayer.getHeight();
            }
            if (miniHeight <= 0) {
                miniHeight = dpToPx(activity, 76);
            }
            targetBottom = containerBottom + playerAreaBottom + playerBottom + miniHeight + dpToPx(activity, 12);
            // The mini bar already sits above the main bar.
            editorTargetBottom = targetBottom;
        }

        // The Expanded card and Fullscreen take the screen: Devices and Sarah step out of the way.
        boolean playerTakesScreen = state.miniPlayer != null
                && (state.miniPlayer.isFullscreenOpen()
                    || (isBigIcon && state.miniPlayer.getVisibility() == View.VISIBLE));
        int floatingVisibility = playerTakesScreen ? View.GONE : View.VISIBLE;
        if (btnDevices != null) btnDevices.setVisibility(floatingVisibility);

        float targetTranslationY = -(Math.max(0, targetBottom - baseXmlBottom));
        applySmoothTranslationY(fabSarah, targetTranslationY);
        applySmoothTranslationY(btnDevices, targetTranslationY);
        applySmoothTranslationY(editorToolbar, -(Math.max(0, editorTargetBottom - editorBaseBottom)));
    }

    private static final int FLOATING_ANIM_DURATION_MS = 300;
    private static final android.view.animation.PathInterpolator PLAYER_CURVE =
            new android.view.animation.PathInterpolator(0.25f, 1f, 0.25f, 1f);

    private static void applySmoothTranslationY(View view, float targetTy) {
        if (view == null) return;
        Object prevTarget = view.getTag(R.id.miniPlayer);
        if (prevTarget instanceof Float && Math.abs((Float) prevTarget - targetTy) < 1f) return;
        view.setTag(R.id.miniPlayer, targetTy);

        Object prevAnim = view.getTag(R.id.staticBottomContainer);
        if (prevAnim instanceof android.animation.ValueAnimator) {
            ((android.animation.ValueAnimator) prevAnim).cancel();
        }

        float fromTy = view.getTranslationY();
        if (Math.abs(fromTy - targetTy) < 1f) {
            view.setTranslationY(targetTy);
            return;
        }

        // Match MediaPlayerView & FooterMenu.animatePlayerInset exact 300ms PathInterpolator(0.25, 1, 0.25, 1) curve
        android.animation.ValueAnimator animator = android.animation.ValueAnimator.ofFloat(fromTy, targetTy);
        animator.setDuration(FLOATING_ANIM_DURATION_MS);
        animator.setStartDelay(0L);
        animator.setInterpolator(PLAYER_CURVE);
        animator.addUpdateListener(anim -> view.setTranslationY((Float) anim.getAnimatedValue()));
        view.setTag(R.id.staticBottomContainer, animator);
        animator.start();
    }

    /** Reserve horizontal room for the left-docked compact player while keeping the footer
     * anchored to its existing right edge and at the same vertical position. */
    private static void configureFooterWidthForPlayer(PlayerLayoutState state,
                                                       boolean compactSquare) {
        View footer = state.footerMenu;
        if (footer == null || !(footer.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return;

        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) footer.getLayoutParams();
        if (state.footerCompactWidthApplied != compactSquare) {
            state.footerCompactWidthApplied = compactSquare;
        }
        // Capture the original margins when first finding this FooterMenu.
        if (!state.footerMarginsCaptured) {
            if (footer instanceof FooterMenu) {
                // The player can be attached after an earlier dock transition
                // has already shifted the FooterMenu. Its XML baseline is
                // 16dp on both sides; never treat a previously docked inset as
                // the new baseline or each player attach will narrow the bar.
                int baseMargin = dpToPx(footer.getContext(), 16);
                state.footerBaseStartMargin = baseMargin;
                state.footerBaseEndMargin = baseMargin;
            } else {
                state.footerBaseStartMargin = lp.getMarginStart();
                state.footerBaseEndMargin = lp.getMarginEnd();
            }
            state.footerMarginsCaptured = true;
        }
        int start = compactSquare
                ? state.footerBaseStartMargin + dpToPx(footer.getContext(), 64) + dpToPx(footer.getContext(), 8)
                : state.footerBaseStartMargin;
        if (footer instanceof FooterMenu) {
            // Move the complete footer beside the compact album-art tile;
            // preserve its right edge and keep the normal item padding.
            FooterMenu footerMenu = (FooterMenu) footer;
            footerMenu.setMenuType(FooterMenu.MenuType.FLOATING_DEFAULT);
            footerMenu.setCompactPlayerDocked(compactSquare);
            if (state.insetAppliedTo != footer) {
                // A screen that is just appearing starts docked; animating here showed a full width bar, then a jump.
                state.insetAppliedTo = footer;
                footerMenu.setPlayerInsetImmediately(start, state.footerBaseEndMargin);
            } else {
                footerMenu.animatePlayerInset(start, state.footerBaseEndMargin);
            }
            return;
        }
        if (lp.getMarginStart() == start && lp.getMarginEnd() == state.footerBaseEndMargin) return;
        lp.setMarginStart(start);
        lp.setMarginEnd(state.footerBaseEndMargin);
        footer.setLayoutParams(lp);
        // Request a width/layout pass only; rebuilding FooterMenu's item views
        // makes the whole footer appear to jump during the player transition.
        footer.requestLayout();
    }

    public static void hide() {}

    public static void hide(Activity activity) {
        if (activity == null) return;
        FrameLayout playerHost = (FrameLayout) activity.getWindow().getDecorView();
        for (int i = 0; i < playerHost.getChildCount(); i++) {
            View child = playerHost.getChildAt(i);
            if (child instanceof FrameLayout && child.getTag() instanceof PlayerLayoutState) {
                PlayerLayoutState state = (PlayerLayoutState) child.getTag();
                // This also runs when a screen is only paused. Its bars then stay as they are, so that they do not
                // move while the next screen opens over them, or jump when the user comes back.
                final boolean playerOff =
                        !xime.media.ui.PlayerActivityLifecycleCallbacks.isPlayerEnabled(activity);
                if (playerOff && state.footerMenu instanceof FooterMenu && state.footerMarginsCaptured) {
                    FooterMenu footer = (FooterMenu) state.footerMenu;
                    footer.setCompactPlayerDocked(false);
                    footer.setPlayerInsetImmediately(
                            state.footerBaseStartMargin, state.footerBaseEndMargin);
                }
                if (state.footerLayoutListener != null) {
                    if (state.footerMenu != null) state.footerMenu.removeOnLayoutChangeListener(state.footerLayoutListener);
                    if (state.footerParent != null) state.footerParent.removeOnLayoutChangeListener(state.footerLayoutListener);
                }
                playerHost.removeView(child);
                if (!playerOff) return;
                View devices = activity.findViewById(R.id.btnDevicesSync);
                if (devices != null) devices.setVisibility(View.VISIBLE);
                applySmoothTranslationY(activity.findViewById(R.id.fabSarah), 0f);
                applySmoothTranslationY(activity.findViewById(R.id.btnDevicesSync), 0f);
                return;
            }
        }
    }

    private static View findBottomNavigationView(ViewGroup root) {
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child.getId() == R.id.staticBottomContainer && child.getVisibility() == View.VISIBLE) {
                return child;
            }
            String name = child.getClass().getSimpleName();
            boolean isBottomNav = name.equals("FooterAction") || name.equals("BottomNavigationView") || (child instanceof com.google.android.material.bottomnavigation.BottomNavigationView);
            if (isBottomNav || child.getId() == R.id.bottom_navigation) {
                if (child.getVisibility() == View.VISIBLE) return child;
            } else if (child instanceof ViewGroup) {
                View found = findBottomNavigationView((ViewGroup) child);
                if (found != null) return found;
            }
        }
        return null;
    }

    public static void updateBlurRoot(Activity activity, View blurTarget) {
        FrameLayout playerHost = (FrameLayout) activity.getWindow().getDecorView();
        for (int i = 0; i < playerHost.getChildCount(); i++) {
            View child = playerHost.getChildAt(i);
            if (child instanceof FrameLayout && child.getTag() instanceof PlayerLayoutState) {
                PlayerLayoutState state = (PlayerLayoutState) child.getTag();
                if (state.miniPlayer != null) {
                    state.miniPlayer.setBlurRootView(blurTarget);
                    state.miniPlayer.refreshImmediately();
                }
                return;
            }
        }
    }

    public static void updateBlurRoot(View blurTarget) {
        if (blurTarget == null) return;
        Context context = blurTarget.getContext();
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) {
                updateBlurRoot((Activity) context, blurTarget);
                return;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
    }

    public static int getTotalReservedHeight(Activity activity) {
        // Lists have to clear a floating options bar as well as the player.
        return playerReservedHeight(activity) + actionBarOffset(activity);
    }

    private static int playerReservedHeight(Activity activity) {
        if (activity == null) return 0;
        FrameLayout playerHost = (FrameLayout) activity.getWindow().getDecorView();
        for (int i = 0; i < playerHost.getChildCount(); i++) {
            View child = playerHost.getChildAt(i);
            if (child instanceof FrameLayout && child.getTag() instanceof PlayerLayoutState) {
                PlayerLayoutState state = (PlayerLayoutState) child.getTag();
                if (state.miniPlayer != null && state.miniPlayer.getVisibility() == View.VISIBLE) {
                    ViewGroup.MarginLayoutParams clp = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
                    int base = clp != null ? clp.bottomMargin : 0;
                    
                    View playerArea = state.playerArea;
                    int playerAreaMargin = 0;
                    if (playerArea != null && (playerArea.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
                        playerAreaMargin = ((ViewGroup.MarginLayoutParams) playerArea.getLayoutParams()).bottomMargin;
                    }
                    
                    int miniHeight = state.miniPlayer.getReservedTotalHeight();
                    
                    int playerMargin = 0;
                    if (state.miniPlayer.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                        playerMargin = ((ViewGroup.MarginLayoutParams) state.miniPlayer.getLayoutParams()).bottomMargin;
                    }
                    
                    return base + playerAreaMargin + playerMargin + miniHeight;
                }
            }
        }
        return 0;
    }

    public static int dpToPx(Context context, int dp) {
        return (int) (dp * context.getResources().getDisplayMetrics().density);
    }
}

