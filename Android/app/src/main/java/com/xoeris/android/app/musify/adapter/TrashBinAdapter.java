package com.xoeris.android.app.musify.adapter;

import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import java.util.List;
import xime.media.entity.DeletedPlaylistEntity;
import xime.media.ui.MediaOrbitAdapter;

public class TrashBinAdapter extends MediaOrbitAdapter {

    public interface OnDeletedPlaylistClickListener {
        void onRestorePlaylist(DeletedPlaylistEntity playlist);
        void onPermanentlyDelete(DeletedPlaylistEntity playlist);
    }

    private List<DeletedPlaylistEntity> deletedPlaylists;
    private OnDeletedPlaylistClickListener listener;

    public TrashBinAdapter(List<DeletedPlaylistEntity> deletedPlaylists, OnDeletedPlaylistClickListener listener) {
        super(null);
        this.deletedPlaylists = deletedPlaylists;
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        // Since it's a stub restoration, I'll just return a basic holder for now
        // Standard implementation would inflate a specific layout
        return super.onCreateViewHolder(parent, viewType);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        // Standard implementation would bind DeletedPlaylistEntity data to the view
    }

    @Override
    public int getItemCount() {
        return deletedPlaylists != null ? deletedPlaylists.size() : 0;
    }
}
