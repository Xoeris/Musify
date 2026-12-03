package com.xoeris.android.app.musify.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import xime.imaging.Prism;
import xime.imaging.PrismOptions;
import com.xoeris.android.app.musify.R;
import xime.ui.view.TextView;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import xime.media.entity.PlaylistEntity;

/* PlaylistSelectionAdapter restoration. */
public class PlaylistSelectionAdapter extends RecyclerView.Adapter<PlaylistSelectionAdapter.ViewHolder> {
    private final Context context;
    private final OnPlaylistClickListener listener;
    private final List<PlaylistEntity> playlists;
    private final List<PlaylistEntity> playlistsAll = new ArrayList<>();
    private final Set<Long> selectedIds = new HashSet<>();

    public interface OnPlaylistClickListener {
        void onPlaylistClick(PlaylistEntity playlist);
        void onSelectionChanged(int count);
    }

    public PlaylistSelectionAdapter(Context context, List<PlaylistEntity> playlists, OnPlaylistClickListener listener) {
        this.context = context;
        this.playlists = playlists;
        this.listener = listener;
        this.playlistsAll.addAll(playlists);
        setHasStableIds(true);
    }

    public void setPlaylists(List<PlaylistEntity> newList) {
        this.playlists.clear();
        if (newList != null) {
            this.playlists.addAll(newList);
        }
        this.playlistsAll.clear();
        this.playlistsAll.addAll(this.playlists);
        notifyDataSetChanged();
    }

    public void filter(String query) {
        this.playlists.clear();
        if (query == null || query.trim().isEmpty()) {
            this.playlists.addAll(this.playlistsAll);
        } else {
            String lower = query.toLowerCase(Locale.getDefault()).trim();
            for (PlaylistEntity p : this.playlistsAll) {
                if (p.getName() != null && p.getName().toLowerCase(Locale.getDefault()).contains(lower)) {
                    this.playlists.add(p);
                }
            }
        }
        notifyDataSetChanged();
    }

    @Override
    public long getItemId(int position) {
        return position < 0 || position >= this.playlists.size() ? -1L : this.playlists.get(position).getId();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(this.context).inflate(R.layout.item_playlist_selection, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        final PlaylistEntity playlist = this.playlists.get(position);
        holder.name.setText(playlist.getName() != null ? playlist.getName() : "Unnamed Playlist");
        if (holder.trackCount != null) holder.trackCount.setText(playlist.getTrackCount() + " tracks");
        if (holder.createdDate != null) {
            SimpleDateFormat sdf = new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault());
            holder.createdDate.setText("Created " + sdf.format(new Date(playlist.getCreatedAt())));
        }
        
        boolean isSelected = this.selectedIds.contains(playlist.getId());
        holder.itemView.setSelected(isSelected);
        holder.checkIcon.setVisibility(isSelected ? View.VISIBLE : View.GONE);
        
        if (playlist.getBackgroundImageUri() != null && !playlist.getBackgroundImageUri().isEmpty()) {
            holder.icon.setPadding(0, 0, 0, 0);
            Object model = playlist.getBackgroundImageUri().startsWith("/") ? new File(playlist.getBackgroundImageUri()) : playlist.getBackgroundImageUri();
            Prism.with(this.context).load(model).apply(new PrismOptions().centerCrop().placeholder(R.drawable.ic_playlist_play, this.context)).into(holder.icon);
        } else {
            holder.icon.setImageResource(R.drawable.ic_playlist_play);
            holder.icon.setPadding(12, 12, 12, 12);
        }
        
        holder.itemView.setOnClickListener(v -> {
            toggle(playlist, position);
        });

        // A long press picks the row as well, the same way it does in the
        // other lists.
        holder.itemView.setOnLongClickListener(v -> {
            toggle(playlist, position);
            return true;
        });
    }

    /** Picks a playlist, or puts it back if it was picked already. */
    private void toggle(PlaylistEntity playlist, int position) {
        if (this.selectedIds.contains(playlist.getId())) this.selectedIds.remove(playlist.getId());
        else this.selectedIds.add(playlist.getId());
        notifyItemChanged(position);
        if (this.listener != null) this.listener.onSelectionChanged(this.selectedIds.size());
    }

    public List<PlaylistEntity> getSelectedPlaylists() {
        List<PlaylistEntity> selected = new ArrayList<>();
        for (PlaylistEntity p : this.playlists) {
            if (this.selectedIds.contains(p.getId())) selected.add(p);
        }
        return selected;
    }

    @Override
    public int getItemCount() {
        return this.playlists.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        View checkIcon;
        xime.ui.view.TextView createdDate, name, trackCount;
        ImageView icon;

        ViewHolder(View view) {
            super(view);
            this.name = view.findViewById(R.id.playlistName);
            this.trackCount = view.findViewById(R.id.trackCount);
            this.createdDate = view.findViewById(R.id.createdDate);
            this.icon = view.findViewById(R.id.playlistIcon);
            this.checkIcon = view.findViewById(R.id.checkIcon);
        }
    }
}

