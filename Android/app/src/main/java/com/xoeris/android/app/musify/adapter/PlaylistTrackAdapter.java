package com.xoeris.android.app.musify.adapter;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;
import xime.imaging.Prism;
import xime.imaging.PrismOptions;
import com.xoeris.android.app.musify.R;

import xime.ui.common.IconButton;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import xime.media.entity.TrackEntity;
import xime.media.ui.ListSelection;

/* PlaylistTrackAdapter restoration. */
public class PlaylistTrackAdapter extends RecyclerView.Adapter<PlaylistTrackAdapter.ViewHolder> {
    private final Context context;
    private OnPlaylistTrackClickListener listener;
    private OnStartDragListener dragListener;
    private List<TrackEntity> tracks = new ArrayList<>();
    private List<TrackEntity> filteredTracks = new ArrayList<>();
    private final ExecutorService diffExecutor = Executors.newSingleThreadExecutor();
    private String currentTrackPath = "";
    private long currentTrackId = -1;
    private long currentPlaylistId = -1;
    private long adapterPlaylistId = -1;
    private int currentTrackIndex = -1;
    private boolean isPlaying = false;
    /** The rows that are picked. A long press starts it. */
    private final ListSelection selection = new ListSelection();

    public interface OnPlaylistTrackClickListener {
        void onTrackClick(TrackEntity track, int position);
        void onTrackMoreClick(TrackEntity track, int position, View view);
    }

    public interface OnStartDragListener {
        void onStartDrag(RecyclerView.ViewHolder viewHolder);
    }

