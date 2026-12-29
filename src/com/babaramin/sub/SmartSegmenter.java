package com.babaramin.sub;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Sentence-aware, Persian-grammar-aware phrase segmenter.
 * Keeps full natural sentences together on screen until completed (instead of chopping
 * every 1-3 words on brief mid-sentence breaths), keeps numbers+units ("48 ساعت") and
 * prepositions+nouns ("توی بازار") glued together, and holds each completed sentence
 * briefly so it stays easy to read before transitioning to the next sentence.
 */
public class SmartSegmenter {
    private static final Set<String> GLUE_WORDS = new HashSet<>(Arrays.asList(
            "به", "در", "از", "با", "برای", "توی", "تو", "رو", "را", "تا", "یا", "و",
            "این", "اون", "آن", "یه", "یک", "هم", "که", "خیلی", "فقط", "هر", "چه",
            "مدت", "لحاظ", "درباره", "بدون", "روی", "زیر", "مثل", "حتی", "همین", "الان",
            "من", "تو", "او", "ما", "شما", "اونا", "ایشون", "بیمار", "تخت"
    ));

    private static final Set<String> NUMBER_WORDS = new HashSet<>(Arrays.asList(
            "یک", "یه", "دو", "سه", "چهار", "پنج", "شش", "شیش", "هفت", "هشت", "نه", "ده",
            "بیست", "سی", "چهل", "پنجاه", "شصت", "هفتاد", "هشتاد", "نود", "صد", "هزار", "میلیون"
    ));

    private static boolean isNumericToken(String w) {
        if (w == null || w.isEmpty()) return false;
        String clean = w.replaceAll("[.,!?؟،:؛]", "");
        if (NUMBER_WORDS.contains(clean)) return true;
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            if ((c >= '0' && c <= '9') || (c >= '\u06F0' && c <= '\u06F9') || (c >= '\u0660' && c <= '\u0669')) {
                return true;
            }
        }
        return false;
    }

    private static boolean isGlueEnd(String w) {
        if (w == null || w.isEmpty()) return false;
        String clean = w.replaceAll("[.,!?؟،:؛]", "");
        return GLUE_WORDS.contains(clean) || isNumericToken(clean);
    }

    private static boolean endsHardSentence(String w) {
        return w != null && (w.endsWith(".") || w.endsWith("!") || w.endsWith("؟") || w.endsWith("?"));
    }

    private static boolean endsComma(String w) {
        return w != null && (w.endsWith("،") || w.endsWith(","));
    }

    public static List<SubtitleLine> segment(List<SubtitleLine.WordTiming> rawWords) {
        List<SubtitleLine> out = new ArrayList<>();
        if (rawWords == null || rawWords.isEmpty()) return out;

        // 1. Clean & monotonicize word timestamps
        List<SubtitleLine.WordTiming> words = new ArrayList<>(rawWords.size());
        for (int i = 0; i < rawWords.size(); i++) {
            SubtitleLine.WordTiming w = rawWords.get(i);
            double s = Math.max(0.0, w.start);
            double e = Math.max(s + 0.14, w.end);
            if (i + 1 < rawWords.size()) {
                double nextS = rawWords.get(i + 1).start;
                if (nextS > s + 0.08 && e > nextS) {
                    e = nextS;
                }
            }
            words.add(new SubtitleLine.WordTiming(w.word.trim(), s, e));
        }

        // 2. Group into full, natural sentences (keep sentence on screen until finished!)
        List<SubtitleLine.WordTiming> cur = new ArrayList<>();
        int curChars = 0;

        for (int i = 0; i < words.size(); i++) {
            SubtitleLine.WordTiming w = words.get(i);
            if (!cur.isEmpty()) {
                SubtitleLine.WordTiming prev = cur.get(cur.size() - 1);
                double pause = w.start - prev.end;
                double lineDur = prev.end - cur.get(0).start;

                // Only break on real sentence pauses (>= 0.72s), hard punctuation, or full 2-line length
                boolean hardPause = pause >= 0.72;
                boolean punctBreak = endsHardSentence(prev.word) && cur.size() >= 2;
                boolean commaBreak = endsComma(prev.word) && (cur.size() >= 5 || curChars >= 28);
                boolean softPauseAndComplete = pause >= 0.40 && (cur.size() >= 5 || curChars >= 28) && !isGlueEnd(prev.word);
                boolean reachedIdeal = (cur.size() >= 8 || curChars >= 42 || lineDur >= 4.2) && !isGlueEnd(prev.word);
                boolean hardCap = cur.size() >= 10 || curChars >= 54 || lineDur >= 5.5;

                if (hardPause || punctBreak || commaBreak || softPauseAndComplete || reachedIdeal || hardCap) {
                    out.add(buildLine(cur));
                    cur.clear();
                    curChars = 0;
                }
            }

            cur.add(w);
            curChars += w.word.length() + 1;
        }
        if (!cur.isEmpty()) {
            out.add(buildLine(cur));
        }

        // 3. Hold each completed sentence cleanly on screen (up to 0.45s) before clearing
        for (int i = 0; i < out.size(); i++) {
            SubtitleLine ln = out.get(i);
            double nextStart = (i + 1 < out.size()) ? out.get(i + 1).start : (ln.end + 0.60);
            double padEnd = Math.min(ln.end + 0.45, Math.max(ln.end, nextStart - 0.04));
            ln.end = padEnd;
        }
        return out;
    }

    private static SubtitleLine buildLine(List<SubtitleLine.WordTiming> group) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < group.size(); i++) {
            if (i > 0) sb.append(" ");
            sb.append(group.get(i).word);
        }
        double start = group.get(0).start;
        double end = group.get(group.size() - 1).end;
        return new SubtitleLine(sb.toString(), start, end, group);
    }
}
