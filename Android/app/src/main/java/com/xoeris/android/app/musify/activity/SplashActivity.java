package com.xoeris.android.app.musify.activity;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import xime.ui.onboarding.IconSplash;
import com.xoeris.android.app.musify.fragment.SettingsFragment;

public class SplashActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (SettingsFragment.isSplashEnabled(this)) {
            IconSplash.show(this, OnboardingActivity.class);
        } else {
            IconSplash.open(this, OnboardingActivity.class);
        }
    }
}
