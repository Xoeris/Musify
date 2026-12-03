package com.xoeris.android.app.musify.manager;

import android.content.Context;
import xime.media.SleepTimer;

/* SleepTimerManager restoration. */
public class SleepTimerManager {
    public static void startTimer(Context context, int durationMinutes) {
        SleepTimer.startTimer(context, durationMinutes);
    }

    public static void cancelTimer() {
        SleepTimer.cancelTimer();
    }

    public static boolean isTimerActive() {
        return SleepTimer.isTimerActive();
    }

    public static long getRemainingTime() {
        return SleepTimer.getRemainingTime();
    }

    public static String getFormattedRemainingTime() {
        return SleepTimer.getFormattedRemainingTime();
    }
}