    public PlaylistTrackAdapter(Context context) {
        this.context = context;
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

    public void setOnPlaylistTrackClickListener(OnPlaylistTrackClickListener listener) {
        this.listener = listener;
    }

    /** The rows that are picked. A long press starts the selection. */
    public ListSelection getSelection() {
        return this.selection;
    }

    public void setOnStartDragListener(OnStartDragListener dragListener) {
        this.dragListener = dragListener;
    }

    public void setTracks(List<TrackEntity> newTracks) {
        final List<TrackEntity> incoming = newTracks != null ? new ArrayList<>(newTracks) : new ArrayList<>();
        final List<TrackEntity> previous = new ArrayList<>(this.filteredTracks);
        this.tracks = incoming;
        // A new list is diffed instead of thrown at the recycler. The old
        // code called notifyDataSetChanged, which rebinds every single row
        // of a long playlist at once and is what made the screen freeze.
        this.diffExecutor.execute(() -> {
            final DiffUtil.DiffResult result = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return previous.size(); }
                @Override public int getNewListSize() { return incoming.size(); }
                @Override public boolean areItemsTheSame(int oldPos, int newPos) { return previous.get(oldPos).getId() == incoming.get(newPos).getId(); }
                @Override public boolean areContentsTheSame(int oldPos, int newPos) { return areItemsTheSame(oldPos, newPos); }
            });
            new Handler(Looper.getMainLooper()).post(() -> {
                this.filteredTracks = new ArrayList<>(incoming);
                result.dispatchUpdatesTo(this);
            });
        });
    }

    /**
     * The row that shows the track that is playing, if there is one.
     */
    private int findCurrentRow() {
        final int count = this.filteredTracks.size();
        if (this.currentTrackId != -1) {
            for (int i = 0; i < count; i++) {
                if (this.filteredTracks.get(i).getId() == this.currentTrackId) return i;
            }
        }
        if (this.currentTrackIndex >= 0 && this.currentTrackIndex < count) {
            return this.currentTrackIndex;
        }
        return -1;
    }

    /**
     * Rebinds only the rows that can show the playing track.
     *
     * <p>When the track changes, or the play state changes, only one or two
     * rows of the list look different. Rebinding the whole list for that is
     * pure waste, and on a long playlist it is what the lag was.
     */
    private void refreshCurrentRow(int previousRow) {
        final int currentRow = findCurrentRow();
        if (previousRow >= 0 && previousRow < this.filteredTracks.size()) {
            notifyItemChanged(previousRow);
        }
        if (currentRow >= 0 && currentRow != previousRow) {
            notifyItemChanged(currentRow);
        }
    }

    public void setCurrentTrackPath(String path) {
        final int previousRow = findCurrentRow();
        this.currentTrackPath = path != null ? path : "";
        refreshCurrentRow(previousRow);
    }

    public void setCurrentTrackId(long id) {
        final int previousRow = findCurrentRow();
        this.currentTrackId = id;
        refreshCurrentRow(previousRow);
    }

    public void setCurrentTrackIndex(int index) {
        if (this.currentTrackIndex != index) {
            int oldIndex = this.currentTrackIndex;
            this.currentTrackIndex = index;
            if (oldIndex != -1) notifyItemChanged(oldIndex);
            if (currentTrackIndex != -1) notifyItemChanged(currentTrackIndex);
        }
    }

    public void setCurrentPlaylistId(long id) {
        final int previousRow = findCurrentRow();
        this.currentPlaylistId = id;
        refreshCurrentRow(previousRow);
    }

    public void setAdapterPlaylistId(long id) {
        final int previousRow = findCurrentRow();
        this.adapterPlaylistId = id;
        refreshCurrentRow(previousRow);
    }

    public void setIsPlaying(boolean isPlaying) {
        final int previousRow = findCurrentRow();
        this.isPlaying = isPlaying;
        refreshCurrentRow(previousRow);
    }

    public List<TrackEntity> getBaseTracks() { return new ArrayList<>(this.tracks); }
    public List<TrackEntity> getVisibleTracks() { return new ArrayList<>(this.filteredTracks); }
    public List<TrackEntity> getTracks() { return getVisibleTracks(); }

    public boolean isFiltered() {
        return this.tracks.size() != this.filteredTracks.size();
    }

    public void filter(final String query) {
        final List<TrackEntity> baseTracks = new ArrayList<>(this.tracks);
        this.diffExecutor.execute(() -> {
            final List<TrackEntity> filtered = new ArrayList<>();
            if (query == null || query.isEmpty()) {
                filtered.addAll(baseTracks);
            } else {
                String lowerQuery = query.toLowerCase();
                for (TrackEntity track : baseTracks) {
                    if ((track.getTitle() != null && track.getTitle().toLowerCase().contains(lowerQuery)) || 
                        (track.getArtist() != null && track.getArtist().toLowerCase().contains(lowerQuery)) || 
                        (track.getAlbum() != null && track.getAlbum().toLowerCase().contains(lowerQuery))) {
                        filtered.add(track);
                    }
                }
            }
            final List<TrackEntity> oldFiltered = new ArrayList<>(this.filteredTracks);
            final DiffUtil.DiffResult result = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return oldFiltered.size(); }
                @Override public int getNewListSize() { return filtered.size(); }
                @Override public boolean areItemsTheSame(int oldPos, int newPos) { return oldFiltered.get(oldPos).getId() == filtered.get(newPos).getId(); }
                @Override public boolean areContentsTheSame(int oldPos, int newPos) { return areItemsTheSame(oldPos, newPos); }
            });
            new Handler(Looper.getMainLooper()).post(() -> {
                filteredTracks = filtered;
                result.dispatchUpdatesTo(this);
            });
        });
    }

    public void removeItem(int position) {
        if (position >= 0 && position < this.tracks.size()) {
            this.tracks.remove(position);
            this.filteredTracks = new ArrayList<>(this.tracks);
            notifyItemRemoved(position);
        }
    }

    public void moveItem(int fromPosition, int toPosition) {
        if (fromPosition < 0 || fromPosition >= this.filteredTracks.size() || toPosition < 0 || toPosition >= this.filteredTracks.size()) return;
        
        TrackEntity movedItem = this.filteredTracks.remove(fromPosition);
        this.filteredTracks.add(toPosition, movedItem);
        
        // Synchronize base list ONLY if it's the same size as filtered (meaning no filter is active)
        if (this.tracks.size() == this.filteredTracks.size()) {
            TrackEntity baseItem = this.tracks.remove(fromPosition);
            this.tracks.add(toPosition, baseItem);
            
            // Local synchronization of playing index to avoid highlight flicker/stale state
            if (currentTrackIndex != -1) {
                if (currentTrackIndex == fromPosition) {
                    currentTrackIndex = toPosition;
                } else if (fromPosition < currentTrackIndex && toPosition >= currentTrackIndex) {
                    currentTrackIndex--;
                } else if (fromPosition > currentTrackIndex && toPosition <= currentTrackIndex) {
                    currentTrackIndex++;
                }
            }
        }
        
        notifyItemMoved(fromPosition, toPosition);
        
        // Notify changes for affected items to update their position numbers
        int start = Math.min(fromPosition, toPosition);
        int count = Math.abs(fromPosition - toPosition) + 1;
        notifyItemRangeChanged(start, count);
    }

    public void shutdown() { this.diffExecutor.shutdown(); }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(this.context).inflate(R.layout.item_playlist_track, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        TrackEntity track = this.filteredTracks.get(position);
        holder.bind(track, position);
        holder.applySelection(selection.isActive(), selection.isSelected(track.getPath()));
    }

    @Override public int getItemCount() { return this.filteredTracks.size(); }
    @Override
    public long getItemId(int position) {
        if (position < 0 || position >= this.filteredTracks.size()) return RecyclerView.NO_ID;
        return this.filteredTracks.get(position).getId();
    }

    /** Only visible rows must be decoded before the activity snapshot is taken. */
    public boolean isVisibleArtworkReady(RecyclerView list) {
        for (int i = 0; i < list.getChildCount(); i++) {
            RecyclerView.ViewHolder holder = list.getChildViewHolder(list.getChildAt(i));
            if (holder instanceof ViewHolder) {
                ViewHolder row = (ViewHolder) holder;
                if (row.artworkExpected && !(row.albumArt.getDrawable()
                        instanceof android.graphics.drawable.BitmapDrawable)) {
                    return false;
                }
            }
        }
        return true;
    }

    public class ViewHolder extends RecyclerView.ViewHolder {
        xime.ui.view.PictureView albumArt, dragHandle;
        boolean artworkExpected;
        IconButton moreButton;
        IconButton selectionCheckbox;
        xime.ui.view.TextView trackArtist, trackTitle, trackDuration, trackPosition;
        xime.ui.layout.CardLayout trackCard;

        ViewHolder(View itemView) {
            super(itemView);
            this.trackCard = itemView.findViewById(R.id.trackCardView);
            this.albumArt = itemView.findViewById(R.id.albumArtImageView);
            this.trackTitle = itemView.findViewById(R.id.titleTextView);
            this.trackArtist = itemView.findViewById(R.id.artistTextView);
            this.trackDuration = itemView.findViewById(R.id.durationTextView);
            this.trackPosition = itemView.findViewById(R.id.positionTextView);
            this.moreButton = itemView.findViewById(R.id.moreButton);
            this.dragHandle = itemView.findViewById(R.id.dragHandle);
            this.selectionCheckbox = itemView.findViewById(R.id.selectionCheckbox);

            // The listeners are set once, when the row is created, and read
            // the position at click time. Setting them on every bind meant
            // three new listeners for every row that went past, which is a
            // lot of garbage while a long list is scrolling.
            itemView.setOnClickListener(v -> {
                int currentPos = getBindingAdapterPosition();
                if (currentPos == -1 || currentPos >= filteredTracks.size()) return;
                TrackEntity clickedTrack = filteredTracks.get(currentPos);
                // While the list is picking rows, a tap picks a row instead of
                // playing it.
                if (selection.isActive()) {
                    selection.toggle(clickedTrack.getPath());
                    notifyDataSetChanged();
                    return;
                }
                if (listener != null) {
                    listener.onTrackClick(clickedTrack, currentPos);
                }
            });
            // A long press starts the selection, the same way it does in the
            // library's own track list.
            itemView.setOnLongClickListener(v -> {
                int currentPos = getBindingAdapterPosition();
                if (currentPos == -1 || currentPos >= filteredTracks.size()) return false;
                selection.start(filteredTracks.get(currentPos).getPath());
                notifyDataSetChanged();
                return true;
            });
            if (this.moreButton != null) {
                this.moreButton.setOnClickListener(v -> {
                    int pos = getBindingAdapterPosition();
                    if (listener != null && pos != -1) listener.onTrackMoreClick(filteredTracks.get(pos), pos, v);
                });
            }
            if (this.dragHandle != null) {
                this.dragHandle.setOnTouchListener((v, event) -> {
                    if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                        if (dragListener != null) dragListener.onStartDrag(this);
                    }
                    return false;
                });
            }
        }

        /** Shows the tick, and puts the more button away while picking. */
        void applySelection(boolean active, boolean selected) {
            if (this.selectionCheckbox != null) {
                this.selectionCheckbox.setVisibility(active ? View.VISIBLE : View.GONE);
                if (active) {
                    this.selectionCheckbox.setImageResource(selected
                            ? xime.R.drawable.xoeris_check_box_marked
                            : xime.R.drawable.xoeris_check_box_blank);
                }
            }
            if (this.moreButton != null) {
                this.moreButton.setVisibility(active ? View.GONE : View.VISIBLE);
            }
            if (this.dragHandle != null) {
                this.dragHandle.setVisibility(active ? View.GONE : View.VISIBLE);
            }
        }

        void bind(TrackEntity track, int position) {
            this.trackTitle.setText(track.getTitle() != null ? track.getTitle() : "Unknown Title");
            this.trackArtist.setText(track.getArtist() != null ? track.getArtist() : "Unknown Artist");
            this.trackDuration.setText(formatDuration(track.getDuration()));
            if (this.trackPosition != null) this.trackPosition.setText(String.valueOf(position + 1));

            boolean isCurrent = false;
            String trackPath = track.getPath();
            
            // Check if this adapter's playlist is the one currently playing
            boolean isCorrectPlaylist = (adapterPlaylistId != -1 && currentPlaylistId != -1 && adapterPlaylistId == currentPlaylistId);
            
            // Priority 1: Exact index if playlist matches and not filtered
            // Verify that the track at this index actually matches the current track ID to avoid stale highlights
            if (isCorrectPlaylist && !isFiltered() && currentTrackIndex != -1) {
                if (position == currentTrackIndex && (currentTrackId == -1 || track.getId() == currentTrackId)) {
                    isCurrent = true;
                }
            }
            
            // Priority 2: Database ID (Only if not already matched by index, and NOT in the same playlist to avoid duplicate highlights)
            // Or if in the same playlist but index is clearly wrong
            if (!isCurrent && currentTrackId != -1 && track.getId() == currentTrackId) {
                if (!isCorrectPlaylist || isFiltered() || currentTrackIndex == -1) {
                    isCurrent = true;
                }
            } 
            
            // Priority 3: Path (fallback)
            if (!isCurrent && trackPath != null && !trackPath.isEmpty() && currentTrackPath != null && !currentTrackPath.isEmpty()) {
                if (trackPath.equalsIgnoreCase(currentTrackPath)) {
                    // Same logic as ID: don't highlight if in same playlist and index didn't match
                    if (!isCorrectPlaylist || isFiltered()) {
                        isCurrent = true;
                    }
                }
            }
            
            if (isCurrent) {
                this.trackTitle.setTextColor(context.getColor(R.color.yellow_primary));
                this.trackArtist.setTextColor(context.getColor(R.color.yellow_primary));
                this.trackCard.setCardBackgroundColor(context.getColor(R.color.xoeris_glow_yellow));
            } else {
                this.trackTitle.setTextColor(context.getColor(R.color.musify_text_primary));
                this.trackArtist.setTextColor(context.getColor(R.color.musify_text_secondary));
                this.trackCard.setCardBackgroundColor(context.getColor(android.R.color.transparent));
            }
            
            String artPath = track.getAlbumArt();
            this.artworkExpected = artPath != null && !artPath.isEmpty();
            String tag = (artPath != null ? artPath : "default") + "_" + track.getId();
            if (!tag.equals(this.albumArt.getTag())) {
                this.albumArt.setTag(tag);
                Prism.with(context).load(artPath).apply(new PrismOptions().placeholder(R.drawable.ic_music_note, context).error(R.drawable.ic_music_note, context).preferRgb565().centerCrop()).override(200, 200).crossFade(false).into(this.albumArt);
            }
        }
    }

    private String formatDuration(long durationMs) {
        long seconds = durationMs / 1000;
        return String.format(Locale.getDefault(), "%d:%02d", seconds / 60, seconds % 60);
    }
}

