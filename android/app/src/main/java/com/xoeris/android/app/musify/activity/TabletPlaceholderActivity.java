package com.xoeris.android.app.musify.activity;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.xoeris.android.app.musify.R;

/**
 * Right-pane placeholder shown in Tablet Mode (side-by-side) before a playlist, track editor,
 * or detail screen is opened, mirroring Telegram & Metadator's two-pane experience.
 */
public class TabletPlaceholderActivity extends BaseActivity {

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(surfaceColor);
        int pad = dpToPx(32);
        root.setPadding(pad, pad, pad, pad);

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_music_note);
        int iconSize = dpToPx(64);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(iconSize, iconSize);
        iconLp.bottomMargin = dpToPx(16);
        icon.setImageTintList(ColorStateList.valueOf(ColorUtils.setAlphaComponent(primaryColor, 180)));
        root.addView(icon, iconLp);

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextSize(20f);
        title.setTextColor(onSurfaceColor);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Select a playlist, track, or option on the left");
        subtitle.setTextSize(14f);
        subtitle.setTextColor(ColorUtils.setAlphaComponent(onSurfaceColor, 150));
        subtitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dpToPx(8);
        root.addView(subtitle, subLp);

        setContentView(root);
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
