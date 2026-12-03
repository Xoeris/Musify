package com.xoeris.android.app.musify.utils;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.Log;
import com.xoeris.android.app.musify.model.LyricLine;
import xime.media.Metadata;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AsyncLyricsParser: High-precision word-sync edition.
 */
public class AsyncLyricsParser {
    private static final String TAG = "AsyncLyricsParser";
    private static final Pattern TIME_PATTERN = Pattern.compile("\\[(\\d{1,2}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");
    private static final Pattern WORD_TIME_PATTERN = Pattern.compile("<(\\d{1,2}):(\\d{1,2})[.:](\\d{1,3})>");
    private static final Pattern SIMPLE_PATTERN = Pattern.compile("\\[(\\d{1,2}):(\\d{1,2})\\]");
    private static final ExecutorService ioExecutor = Executors.newCachedThreadPool();

    public static CompletableFuture<List<LyricLine>> parseLrcFileAsync(final File lrcFile) {
        return CompletableFuture.supplyAsync(() -> {
            List<LyricLine> lyrics = new ArrayList<>();
            if (!lrcFile.exists() || !lrcFile.canRead()) return lyrics;
            try (BufferedReader reader = new BufferedReader(new FileReader(lrcFile))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    List<LyricLine> parsedLines = parseFullLrcLine(line.trim());
                    if (parsedLines != null) addUnlessCredit(lyrics, parsedLines);
                }
                return finalizeLyrics(lyrics);
            } catch (IOException e) {
                Log.e(TAG, "Error reading lyrics file", e);
                return new ArrayList<>();
            }
        }, ioExecutor);
    }

    public static CompletableFuture<List<LyricLine>> parseLyricsStringAsync(final String lyricsContent) {
        return CompletableFuture.supplyAsync(() -> {
            List<LyricLine> lyrics = new ArrayList<>();
            if (lyricsContent == null || lyricsContent.trim().isEmpty()) return lyrics;

            String cleanContent = lyricsContent.replace("\uFEFF", "").trim();

            String[] lines = cleanContent.split("\\r?\\n");
            for (String line : lines) {
                List<LyricLine> parsedLines = parseFullLrcLine(line.trim());
                if (parsedLines != null) addUnlessCredit(lyrics, parsedLines);
            }

            if (lyrics.isEmpty() && !cleanContent.isEmpty()) {
                String[] textLines = cleanContent.split("\\r?\\n");
                for (String tl : textLines) {
                    String trimmed = tl.trim();
                    lyrics.add(new LyricLine(-1, -1, trimmed.isEmpty() ? "♪" : trimmed));
                }
            }

            return finalizeLyrics(lyrics);
        }, ioExecutor);
    }

    public static CompletableFuture<String> findInternalLyricsAsync(final Context context, final String trackPath) {
        return CompletableFuture.supplyAsync(() -> {
            if (trackPath == null || trackPath.isEmpty()) return null;
            try {
                Uri uri = null;
                if (trackPath.startsWith("content://")) {
                    uri = Uri.parse(trackPath);
                } else {
                    try (Cursor cursor = context.getContentResolver().query(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            new String[]{MediaStore.Audio.Media._ID},
                            MediaStore.Audio.Media.DATA + "=?",
                            new String[]{trackPath}, null)) {
                        if (cursor != null && cursor.moveToFirst()) {
                            long id = cursor.getLong(0);
                            uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
                        }
                    } catch (Exception ignored) {}

                    if (uri == null) uri = Uri.fromFile(new java.io.File(trackPath));
                }

                Metadata metadata = Metadata.fromUri(context, uri);
                if (metadata != null) return metadata.getLyrics();
            } catch (Exception e) { Log.e(TAG, "Error extracting metadata lyrics", e); }
            return null;
        }, ioExecutor);
    }

    public static CompletableFuture<File> findLyricsFileAsync(final String trackPath) {
        return CompletableFuture.supplyAsync(() -> {
            if (trackPath == null || trackPath.isEmpty()) return null;
            File trackFile = new File(trackPath);
            String baseName = trackFile.getName();
            int lastDot = baseName.lastIndexOf('.');
            if (lastDot > 0) baseName = baseName.substring(0, lastDot);
            
            File parentDir = trackFile.getParentFile();
            if (parentDir == null) return null;
            
            File lrcFile = new File(parentDir, baseName + ".lrc");
            if (lrcFile.exists() && lrcFile.canRead()) return lrcFile;
            
            File txtFile = new File(parentDir, baseName + ".txt");
            if (txtFile.exists() && txtFile.canRead()) return txtFile;
            
            return null;
        }, ioExecutor);
    }

    private static List<LyricLine> finalizeLyrics(List<LyricLine> lyrics) {
        if (lyrics.isEmpty()) return lyrics;
        
        // Ensure all lines have a valid start time for sorting
        for (int i = 0; i < lyrics.size(); i++) {
            if (lyrics.get(i).getStartTime() == -1) {
                lyrics.get(i).setStartTime((long) i * 5000);
            }
        }

        Collections.sort(lyrics, (l1, l2) -> Long.compare(l1.getStartTime(), l2.getStartTime()));
        
        for (int i = 0; i < lyrics.size(); i++) {
            LyricLine current = lyrics.get(i);
            long nextStartTime = (i < lyrics.size() - 1) ? lyrics.get(i + 1).getStartTime() : current.getStartTime() + 5000;
            current.setEndTime(nextStartTime);
            
            long duration = nextStartTime - current.getStartTime();
            if (duration > 0 && !current.getWords().isEmpty()) {
                boolean hasWordSync = false;
                for (LyricLine.Word w : current.getWords()) if (w.getStartTime() != -1) { hasWordSync = true; break; }

                if (!hasWordSync) {
                    int totalChars = 0;
                    for (LyricLine.Word w : current.getWords()) totalChars += w.getText().length();
                    if (totalChars > 0) {
                        long elapsed = 0;
                        // Estimated singing span, bounded so long gaps stay instrumental (same as XIME).
                        long span = Math.min(duration, Math.max(2000L, totalChars * 110L));
                        List<LyricLine.Word> estimatedWords = new ArrayList<>();
                        for (LyricLine.Word w : current.getWords()) {
                            long wordDuration = (span * w.getText().length()) / totalChars;
                            estimatedWords.add(new LyricLine.Word(w.getText(), current.getStartTime() + elapsed, wordDuration,
                                    w.getCharStart(), w.getCharEnd()));
                            elapsed += wordDuration;
                        }
                        current.setWords(estimatedWords);
                    }
                } else {
                    List<LyricLine.Word> words = current.getWords();
                    int charOffset = 0;
                    for (int j = 0; j < words.size(); j++) {
                        LyricLine.Word w = words.get(j);
                        long nextWordTime = (j < words.size() - 1) ? words.get(j + 1).getStartTime() : current.getEndTime();
                        
                        int start = current.getText().indexOf(w.getText(), charOffset);
                        if (start == -1) start = charOffset;
                        int end = start + w.getText().length();
                        
                        words.set(j, new LyricLine.Word(w.getText(), w.getStartTime(), nextWordTime - w.getStartTime(), start, end));
                        charOffset = end;
                    }
                }
            }
        }
        return lyrics;
    }

    /** Song credits such as "作词 : Name"; the same roles XIME's parser leaves out. */
    private static final Pattern CREDIT_PATTERN = Pattern.compile(
            "^\\s*(?:(?:lyrics(?: by)?|lyricist|music(?: by)?|composer|composed by|written by|writers?|producers?"
            + "|produced by|arranger|arranged by|mixed by|mastered by|mixing engineer|mastering engineer|recorded by"
            + "|vocals by|backing vocals|op|sp)"
            + "|[^:：]{0,11}?(?:词|詞|曲|制作|製作|监制|監製|混音|母带|母帶|录音|錄音|和声|和聲|吉他|贝斯|貝斯|键盘|鍵盤"
            + "|弦乐|弦樂|出品|发行|發行|版权|版權|企划|企劃|统筹|統籌|配唱)[^:：]{0,6}?)\\s*[:：]",
            Pattern.CASE_INSENSITIVE);

    private static void addUnlessCredit(List<LyricLine> lyrics, List<LyricLine> parsed) {
        for (LyricLine line : parsed) {
            if (!CREDIT_PATTERN.matcher(line.getText()).find()) lyrics.add(line);
        }
    }

    private static List<LyricLine> parseFullLrcLine(String line) {
        if (line.isEmpty()) {
            List<LyricLine> results = new ArrayList<>();
            results.add(new LyricLine(-1, -1, "♪"));
            return results;
        }
        
        if (line.startsWith("[ar:") || line.startsWith("[ti:") || line.startsWith("[al:") || line.startsWith("[by:") || line.startsWith("[offset:")) return null;

        List<LyricLine> results = new ArrayList<>();
        Matcher matcher = TIME_PATTERN.matcher(line);
        int lastIndex = 0;
        List<Long> times = new ArrayList<>();

        while (matcher.find()) {
            times.add(parseTimestamp(matcher.group(1), matcher.group(2), matcher.group(3)));
            lastIndex = matcher.end();
        }

        if (!times.isEmpty()) {
            String content = line.substring(lastIndex).trim();
            for (long t : times) results.add(createLyricLineWithTokens(t, content));
            return results;
        }

        Matcher m2 = SIMPLE_PATTERN.matcher(line);
        if (m2.matches()) {
            try {
                long timeMs = (Long.parseLong(m2.group(1)) * 60 + Long.parseLong(m2.group(2))) * 1000;
                results.add(new LyricLine(timeMs, timeMs + 1000, line.substring(m2.end()).trim()));
                return results;
            } catch (Exception ignored) {}
        }
        return null;
    }

    private static LyricLine createLyricLineWithTokens(long lineTime, String content) {
        if (content == null || content.trim().isEmpty()) {
            return new LyricLine(lineTime, lineTime + 1000, "♪");
        }

        LyricLine lyricLine = new LyricLine(lineTime, lineTime + 1000, "");
        List<LyricLine.Word> words = new ArrayList<>();
        StringBuilder fullText = new StringBuilder();
        
        Matcher matcher = WORD_TIME_PATTERN.matcher(content);
        int lastIndex = 0;
        long lastWTime = lineTime;
        int charOffset = 0;

        while (matcher.find()) {
            String seg = content.substring(lastIndex, matcher.start());
            if (!seg.isEmpty()) {
                words.add(new LyricLine.Word(seg, lastWTime, 0, charOffset, charOffset + seg.length()));
                fullText.append(seg);
                charOffset += seg.length();
            }
            lastWTime = parseTimestamp(matcher.group(1), matcher.group(2), matcher.group(3));
            lastIndex = matcher.end();
        }
        
        String lastSeg = content.substring(lastIndex);
        if (!lastSeg.isEmpty()) {
            words.add(new LyricLine.Word(lastSeg, lastWTime, 0, charOffset, charOffset + lastSeg.length()));
            fullText.append(lastSeg);
        }

        // No word times: split into words, and finalizeLyrics estimates each one.
        if (lastIndex == 0 || words.isEmpty()) {
            String clean = content.replaceAll("<[^>]*>", "").trim();
            words.clear();
            Matcher part = Pattern.compile("\\S+").matcher(clean);
            while (part.find()) {
                words.add(new LyricLine.Word(part.group(), -1, 0, part.start(), part.end()));
            }
            lyricLine.setText(clean);
        } else {
            lyricLine.setText(fullText.toString());
        }
        
        lyricLine.setWords(words);
        return lyricLine;
    }

    private static long parseTimestamp(String minStr, String secStr, String msStr) {
        long min = Long.parseLong(minStr);
        long sec = Long.parseLong(secStr);
        long ms = 0;
        if (msStr != null) {
            ms = Long.parseLong(msStr);
            if (msStr.length() == 1) ms *= 100;
            else if (msStr.length() == 2) ms *= 10;
        }
        return (min * 60 * 1000) + (sec * 1000) + ms;
    }

    public static int findActiveLyricIndex(List<LyricLine> lyrics, long currentTime) {
        if (lyrics == null || lyrics.isEmpty()) return -1;
        int low = 0, high = lyrics.size() - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (lyrics.get(mid).getStartTime() < currentTime) low = mid + 1;
            else if (lyrics.get(mid).getStartTime() > currentTime) high = mid - 1;
            else return mid;
        }
        return low - 1;
    }

    public static void shutdown() { if (ioExecutor != null && !ioExecutor.isShutdown()) ioExecutor.shutdown(); }
}

