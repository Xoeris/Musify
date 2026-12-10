package com.xoeris.android.app.musify.adapter;

import android.content.res.Resources;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import xime.media.entity.PlaylistEntity;

/* QuickAccessAdapter restoration. */
public class QuickAccessAdapter extends RecyclerView.Adapter<QuickAccessAdapter.ViewHolder> {
    private final OnQuickAccessClickListener listener;
    private List<PlaylistEntity> playlists = new ArrayList<>();
    private Map<Long, String> thumbnails = new HashMap<>();

    public interface OnQuickAccessClickListener {
        void onClick(PlaylistEntity playlist, View title, View artwork, View card);
    }

    public QuickAccessAdapter(OnQuickAccessClickListener listener) {
        this.listener = listener;
    }

    public void setPlaylists(List<PlaylistEntity> playlists) {
        this.playlists = playlists;
        notifyDataSetChanged();
    }

    public void setPlaylistThumbnails(Map<Long, String> thumbnails) {
        this.thumbnails.putAll(thumbnails);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_playlist_square, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        final PlaylistEntity playlist = this.playlists.get(position);
        holder.title.setText(playlist.getName());
        holder.subtitle.setText(playlist.getDescription());
        
        String art = this.thumbnails.get(playlist.getId());
        if (art == null) art = playlist.getBackgroundImageUri();
        
        if (art != null && !art.isEmpty()) {
            holder.image.setPadding(0, 0, 0, 0);
            Object model = art.startsWith("/") ? new File(art) : art;
            Prism.with(holder.itemView.getContext()).load(model).apply(new PrismOptions().centerCrop()).crossFade(false).into(holder.image);
        } else {
            holder.image.setImageResource(R.drawable.ic_playlist_play);
            holder.image.setPadding(dpToPx(32), dpToPx(32), dpToPx(32), dpToPx(32));
        }
        
        holder.itemView.setOnClickListener(v -> {
            if (this.listener != null) this.listener.onClick(playlist, holder.title, holder.image, holder.itemView);
        });
    }

    private int dpToPx(int value) {
        return (int) (value * Resources.getSystem().getDisplayMetrics().density);
    }

    @Override
    public int getItemCount() {
        return this.playlists.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        ImageView image;
        xime.ui.view.TextView subtitle, title;

        ViewHolder(View view) {
            super(view);
            this.image = view.findViewById(R.id.playlistImage);
            this.title = view.findViewById(R.id.playlistTitle);
            this.subtitle = view.findViewById(R.id.playlistSubtitle);
        }
    }
}

