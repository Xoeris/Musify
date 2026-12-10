package com.xoeris.android.app.musify.adapter;

import android.content.Context;
import android.view.View;
import java.util.ArrayList;
import java.util.List;
import xime.media.entity.TrackEntity;
import xime.media.ui.MediaOrbitAdapter;

/* TrackAdapter restoration. */
public class TrackAdapter extends MediaOrbitAdapter {
    private List<TrackEntity> tracks = new ArrayList<>();
    private OnTrackClickListener listener;

    public interface OnTrackClickListener {
        void onTrackClick(TrackEntity track, int position);
        void onTrackMoreClick(TrackEntity track, int position, View view);
    }

    public TrackAdapter(Context context) {
        super(null);
    }

    public void setOnTrackClickListener(OnTrackClickListener listener) {
        this.listener = listener;
    }

    public void setTracks(List<TrackEntity> tracks) {
        this.tracks = tracks != null ? tracks : new ArrayList<>();
        notifyDataSetChanged();
    }

    public List<TrackEntity> getTracks() {
        return tracks;
    }
}

