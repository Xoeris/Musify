package com.xoeris.android.app.musify.utils;

import android.app.Activity;
import android.content.Intent;
import android.view.View;

import xime.animation.CardMorpher;

/** Musify adapter for XIME's reusable Activity card morph. */
public final class ActivityMorph {
    public static final String SHARED_TITLE = "morph_title";
    public static final String SHARED_ART = "morph_art";
    public static final String SHARED_CARD = "morph_card";
    public static final long DURATION_MS = CardMorpher.DEFAULT_DURATION_MS;

    public interface TargetProvider { View get(); }

    private ActivityMorph() {}

    public static void open(Activity activity, View title, View art, View card, Intent intent) {
        if (TabletSplitManager.isTabletSplitMode(activity)) {
            activity.startActivity(intent);
            return;
        }
        float radius = resolveCornerRadius(activity, card);
        CardMorpher.Options options = new CardMorpher.Options()
                .setCornerRadiusPx(radius)
                .setSharedElementSource(art);
        CardMorpher.open(activity, card, intent, options);
    }

    public static void prepareEnter(Activity activity, TargetProvider title,
                                    TargetProvider art, TargetProvider card) {
        CardMorpher.prepareEnter(activity);
    }

    public static boolean isActive(Activity activity) {
        return CardMorpher.isActive(activity);
    }

    public static boolean consumeReturn(Activity activity) {
        return CardMorpher.consumeReturn(activity);
    }

    public static void startEnter(Activity activity, View content) {
        CardMorpher.startEnter(activity, content);
    }

    public static void startEnter(Activity activity, View content, Runnable complete) {
        CardMorpher.startEnter(activity, content, complete);
    }

    public static boolean setArtworkTarget(Activity activity, View target) {
        return CardMorpher.setSharedElementTarget(activity, target);
    }

    public static boolean finish(Activity activity) {
        return CardMorpher.finish(activity);
    }

    public static void release(Activity activity) {
        CardMorpher.release(activity);
    }

    private static float resolveCornerRadius(Activity activity, View card) {
        if (card instanceof xime.ui.layout.CardLayout) {
            return ((xime.ui.layout.CardLayout) card).getRadius();
        }
        if (card instanceof com.google.android.material.card.MaterialCardView) {
            return ((com.google.android.material.card.MaterialCardView) card).getRadius();
        }
        return 12f * activity.getResources().getDisplayMetrics().density;
    }
}
