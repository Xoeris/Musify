package com.xoeris.android.app.musify.dialog;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;

import com.xoeris.android.app.musify.R;

import xime.ui.common.TextField;
import xime.ui.dialog.Dialog;
import xime.ui.utils.Window;

public class CreatePlaylistDialog extends Dialog {

    private final OnPlaylistCreatedListener listener;

    public CreatePlaylistDialog(@NonNull Context context, OnPlaylistCreatedListener listener) {
        super(context);
        this.listener = listener;
        init();
    }

    private void init() {
        android.view.View view = android.view.LayoutInflater.from(getContext()).inflate(R.layout.dialog_create_playlist, this, false);
        setContentView(view);

        android.view.WindowManager.LayoutParams params = getLayoutParams2();
        params.width = android.view.WindowManager.LayoutParams.MATCH_PARENT;
        params.height = android.view.WindowManager.LayoutParams.WRAP_CONTENT;

        android.app.Activity activity = (android.app.Activity) getContext();
        if (activity != null) {
            setToken(activity.getWindow().getDecorView().getWindowToken());
            Window.applyGlassToPanel(this, activity.getWindow().getDecorView());
        }

        TextField etName = findViewById(R.id.playlistNameInput);
        View btnCreate = findViewById(R.id.btn_create);
        View btnCancel = findViewById(R.id.btn_cancel);

        if (btnCreate != null) {
            btnCreate.setOnClickListener(v -> {
                if (etName != null) {
                    String name = etName.getText().trim();
                    if (!name.isEmpty()) {
                        listener.onPlaylistCreated(name);
                        dismiss();
                    } else {
                        etName.getEditText().setError("Name cannot be empty");
                    }
                }
            });
        }

        if (btnCancel != null) {
            btnCancel.setOnClickListener(v -> dismiss());
        }
    }

    public interface OnPlaylistCreatedListener {
        void onPlaylistCreated(String name);
    }
}
