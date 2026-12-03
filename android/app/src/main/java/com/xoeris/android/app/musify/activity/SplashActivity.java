package com.xoeris.android.app.musify.activity;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.cloud.PlaylistCloudSync;
import com.xoeris.android.app.musify.fragment.SettingsFragment;

import xime.ui.bar.LinearProgressBar;

/* SplashActivity restoration. */
public class SplashActivity extends xime.ui.activity.SplashActivity {
    private static final int SPLASH_DELAY = 500;
    private String lastStatus = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (!SettingsFragment.isSplashEnabled(this)) {
            navigateToMainActivity();
        } else {
            super.onCreate(savedInstanceState);
        }
    }

    @Override
    protected void onPrepareSplash() {
        if (this.titleView != null) this.titleView.setText(R.string.app_name);
        if (this.subtitleView != null) this.subtitleView.setText(R.string.xoeris_music_player);
        if (this.logoView != null) this.logoView.setImageResource(R.mipmap.ic_launcher);
        if (this.linearTrackBar != null) {
            ((LinearProgressBar) this.linearTrackBar).setProgressColor(getResources().getColor(R.color.yellow_primary, null));
            ((LinearProgressBar) this.linearTrackBar).setProgressStyle(2);
        }
        
        startLoadingAnimation(SPLASH_DELAY, this::navigateToMainActivity);
    }

    @Override
    protected void onProgressUpdate(int progress) {
        if (this.statusView == null) return;
        String status;
        if (progress < 25) status = "Initializing core modules...";
        else if (progress < 50) status = "Scanning musify library...";
        else if (progress < 75) status = "Optimizing audio engine...";
        else if (progress < 95) status = "Preparing your event...";
        else status = "Ready to play!";
        
        if (!status.equals(this.lastStatus)) {
            this.statusView.setText(status);
            this.lastStatus = status;
        }
    }

    private static final String PREF_ONBOARDING = "musify_onboarding";
    private static final String KEY_ONBOARDING_DONE = "completed";

    private void navigateToMainActivity() {
        SharedPreferences prefs = getSharedPreferences(PREF_ONBOARDING, 0);
        boolean onboardingDone = prefs.getBoolean(KEY_ONBOARDING_DONE, false);
        if (onboardingDone) {
            Intent intent = new Intent(this, MainActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
        } else {
            prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply();
            Intent onboarding = xime.ui.onboarding.XoerisOnboardingActivity
                    .appLoginIntent(this, MainActivity.class, "Musify")
                    .putExtra(xime.ui.onboarding.XoerisOnboardingActivity.EXTRA_MAIN_ACTIVITY, MainActivity.class.getName())
                    .putExtra(xime.ui.onboarding.XoerisOnboardingActivity.EXTRA_SKIP_AUTH, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(onboarding);
        }
        
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, android.R.anim.fade_in, android.R.anim.fade_out);
        } else {
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }
        finish();
    }
}

