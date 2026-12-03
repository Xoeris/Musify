package com.xoeris.android.app.musify.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;
import xime.imaging.Prism;
import xime.imaging.PrismOptions;
import com.xoeris.android.app.musify.R;
import xime.ui.view.TextView;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import xime.media.entity.PlaylistEntity;
import xime.media.entity.PlaylistWithArt;
import xime.media.ui.ListSelection;
import xime.ui.common.IconButton;

/* PlaylistListAdapter restoration. */
public class PlaylistListAdapter extends RecyclerView.Adapter<PlaylistListAdapter.ViewHolder> {
    private final OnPlaylistClickListener listener;
    private List<PlaylistWithArt> playlists = new ArrayList<>();
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault());
    /** The playlists that are picked. A long press starts it. */
    private final ListSelection selection = new ListSelection();

    /** The playlists that are picked. A long press starts the selection. */
    public ListSelection getSelection() {
        return this.selection;
    }

    /** The playlists on the list. */
    public List<PlaylistWithArt> getPlaylists() {
        return this.playlists;
    }

    public interface OnPlaylistClickListener {
        void onPlaylistClick(PlaylistEntity playlist, int position, View titleView, View artView, View cardView);
        void onPlaylistDelete(PlaylistEntity playlist);
        void onPlaylistEdit(PlaylistEntity playlist);
        void onPlaylistShare(PlaylistEntity playlist);
    }

    public PlaylistListAdapter(OnPlaylistClickListener listener) {
        this.listener = listener;
        // The list runs inside a concat adapter, which only accepts adapters
        // with stable ids.
        setHasStableIds(true);
        // The rows carry a tick while the list is picking them, so they have
        // to be drawn again when the picking starts and when it ends.
        this.selection.addListener(new ListSelection.Listener() {
            @Override
            public void onSelectionModeChanged(boolean active) {
                notifyDataSetChanged();
            }

            @Override
            public void onSelectionCountChanged(int count) {
            }
        });
    }

    @Override
    public long getItemId(int position) {
        if (position < 0 || position >= this.playlists.size()) return RecyclerView.NO_ID;
        return this.playlists.get(position).getPlaylist().getId();
    }

    public void setPlaylists(List<PlaylistWithArt> playlists) {
        final List<PlaylistWithArt> incoming = playlists != null
                ? new ArrayList<>(playlists) : new ArrayList<>();
        final List<PlaylistWithArt> previous = new ArrayList<>(this.playlists);
        this.playlists = incoming;
        // The list is diffed instead of being rebound from scratch. The filter
        // runs on every keystroke, and rebinding every row each time was what
        // made this list stutter.
        final DiffUtil.DiffResult result = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override public int getOldListSize() { return previous.size(); }
            @Override public int getNewListSize() { return incoming.size(); }
            @Override public boolean areItemsTheSame(int oldPos, int newPos) {
                return previous.get(oldPos).getPlaylist().getId()
                        == incoming.get(newPos).getPlaylist().getId();
            }
            @Override public boolean areContentsTheSame(int oldPos, int newPos) {
                return areItemsTheSame(oldPos, newPos);
            }
        });
        result.dispatchUpdatesTo(this);
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_playlist, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        final PlaylistWithArt playlistWithArt = this.playlists.get(position);
        final PlaylistEntity playlist = playlistWithArt.getPlaylist();
        holder.name.setText(playlist.getName());
        holder.description.setText(playlist.getDescription());
        holder.trackCount.setText(playlist.getTrackCount() + " tracks");
        holder.language.setText(playlist.getLanguage() != null ? playlist.getLanguage() : "English");
        holder.date.setText(this.dateFormat.format(new Date(playlist.getCreatedAt())));

        // The tick, and the more button out of the way, while the list is
        // picking playlists.
        final boolean selecting = selection.isActive();
        if (holder.selectionCheckbox != null) {
            holder.selectionCheckbox.setVisibility(selecting ? View.VISIBLE : View.GONE);
            if (selecting) {
                holder.selectionCheckbox.setImageResource(selection.isSelected(String.valueOf(playlist.getId()))
                        ? xime.R.drawable.xoeris_check_box_marked
                        : xime.R.drawable.xoeris_check_box_blank);
            }
        }
        if (holder.btnMore != null) {
            holder.btnMore.setVisibility(selecting ? View.GONE : View.VISIBLE);
        }

        holder.itemView.setOnClickListener(v -> {
            // While the list is picking playlists, a tap picks one instead of
            // opening it.
            if (selection.isActive()) {
                selection.toggle(String.valueOf(playlist.getId()));
                notifyDataSetChanged();
                return;
            }
            if (this.listener != null) this.listener.onPlaylistClick(playlist, position, holder.name, holder.icon, holder.itemView);
        });

        // A long press starts the selection.
        holder.itemView.setOnLongClickListener(v -> {
            selection.start(String.valueOf(playlist.getId()));
            notifyDataSetChanged();
            return true;
        });

        holder.btnMore.setOnClickListener(v -> {
            xime.ui.menu.BlurPopupMenu popup = new xime.ui.menu.BlurPopupMenu(v.getContext(), v);
            popup.getMenu().add("Edit");
            popup.getMenu().add("Share");
            popup.getMenu().add("Delete");
            popup.setOnMenuItemClickListener(item -> {
                String title = item.getTitle().toString();
                if (title.equals("Edit")) this.listener.onPlaylistEdit(playlist);
                else if (title.equals("Share")) this.listener.onPlaylistShare(playlist);
                else if (title.equals("Delete")) this.listener.onPlaylistDelete(playlist);
                return true;
            });
            popup.show();
        });
        
        String artUri = playlist.getBackgroundImageUri();
        if ((artUri == null || artUri.isEmpty()) && playlistWithArt.getFirstTrackArt() != null) {
            artUri = playlistWithArt.getFirstTrackArt();
        }

        if (artUri != null && !artUri.isEmpty()) {
            holder.icon.setPadding(0, 0, 0, 0);
            holder.icon.setImageTintList(null);
            holder.background.setVisibility(View.VISIBLE);
            
            // Set initial height to 1 to prevent layout expansion
            ViewGroup.LayoutParams initialLp = holder.background.getLayoutParams();
            initialLp.height = 1;
            holder.background.setLayoutParams(initialLp);

            Object model = artUri.startsWith("/") ? new File(artUri) : artUri;
            Prism.with(holder.itemView.getContext()).load(model).apply(new PrismOptions().centerCrop()).into(holder.icon);
            Prism.with(holder.itemView.getContext()).load(model).apply(new PrismOptions().centerCrop()).into(holder.background);
            
            holder.itemView.post(() -> {
                int height = holder.itemView.getHeight();
                if (height > 0) {
                    ViewGroup.LayoutParams lp = holder.background.getLayoutParams();
                    if (lp.height != height) {
                        lp.height = height;
                        holder.background.setLayoutParams(lp);
                    }
                }
            });
        } else {
            holder.icon.setImageResource(R.drawable.ic_playlist_play);
            holder.icon.setPadding(12, 12, 12, 12);
            holder.icon.setImageTintList(holder.originalTintList);
            holder.background.setVisibility(View.GONE);
        }
    }

    @Override
    public int getItemCount() {
        return this.playlists.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        ImageView background, icon;
        View btnMore;
        IconButton selectionCheckbox;
        xime.ui.view.TextView date, name, description, trackCount, language;
        android.content.res.ColorStateList originalTintList;

        ViewHolder(View view) {
            super(view);
            this.name = view.findViewById(R.id.playlistName);
            this.description = view.findViewById(R.id.playlistDescription);
            this.trackCount = view.findViewById(R.id.trackCount);
            this.language = view.findViewById(R.id.playlistLanguage);
            this.date = view.findViewById(R.id.createdDate);
            this.icon = view.findViewById(R.id.playlistIcon);
            this.originalTintList = this.icon.getImageTintList();
            this.background = view.findViewById(R.id.playlistBackground);
            this.btnMore = view.findViewById(R.id.btnMore);
            this.selectionCheckbox = view.findViewById(R.id.selectionCheckbox);
        }
    }
}

