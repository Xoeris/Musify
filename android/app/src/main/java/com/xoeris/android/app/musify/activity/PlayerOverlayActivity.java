package com.xoeris.android.app.musify.activity;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.manager.MusicManager;
import xime.media.Metadata;
import xime.ui.activity.Activity;
import xime.media.ui.MediaPlayerView;

/* PlayerOverlayActivity restoration. */
public class PlayerOverlayActivity extends Activity {
    private static final String TAG = "PlayerOverlay";
    private MediaPlayerView miniPlayer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        getWindow().setGravity(android.view.Gravity.BOTTOM);
        setContentView(R.layout.activity_player_overlay);
        this.miniPlayer = findViewById(R.id.miniPlayer);
        this.miniPlayer.setOnClickListener(v -> openFullApp());
        handleIntent(getIntent());
    }

    private void handleIntent(Intent intent) {
        if (intent != null && Intent.ACTION_VIEW.equals(intent.getAction())) {
            Uri uri = intent.getData();
            if (uri != null) {
                Log.d(TAG, "Handling VIEW intent for Overlay: " + uri);
                Metadata metadata = Metadata.fromUri(this, uri);
                if (metadata != null) {
                    MusicManager.getInstance(this).play(metadata);
                    return;
                }
            }
        } else {
            finish();
        }
    }

    private void openFullApp() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(intent);
        finish();
    }

    @Override
    public void onBackPressed() {
        super.onBackPressed();
        finish();
    }
}

