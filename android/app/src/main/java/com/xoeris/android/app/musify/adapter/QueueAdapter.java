package com.xoeris.android.app.musify.adapter;

import android.view.MotionEvent;
import android.view.View;
import androidx.annotation.NonNull;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import xime.media.entity.TrackEntity;
import xime.media.Metadata;
import xime.media.ui.MediaOrbitAdapter;

/* QueueAdapter restoration. */
public class QueueAdapter extends MediaOrbitAdapter {
    private OnQueueItemClickListener queueListener;
    private List<TrackEntity> trackEntities = new ArrayList<>();

    public interface OnQueueItemClickListener {
        void onTrackClick(TrackEntity track, int position);
        void onTrackMoreClick(TrackEntity track, int position, View view);
        void onTrackMove(int fromPosition, int toPosition);
        void onTrackRemove(TrackEntity track, int position);
        default void onStartDrag(MediaOrbitAdapter.ViewHolder holder) {}
    }

    public QueueAdapter(OnQueueItemClickListener listener) {
        super(null);
        this.queueListener = listener;
        setListener(new MediaOrbitAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(Metadata metadata, int position) {
                if (queueListener != null && position >= 0 && position < trackEntities.size()) {
                    queueListener.onTrackClick(trackEntities.get(position), position);
                }
            }

            @Override
            public void onItemMoreClick(Metadata metadata, View view) {
                int position = getItems().indexOf(metadata);
                if (queueListener != null && position >= 0 && position < trackEntities.size()) {
                    queueListener.onTrackMoreClick(trackEntities.get(position), position, view);
                }
            }
        });
    }

    @Override
    public void onBindViewHolder(@NonNull MediaOrbitAdapter.ViewHolder vh, int position) {
        super.onBindViewHolder(vh, position);
        if (vh.dragHandle != null) {
            vh.dragHandle.setVisibility(View.VISIBLE);
            vh.dragHandle.setOnTouchListener((v, event) -> {
                if (event.getAction() == MotionEvent.ACTION_DOWN && queueListener != null) {
                    queueListener.onStartDrag(vh);
                }
                if (event.getAction() == MotionEvent.ACTION_UP) {
                    v.performClick();
                }
                return false;
            });
        }
    }

    public void setQueueTracks(List<TrackEntity> tracks) {
        this.trackEntities = tracks != null ? new ArrayList<>(tracks) : new ArrayList<>();
        List<Metadata> metadataList = this.trackEntities.stream()
                .map(this::convertToMetadata)
                .collect(Collectors.toList());
        setItems(metadataList);
    }

    public void setCurrentTrack(TrackEntity track) {
        if (track != null) {
            String id = track.getPath() != null ? track.getPath() : track.getTitle();
            setPlayingId(id);
        } else {
            setPlayingId(null);
        }
    }

    public List<TrackEntity> getQueueTracks() {
        return trackEntities;
    }

    public void removeItem(int position) {
        if (position >= 0 && position < trackEntities.size()) {
            TrackEntity track = trackEntities.remove(position);
            List<Metadata> currentItems = new ArrayList<>(getItems());
            currentItems.remove(position);
            setItems(currentItems);
            if (queueListener != null) {
                queueListener.onTrackRemove(track, position);
            }
        }
    }

    public void moveItem(int fromPosition, int toPosition) {
        if (fromPosition >= 0 && fromPosition < trackEntities.size() &&
            toPosition >= 0 && toPosition < trackEntities.size()) {
            TrackEntity track = trackEntities.remove(fromPosition);
            trackEntities.add(toPosition, track);
            
            List<Metadata> currentItems = new ArrayList<>(getItems());
            Metadata metadata = currentItems.remove(fromPosition);
            currentItems.add(toPosition, metadata);
            setItems(currentItems);
            
            if (queueListener != null) {
                queueListener.onTrackMove(fromPosition, toPosition);
            }
        }
    }

    public void setOnQueueItemClickListener(OnQueueItemClickListener listener) {
        this.queueListener = listener;
    }

    private Metadata convertToMetadata(TrackEntity track) {
        return new Metadata.Builder()
                .setTitle(track.getTitle())
                .setArtist(track.getArtist())
                .setAlbumName(track.getAlbum())
                .setDurationMs(track.getDuration())
                .setPath(track.getPath())
                .setCoverImage(track.getAlbumArt())
                .build();
    }
}

