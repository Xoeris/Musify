package com.xoeris.android.app.musify.fragment;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.activity.MainActivity;
import xime.ui.menu.HeaderMenu;
import xime.ui.fragment.Fragment;

/* MusicFragment restoration. */
public class MusicFragment extends Fragment {
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_music, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        setupHeader();
        hideFab();
    }

    private void hideFab() {
        if (getActivity() instanceof MainActivity) {
            View fab = ((MainActivity) getActivity()).getFab();
            if (fab != null) fab.setVisibility(View.GONE);
        }
    }

    private void setupHeader() {
        if (getActivity() instanceof MainActivity) {
            HeaderMenu header = ((MainActivity) getActivity()).getHeaderAction();
            if (header != null) {
                header.setTitle("Music");
                header.useSearchControl(null);
            }
        }
    }
}

