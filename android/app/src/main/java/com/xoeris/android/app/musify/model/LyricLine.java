package com.xoeris.android.app.musify.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Enhanced LyricLine model with Word-level synchronization support.
 */
public class LyricLine {
    private long startTime;
    private long endTime;
    private String text;
    private boolean isHighlighted;
    private List<Word> words = new ArrayList<>();

    public static class Word {
        private String text;
        private long startTime;
        private long duration;
        private int charStart;
        private int charEnd;

        public Word(String text, long startTime, long duration, int charStart, int charEnd) {
            this.text = text;
            this.startTime = startTime;
            this.duration = duration;
            this.charStart = charStart;
            this.charEnd = charEnd;
        }

        public String getText() { return text; }
        public long getStartTime() { return startTime; }
        public long getDuration() { return duration; }
        public int getCharStart() { return charStart; }
        public int getCharEnd() { return charEnd; }
        
        public boolean isActiveAt(long currentTime) {
            return currentTime >= startTime && (duration == -1 || currentTime < startTime + duration);
        }
    }

    public LyricLine() {
        this(0, 0, "");
    }

    public LyricLine(long startTime, long endTime, String text) {
        this.startTime = startTime;
        this.endTime = endTime;
        this.text = text;
        this.isHighlighted = false;
    }

    public long getStartTime() { return startTime; }
    public void setStartTime(long startTime) { this.startTime = startTime; }

    public long getEndTime() { return endTime; }
    public void setEndTime(long endTime) { this.endTime = endTime; }

    public String getText() { return text; }
    public void setText(String text) { this.text = text; }

    public boolean isHighlighted() { return isHighlighted; }
    public void setHighlighted(boolean highlighted) { isHighlighted = highlighted; }

    public List<Word> getWords() { return words; }
    public void setWords(List<Word> words) { this.words = words; }

    public boolean isActiveAt(long currentTime) {
        return currentTime >= this.startTime && currentTime <= this.endTime;
    }
    
    public int getWordIndexAt(long currentTime) {
        if (words == null || words.isEmpty()) return -1;
        for (int i = 0; i < words.size(); i++) {
            if (words.get(i).isActiveAt(currentTime)) return i;
        }
        // Fallback for real-time smoothness
        if (currentTime >= startTime) {
            for (int i = words.size() - 1; i >= 0; i--) {
                if (currentTime >= words.get(i).getStartTime()) return i;
            }
        }
        return -1;
    }

    @Override
    public String toString() {
        return "LyricLine{startTime=" + startTime + ", endTime=" + endTime + ", text='" + text + "', words=" + words.size() + "}";
    }
}

