package com.babaramin.sub;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SubtitleLine {
    public static class WordTiming {
        public String word;
        public double start;
        public double end;
        public WordTiming(String word, double start, double end) {
            this.word = word;
            this.start = start;
            this.end = end;
        }
    }

    public String text;
    public double start;
    public double end;
    public List<WordTiming> words = new ArrayList<>();

    public SubtitleLine(String text, double start, double end) {
        this.text = text;
        this.start = start;
        this.end = end;
    }

    public SubtitleLine(String text, double start, double end, List<WordTiming> words) {
        this.text = text;
        this.start = start;
        this.end = end;
        if (words != null) this.words.addAll(words);
    }

    public void rebuildEstimatedWords() {
        words.clear();
        if (text == null || text.trim().isEmpty()) return;
        String[] parts = text.trim().split("\\s+");
        double span = Math.max(0.2, end - start);
        double step = span / parts.length;
        for (int i = 0; i < parts.length; i++) {
            words.add(new WordTiming(parts[i], start + i * step, start + (i + 1) * step));
        }
    }

    public static String fmtSrt(double sec) {
        long ms = Math.max(0, Math.round(sec * 1000.0));
        long h = ms / 3600000; ms %= 3600000;
        long m = ms / 60000; ms %= 60000;
        long s = ms / 1000; ms %= 1000;
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, ms);
    }

    public static String fmtShort(double sec) {
        int total = Math.max(0, (int) Math.floor(sec));
        int m = total / 60;
        int s = total % 60;
        return String.format(Locale.US, "%02d:%02d", m, s);
    }
}
