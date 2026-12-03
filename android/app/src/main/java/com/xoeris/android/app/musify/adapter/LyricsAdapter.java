package com.xoeris.android.app.musify.adapter;

import android.content.Context;
import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import xime.ui.view.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.model.LyricLine;
import java.util.ArrayList;
import java.util.List;

/**
 * LyricsAdapter: Optimized Word-by-Word synchronization.
 * Fixed: Precision token mapping for stable highlighting.
 */
public class LyricsAdapter extends RecyclerView.Adapter<LyricsAdapter.ViewHolder> {
    private List<LyricLine> lyrics = new ArrayList<>();
    private int highlightedPosition = -1;
    private long currentTime = 0;
    private OnLyricClickListener listener;
    
    private final int activeColor = 0xFFFFFFFF;
    private final int inactiveColor = 0x40FFFFFF;
    private Typeface montserratBold;

    public interface OnLyricClickListener {
        void onLyricClick(LyricLine l, int p);
        default void onLyricWordClick(LyricLine l, int p, long seekTimeMs) {
            onLyricClick(l, p);
        }
    }

    public LyricsAdapter(Context context) {
        if (context != null) {
            try {
                this.montserratBold = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.montserrat_bold);
            } catch (Exception ignored) {}
        }
    }

    public void setOnLyricClickListener(OnLyricClickListener listener) {
        this.listener = listener;
    }

    public void setLyrics(List<LyricLine> lyrics) {
        this.lyrics = lyrics != null ? lyrics : new ArrayList<>();
        notifyDataSetChanged();
    }

    public void setHighlightedPosition(int position) {
        if (this.highlightedPosition == position) return;
        int old = this.highlightedPosition;
        this.highlightedPosition = position;
        notifyItemChanged(old);
        notifyItemChanged(highlightedPosition);
    }
    
    public void setCurrentTime(long time) {
        this.currentTime = time;
        if (highlightedPosition != -1) {
            notifyItemChanged(highlightedPosition, "PAYLOAD_WORD_UPDATE");
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ViewHolder holder = new ViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_lyric_line, parent, false));
        if (holder.lyricText != null) {
            holder.lyricText.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
            holder.lyricText.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            if (montserratBold != null) {
                holder.lyricText.setTypeface(montserratBold);
            }
        }
        return holder;
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        onBindViewHolder(holder, position, new ArrayList<>());
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position, @NonNull List<Object> payloads) {
        LyricLine line = lyrics.get(position);
        
        if (payloads.contains("PAYLOAD_WORD_UPDATE")) {
            updateWordHighlighting(holder, line);
            return;
        }

        holder.lyricText.setSingleLine(false);
        holder.lyricText.setEllipsize(null);
        holder.lyricText.setText(line.getText());
        holder.lyricText.setAlpha(position == highlightedPosition ? 1.0f : 0.5f);
        
        if (position == highlightedPosition) {
            updateWordHighlighting(holder, line);
        } else {
            holder.lyricText.setTextColor(inactiveColor);
        }

        View.OnClickListener clickHandler = v -> {
            if (listener == null) return;
            long targetTime = line.getStartTime();
            List<LyricLine.Word> words = line.getWords();
            if (words != null && !words.isEmpty() && v == holder.lyricText) {
                // If user tapped a specific word, find its character offset
                android.text.Layout layout = holder.lyricText.getLayout();
                if (layout != null) {
                    float x = holder.lastTouchX - holder.lyricText.getTotalPaddingLeft() + holder.lyricText.getScrollX();
                    float y = holder.lastTouchY - holder.lyricText.getTotalPaddingTop() + holder.lyricText.getScrollY();
                    int lineNum = layout.getLineForVertical((int) y);
                    int offset = layout.getOffsetForHorizontal(lineNum, x);
                    for (LyricLine.Word w : words) {
                        if (offset >= w.getCharStart() && offset <= w.getCharEnd() && w.getStartTime() >= 0) {
                            targetTime = w.getStartTime();
                            break;
                        }
                    }
                }
            }
            listener.onLyricWordClick(line, position, targetTime);
        };

        holder.lyricText.setOnTouchListener((v, event) -> {
            if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                holder.lastTouchX = event.getX();
                holder.lastTouchY = event.getY();
            }
            return false; // let OnClickListener process the click
        });

        holder.lyricText.setOnClickListener(clickHandler);
        holder.itemView.setOnClickListener(clickHandler);
    }

    private void updateWordHighlighting(ViewHolder holder, LyricLine line) {
        List<LyricLine.Word> words = line.getWords();
        if (words == null || words.isEmpty()) {
            if (currentTime >= line.getStartTime()) {
                holder.lyricText.setTextColor(activeColor);
                holder.lyricText.setAlpha(1.0f);
            } else {
                holder.lyricText.setTextColor(inactiveColor);
                holder.lyricText.setAlpha(0.5f);
            }
            holder.lyricText.setText(line.getText());
            return;
        }

        SpannableString spannable = new SpannableString(line.getText());
        int len = spannable.length();
        int activeEnd = 0;
        int activeWordIndex = -1;

        // Iterate words and find the current "singing" word
        for (int i = 0; i < words.size(); i++) {
            LyricLine.Word word = words.get(i);
            if (currentTime >= word.getStartTime()) {
                activeEnd = word.getCharEnd();
                activeWordIndex = i;
            } else {
                break;
            }
        }

        // 1. Dim the whole line first
        spannable.setSpan(new ForegroundColorSpan(inactiveColor), 0, len, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);

        // 2. Highlight past words in full white
        int pastEnd = 0;
        if (activeWordIndex != -1) {
            pastEnd = words.get(activeWordIndex).getCharStart();
        } else if (currentTime >= line.getEndTime()) {
            pastEnd = len;
        }
        
        if (pastEnd > 0) {
            spannable.setSpan(new ForegroundColorSpan(activeColor), 0, Math.min(pastEnd, len), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        // 3. Highlight the CURRENT active word in Cyan/Primary color
        if (activeWordIndex != -1) {
            LyricLine.Word currentWord = words.get(activeWordIndex);
            int start = Math.max(0, Math.min(currentWord.getCharStart(), len));
            int end = Math.max(0, Math.min(currentWord.getCharEnd(), len));
            if (start < end) {
                // Use a distinctive color for the active word (e.g. Cyan: 0xFF00FFFF)
                spannable.setSpan(new ForegroundColorSpan(0xFF00FFFF), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                spannable.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }

        holder.lyricText.setText(spannable, TextView.BufferType.SPANNABLE);
        holder.lyricText.setAlpha(1.0f);
    }

    @Override
    public int getItemCount() { return lyrics.size(); }

    public int getHighlightedPosition() { return highlightedPosition; }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        xime.ui.view.TextView lyricText;
        float lastTouchX = 0;
        float lastTouchY = 0;
        ViewHolder(View itemView) {
            super(itemView);
            lyricText = itemView.findViewById(R.id.tv_lyric_text);
        }
    }
}

