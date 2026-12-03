package com.xoeris.android.app.musify.utils;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.ViewCompat;

import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.activity.MainActivity;

import xime.ui.menu.FooterMenu;

/**
 * The glass bar with a screen's options. It floats above the main footer, only while the options are on offer,
 * and the mini player and floating buttons slide up to make room for it.
 */
public class FloatingActionBar {

    private final FooterMenu main;
    private FooterMenu bar;
    private boolean wanted;
    /** Icons and titles that changed after the menu was chosen, such as play turning into pause. */
    private final java.util.Map<Integer, Item> changed = new java.util.HashMap<>();
    private int shownMenu;
    private final long createdAt = android.os.SystemClock.uptimeMillis();

    private static final class Item {
        final int icon;
        final CharSequence title;

        Item(int icon, CharSequence title) {
            this.icon = icon;
            this.title = title;
        }
    }

    /** A screen that may need to ask before one of the main bar's tabs takes the user away. */
    public interface LeaveGuard {
        void leaveThen(Runnable leave);
    }

    /**
     * Gives a screen without a bottom bar the main bar.
     *
     * @param lift Controls pinned to the bottom of the screen, which are moved up to stay clear of it.
     * @param pad  Scrolling views, which get room at their end so the last row can be reached.
     */
    public static void addMainNavigation(Activity activity, int highlighted, View[] lift, View[] pad) {
        final float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout holder = activity.findViewById(R.id.staticBottomContainer);
        if (holder == null) {
            holder = new xime.ui.layout.LinearLayout(activity);
            holder.setId(R.id.staticBottomContainer);
            holder.setOrientation(LinearLayout.VERTICAL);
            ((ViewGroup) activity.findViewById(android.R.id.content)).addView(holder, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        }
        final FooterMenu footer = new FooterMenu(activity);
        footer.setId(R.id.bottom_navigation);
        final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(64 * density));
        final int side = Math.round(16 * density);
        params.setMargins(side, 0, side, side);
        holder.addView(footer, params);
        useAsMainNavigation(activity, footer, highlighted);

        final View bar = holder;
        final int[] margins = new int[lift == null ? 0 : lift.length];
        for (int i = 0; i < margins.length; i++) {
            margins[i] = ((ViewGroup.MarginLayoutParams) lift[i].getLayoutParams()).bottomMargin;
        }
        final int[] paddings = new int[pad == null ? 0 : pad.length];
        for (int i = 0; i < paddings.length; i++) paddings[i] = pad[i].getPaddingBottom();
        // The bar's height is only known once laid out, and the player adds to it.
        bar.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            final int room = footer.getVisibility() != View.VISIBLE ? 0
                    : Math.max(bar.getHeight(), GlobalMiniPlayerManager.getTotalReservedHeight(activity));
            for (int i = 0; i < margins.length; i++) {
                ViewGroup.MarginLayoutParams p = (ViewGroup.MarginLayoutParams) lift[i].getLayoutParams();
                if (p.bottomMargin != margins[i] + room) {
                    p.bottomMargin = margins[i] + room;
                    lift[i].setLayoutParams(p);
                }
            }
            for (int i = 0; i < paddings.length; i++) {
                final View view = pad[i];
                if (view.getPaddingBottom() != paddings[i] + room) {
                    if (view instanceof ViewGroup) ((ViewGroup) view).setClipToPadding(false);
                    view.setPadding(view.getPaddingLeft(), view.getPaddingTop(), view.getPaddingRight(),
                            paddings[i] + room);
                }
            }
        });
    }

    public FloatingActionBar(FooterMenu main) {
        this.main = main;
    }

    /**
     * Turns a screen's footer into the main bar: the tabs of the home screen, each opening that tab.
     *
     * @param highlighted The tab this screen belongs to.
     */
    public static void useAsMainNavigation(Activity activity, FooterMenu footer, int highlighted) {
        footer.setSelectedItemId(highlighted);
        footer.setMenu(R.menu.bottom_navigation_menu);
        footer.setOnItemSelectedListener(item -> {
            final Runnable leave = () -> {
                activity.startActivity(new Intent(activity, MainActivity.class)
                        .putExtra(MainActivity.EXTRA_OPEN_TAB, item.getItemId())
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                activity.finish();
            };
            if (activity instanceof LeaveGuard) ((LeaveGuard) activity).leaveThen(leave);
            else leave.run();
            return true;
        });
        footer.setBlurRootView(activity.findViewById(android.R.id.content));
        // Checked on every layout: the pane an activity sits in is only known once shown, and can change.
        footer.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            final int visibility = isSecondPane(activity) ? View.INVISIBLE : View.VISIBLE;
            if (footer.getVisibility() != visibility) footer.setVisibility(visibility);
        });
    }

    /** In Tablet Mode only the first pane (left, or right in RTL languages) keeps the main bar. */
    private static boolean isSecondPane(Activity activity) {
        if (!TabletSplitManager.isEmbeddedSecondary(activity)) return false;
        final View decor = activity.getWindow().getDecorView();
        final int[] at = new int[2];
        decor.getLocationOnScreen(at);
        final boolean rtl = decor.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        return rtl ? at[0] == 0 : at[0] > 0;
    }

    /** Above the main bar, or in its place when this pane does not show it. */
    private int bottomMargin(View decor, int[] footerAt, int[] decorAt, int gap) {
        this.main.getLocationInWindow(footerAt);
        decor.getLocationInWindow(decorAt);
        final int above = decor.getHeight() - (footerAt[1] - decorAt[1]);
        return this.main.getVisibility() == View.VISIBLE ? above + gap : above - this.main.getHeight();
    }

    /** Fades and pops the bar in; waits for the first layout if the footer has no size yet. */
    public void show(int menu, FooterMenu.OnItemSelectedListener listener) {
        if (this.main == null || menu == 0) return;
        this.wanted = true;
        if (this.main.getHeight() == 0) {
            OneShotPreDrawListener.add(this.main, () -> {
                if (this.wanted) show(menu, listener);
            });
            return;
        }
        final Activity activity = findActivity(this.main.getContext());
        if (activity == null) return;
        // While a screen is still morphing open, the bar would fade in unseen and without its blur: wait it out.
        final long opening = ActivityMorph.DURATION_MS - (android.os.SystemClock.uptimeMillis() - this.createdAt);
        if (opening > 0 && this.bar == null && ActivityMorph.isActive(activity)) {
            this.main.postDelayed(() -> {
                if (this.wanted) show(menu, listener);
            }, opening);
            return;
        }
        if (this.bar != null) {
            // Already floating: only the options change, with a small pop.
            this.bar.setOnItemSelectedListener(listener);
            if (menu == this.shownMenu) return;
            fill(this.bar, menu);
            this.bar.setScaleX(0.92f);
            this.bar.setScaleY(0.92f);
            this.bar.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setDuration(240)
                    .setInterpolator(new OvershootInterpolator(1.4f)).start();
            return;
        }
        final ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
        final float density = activity.getResources().getDisplayMetrics().density;
        final int gap = Math.round(8 * density);
        final int side = Math.round(16 * density);

        final FooterMenu view = new FooterMenu(activity);
        fill(view, menu);
        view.setOnItemSelectedListener(listener);

        final int[] footerAt = new int[2];
        final int[] decorAt = new int[2];
        final FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, this.main.getHeight(), Gravity.BOTTOM);
        params.setMargins(side, 0, side, bottomMargin(decor, footerAt, decorAt, gap));
        decor.addView(view, params);
        // Attaching makes a footer set its own bottom margin from the insets, which would put this bar on top of
        // the main one. Replaced here, after attaching, so the margin above stays.
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> insets);
        view.setElevation(40 * density);
        view.setBlurRootView(activity.findViewById(android.R.id.content));
        this.bar = view;
        // The footer can still move, for example when the system insets arrive; the bar follows it.
        this.main.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (this.bar != view || t == ot) return;
            final int bottom = bottomMargin(decor, footerAt, decorAt, gap);
            if (params.bottomMargin != bottom) {
                params.bottomMargin = bottom;
                view.post(() -> view.setLayoutParams(params));
            }
        });

        view.setAlpha(0f);
        view.setScaleX(0.85f);
        view.setScaleY(0.85f);
        view.setTranslationY(24 * density);
        view.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setDuration(320)
                .setInterpolator(new OvershootInterpolator(1.4f)).start();
        GlobalMiniPlayerManager.setActionBarOffset(activity, this.main.getHeight() + gap);
    }

    private void fill(FooterMenu view, int menu) {
        this.shownMenu = menu;
        // Any id that is not -1 keeps the first action from being highlighted as if it were a tab.
        view.setSelectedItemId(View.NO_ID - 1);
        view.setMenu(menu);
        applyChanges(view);
    }

    /** Changes one option's icon and title, now and whenever its menu is shown again. */
    public void setItem(int id, int icon, CharSequence title) {
        this.changed.put(id, new Item(icon, title));
        if (this.bar != null) applyChanges(this.bar);
    }

    private void applyChanges(FooterMenu view) {
        boolean any = false;
        for (java.util.Map.Entry<Integer, Item> entry : this.changed.entrySet()) {
            final android.view.MenuItem item = view.getMenu().findItem(entry.getKey());
            if (item == null) continue;
            item.setIcon(entry.getValue().icon);
            item.setTitle(entry.getValue().title);
            any = true;
        }
        if (any) view.refresh();
    }

    public void hide() {
        this.wanted = false;
        final FooterMenu view = this.bar;
        if (view == null) return;
        this.bar = null;
        final float density = view.getResources().getDisplayMetrics().density;
        view.setOnItemSelectedListener(null);
        view.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f).translationY(24 * density).setDuration(200)
                .setInterpolator(new AccelerateInterpolator())
                .withEndAction(() -> {
                    if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
                }).start();
        GlobalMiniPlayerManager.setActionBarOffset(findActivity(view.getContext()), 0);
    }

    private static Activity findActivity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }
}
