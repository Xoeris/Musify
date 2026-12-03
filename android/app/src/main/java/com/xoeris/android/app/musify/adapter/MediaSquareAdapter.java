package com.xoeris.android.app.musify.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import com.xoeris.android.app.musify.R;
import xime.media.Metadata;
import xime.media.ui.MediaOrbitAdapter;

/* MediaSquareAdapter restoration. */
public class MediaSquareAdapter extends MediaOrbitAdapter {

    public interface OnMediaSquareClickListener {
        void onClick(Metadata metadata, int position);
    }

    public MediaSquareAdapter(final OnMediaSquareClickListener listener) {
        super(listener != null ? new MediaOrbitAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(Metadata metadata, int position) {
                listener.onClick(metadata, position);
            }

            @Override
            public void onItemMoreClick(Metadata metadata, View view) {
            }
        } : null);
    }

    @NonNull
    @Override
    public MediaOrbitAdapter.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_media_square, parent, false);
        MediaOrbitAdapter.ViewHolder vh = new MediaOrbitAdapter.ViewHolder(view);
        setupViewHolderListeners(vh);
        return vh;
    }
}

