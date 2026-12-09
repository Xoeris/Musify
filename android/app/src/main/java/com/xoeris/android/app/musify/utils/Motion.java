package com.xoeris.android.app.musify.utils;

import android.animation.TimeInterpolator;

/**
 * Voltrix Compositor motion system (Compositor/src/shell/ssd.rs), ported 1:1.
 * Same spring maths, damping ratios, durations and easing curves.
 */
public final class Motion {
    private Motion() {}

    /** Window motion timings, matching the Compositor and the Welcomer morph feel (ms). */
    public static final long GROW_MS = 700L;
    public static final long SHRINK_MS = 440L;
    public static final long TERMINATE_MS = 260L;
    public static final long RESIZE_MS = 360L;

    public static final double OPEN_DAMPING = 0.76;
    public static final double RESIZE_DAMPING = 0.82;
    public static final double SQUEEZE = 0.03;
    /** An animation lasts this many spring response times, by which point the spring is at rest. */
    public static final double SPRING_SPAN = 1.45;

    /** Underdamped spring 0..1, exactly 1 at the end (Compositor spring()). */
    public static float spring(float raw, double damping) {
        if (raw >= 1f) return 1f;
        double omega = Math.PI * 2.0;
        double time = Math.max(0f, raw) * SPRING_SPAN;
        double root = Math.sqrt(1.0 - damping * damping);
        double decay = Math.exp(-damping * omega * time);
        double phase = omega * root * time;
        return (float) (1.0 - decay * (Math.cos(phase) + damping / root * Math.sin(phase)));
    }

    public static float easeOutCubic(float x) {
        x = Math.max(0f, Math.min(1f, x));
        float u = 1f - x;
        return 1f - u * u * u;
    }

    public static float easeInOutQuint(float t) {
        if (t < 0.5f) return (float) (16.0 * Math.pow(t, 5));
        return (float) (1.0 - Math.pow(-2.0 * t + 2.0, 5) / 2.0);
    }

    /** Smoothstep, used by the funnel/stagger easing. */
    public static float smooth(float x) {
        x = Math.max(0f, Math.min(1f, x));
        return x * x * (3f - 2f * x);
    }

    /** Workspace-zoom ease (the plain ease used when no fade is wanted). */
    public static float zoomEase(float raw) {
        float u = raw - 1f;
        final float s = 0.45f;
        return 1f + (s + 1f) * u * u * u + s * u * u;
    }

    /** Open / restore: springs out, overshoots a little and settles. */
    public static final TimeInterpolator OPEN = raw -> spring(raw, OPEN_DAMPING);
    /** Maximize / resize / snap: firmer spring. */
    public static final TimeInterpolator RESIZE = raw -> spring(raw, RESIZE_DAMPING);
    /** Minimize / close: ease in and out. */
    public static final TimeInterpolator CLOSE = Motion::easeInOutQuint;
    public static final TimeInterpolator SMOOTH = Motion::smooth;
}
