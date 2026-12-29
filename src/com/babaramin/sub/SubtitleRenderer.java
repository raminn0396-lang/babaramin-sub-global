package com.babaramin.sub;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import java.util.ArrayList;
import java.util.List;

/**
 * Unified CapCut-grade Persian RTL Subtitle Renderer (22 presets).
 * Shared identically by SubtitleOverlayView (live preview) and VideoExporter (GPU MP4 export)
 * for 100% pixel-accurate WYSIWYG!
 */
public class SubtitleRenderer {
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wmPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private static SubtitleLine findActive(List<SubtitleLine> lines, double t) {
        if (lines == null) return null;
        for (SubtitleLine l : lines) {
            if (t >= l.start - 0.03 && t <= l.end) return l;
        }
        return null;
    }

    public String computeStateKey(List<SubtitleLine> lines, StyleConfig style, double t) {
        SubtitleLine l = findActive(lines, t);
        if (l == null) return "NONE|" + style.watermark;

        int activeIdx = getActiveWordIndex(l, t);
        double wordStart = (activeIdx >= 0 && activeIdx < l.words.size()) ? l.words.get(activeIdx).start : l.start;
        double localWord = Math.max(0.0, t - wordStart);
        double localLine = Math.max(0.0, t - l.start);

        int animBucket = 99;
        if (style.preset == StyleConfig.CaptionPreset.TYPEWRITER) {
            animBucket = (int) Math.floor(localLine * 24.0);
        } else if (localWord < 0.20) {
            animBucket = (int) Math.floor(localWord * 30.0);
        } else if (localLine < 0.24 && style.preset == StyleConfig.CaptionPreset.SLIDE_SOFT) {
            animBucket = (int) Math.floor(localLine * 30.0);
        }

        return l.start + "|" + l.text + "|" + activeIdx + "|" + animBucket + "|"
                + style.preset.ordinal() + "|" + style.font.ordinal() + "|"
                + style.syncWordReveal + "|" + style.watermark;
    }

    private int getActiveWordIndex(SubtitleLine l, double t) {
        if (l.words == null || l.words.isEmpty()) return -1;
        int active = -1;
        for (int i = 0; i < l.words.size(); i++) {
            if (t >= l.words.get(i).start - 0.03) {
                active = i;
            }
        }
        return active;
    }

    public void draw(Canvas c, int w, int h, List<SubtitleLine> lines, StyleConfig style, Typeface tf, double t, boolean previewSampleIfEmpty) {
        if (w <= 0 || h <= 0) return;

        // Watermark (free tier)
        if (style.watermark) {
            wmPaint.reset();
            wmPaint.setAntiAlias(true);
            wmPaint.setTypeface(tf);
            wmPaint.setTextSize(h * 0.021f);
            wmPaint.setColor(Color.argb(170, 255, 255, 255));
            wmPaint.setTextAlign(Paint.Align.LEFT);
            wmPaint.setShadowLayer(4f, 0f, 2f, Color.BLACK);
            c.drawText("زیرنویس بابا رامین", w * 0.04f, h * 0.052f, wmPaint);
        }

        SubtitleLine active = findActive(lines, t);
        if (active == null && previewSampleIfEmpty) {
            if (lines != null && !lines.isEmpty()) {
                active = lines.get(0);
                t = active.end - 0.05; // Show complete phrase with last/middle word highlighted in static preview
            } else {
                active = makeDemoLine();
                t = 1.25;
            }
        }
        if (active == null || active.text == null || active.text.trim().isEmpty()) return;

        if (active.words == null || active.words.isEmpty()) {
            active.rebuildEstimatedWords();
        }

        int activeIdx = getActiveWordIndex(active, t);
        if (activeIdx < 0) {
            if (style.syncWordReveal) return; // Don't show before first word starts!
            activeIdx = 0;
        }

        // Determine visible words based on preset & syncWordReveal
        List<SubtitleLine.WordTiming> visible = new ArrayList<>();
        int highlightedLocalIdx = -1;

        if (style.preset == StyleConfig.CaptionPreset.SINGLE_WORD_BOOM) {
            visible.add(active.words.get(activeIdx));
            highlightedLocalIdx = 0;
        } else if (style.syncWordReveal && style.preset != StyleConfig.CaptionPreset.TYPEWRITER) {
            for (int i = 0; i <= activeIdx && i < active.words.size(); i++) {
                visible.add(active.words.get(i));
            }
            highlightedLocalIdx = visible.size() - 1;
        } else {
            visible.addAll(active.words);
            highlightedLocalIdx = activeIdx;
        }

        if (visible.isEmpty()) return;

        // Base font size scaled to canvas height
        float basePx = h * (style.textSizeSp / 400f);
        if (style.preset == StyleConfig.CaptionPreset.SINGLE_WORD_BOOM) {
            basePx *= 1.32f;
        }

        fillPaint.reset();
        fillPaint.setAntiAlias(true);
        fillPaint.setTypeface(tf);
        fillPaint.setTextSize(basePx);
        fillPaint.setTextAlign(Paint.Align.CENTER);

        strokePaint.reset();
        strokePaint.setAntiAlias(true);
        strokePaint.setTypeface(tf);
        strokePaint.setTextSize(basePx);
        strokePaint.setTextAlign(Paint.Align.CENTER);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);

        // Compute entry animation transform
        double wordStart = active.words.get(Math.min(activeIdx, active.words.size() - 1)).start;
        float localWord = (float) Math.max(0.0, t - wordStart);
        float localLine = (float) Math.max(0.0, t - active.start);

        float scale = 1.0f;
        float offsetY = 0.0f;
        float alpha = 1.0f;

        if (style.preset == StyleConfig.CaptionPreset.SINGLE_WORD_BOOM) {
            if (localWord < 0.14f) {
                float p = localWord / 0.14f;
                scale = 0.72f + 0.34f * easeOutBack(p);
                alpha = Math.min(1f, p * 1.8f);
            }
        } else if (style.preset == StyleConfig.CaptionPreset.SLIDE_SOFT) {
            if (localLine < 0.22f) {
                float p = localLine / 0.22f;
                float ease = 1f - (1f - p) * (1f - p);
                offsetY = (1f - ease) * (h * 0.032f);
                alpha = ease;
            }
        } else if (style.preset == StyleConfig.CaptionPreset.HORMOZI_PILL
                || style.preset == StyleConfig.CaptionPreset.RED_BADGE
                || style.preset == StyleConfig.CaptionPreset.WORD_GOLD
                || style.preset == StyleConfig.CaptionPreset.CYBER_PURPLE) {
            if (style.syncWordReveal) {
                if (localWord < 0.12f) {
                    float p = localWord / 0.12f;
                    scale = 0.93f + 0.07f * easeOutBack(p);
                }
            } else if (localLine < 0.14f) {
                float p = localLine / 0.14f;
                alpha = Math.min(1f, p * 1.4f);
                scale = 0.96f + 0.04f * easeOutBack(p);
            }
        }

        // Special case: TYPEWRITER preset
        if (style.preset == StyleConfig.CaptionPreset.TYPEWRITER) {
            drawTypewriter(c, w, h, active, style, localLine);
            return;
        }

        // Wrap visible words into 1-2 clean RTL rows
        List<List<Integer>> rows = wrapWordIndices(visible, w * 0.84f);
        float lineHeight = basePx * 1.38f;
        float cx = w / 2f;
        float baseCy = h * style.verticalPos + offsetY;
        float startY = baseCy - (rows.size() - 1) * lineHeight;

        c.save();
        c.scale(scale, scale, cx, baseCy);

        int aInt = Math.round(alpha * 255);
        float spaceW = fillPaint.measureText(" ");

        // Measure max row width for full-line container presets
        float maxRowW = 0f;
        for (List<Integer> row : rows) {
            maxRowW = Math.max(maxRowW, measureRowWidth(visible, row, spaceW));
        }

        // Draw full-line container backgrounds if preset uses one
        drawContainerIfNeeded(c, w, h, style, cx, startY, baseCy, lineHeight, maxRowW, rows.size(), aInt);

        // Draw each row word-by-word RTL
        for (int ri = 0; ri < rows.size(); ri++) {
            List<Integer> row = rows.get(ri);
            float y = startY + ri * lineHeight;
            float rowW = measureRowWidth(visible, row, spaceW);
            float curRight = cx + rowW / 2f;

            for (int k = 0; k < row.size(); k++) {
                int wi = row.get(k);
                String word = visible.get(wi).word;
                float ww = fillPaint.measureText(word);
                float wordCx = curRight - ww / 2f;
                boolean isActiveWord = (wi == highlightedLocalIdx);

                drawStyledWord(c, w, h, word, wordCx, y, ww, basePx, isActiveWord, style, aInt);
                curRight -= (ww + spaceW);
            }
        }

        c.restore();
    }

    private void drawContainerIfNeeded(Canvas c, int w, int h, StyleConfig style,
                                       float cx, float startY, float baseCy, float lineH,
                                       float maxRowW, int rowCount, int aInt) {
        float padX = w * 0.042f;
        float padY = h * 0.015f;
        float topY = startY - fillPaint.getTextSize() * 0.92f - padY;
        float botY = baseCy + padY * 1.35f;
        RectF rect = new RectF(cx - maxRowW / 2f - padX, topY, cx + maxRowW / 2f + padX, botY);

        boxPaint.reset();
        boxPaint.setAntiAlias(true);

        switch (style.preset) {
            case DARK_GLASS:
                boxPaint.setColor(Color.argb(Math.round(aInt * 0.76f), 11, 15, 25));
                c.drawRoundRect(rect, 26f, 26f, boxPaint);
                boxPaint.setStyle(Paint.Style.STROKE);
                boxPaint.setStrokeWidth(2.5f);
                boxPaint.setColor(Color.argb(Math.round(aInt * 0.35f), 255, 255, 255));
                c.drawRoundRect(rect, 26f, 26f, boxPaint);
                break;
            case WHITE_PILL:
                boxPaint.setColor(Color.argb(Math.round(aInt * 0.94f), 250, 250, 252));
                c.drawRoundRect(rect, 28f, 28f, boxPaint);
                break;
            case YELLOW_BOMB:
                boxPaint.setColor(Color.argb(aInt, 250, 204, 21));
                c.drawRoundRect(rect, 22f, 22f, boxPaint);
                break;
            case CINEMA_BAR:
                boxPaint.setColor(Color.argb(Math.round(aInt * 0.58f), 0, 0, 0));
                c.drawRect(0, topY, w, botY, boxPaint);
                break;
            case BREAKING_NEWS:
                boxPaint.setColor(Color.argb(Math.round(aInt * 0.90f), 15, 23, 42));
                c.drawRoundRect(rect, 14f, 14f, boxPaint);
                accentPaint.reset();
                accentPaint.setAntiAlias(true);
                accentPaint.setColor(Color.argb(aInt, 220, 38, 38));
                c.drawRoundRect(new RectF(rect.right - 12f, rect.top, rect.right, rect.bottom), 6f, 6f, accentPaint);
                break;
            default:
                break;
        }
    }

    private void drawStyledWord(Canvas c, int w, int h, String word, float cx, float y,
                                float ww, float px, boolean isActive, StyleConfig style, int aInt) {
        fillPaint.setShader(null);
        fillPaint.clearShadowLayer();

        int baseTextColor = style.useCustomColor ? style.customTextColor : Color.WHITE;
        int wordColor = baseTextColor;
        boolean drawStroke = true;
        float strokeW = Math.max(3.5f, px * 0.13f);
        int strokeCol = Color.BLACK;

        switch (style.preset) {
            case WORD_GOLD:
                wordColor = isActive ? Color.parseColor("#F5C428") : baseTextColor;
                fillPaint.setShadowLayer(10f, 0f, 4f, Color.argb(220, 0, 0, 0));
                break;

            case HORMOZI_PILL:
                if (isActive) {
                    boxPaint.reset();
                    boxPaint.setAntiAlias(true);
                    boxPaint.setColor(Color.argb(aInt, 250, 204, 21));
                    RectF r = new RectF(cx - ww / 2f - 14f, y - px * 0.92f, cx + ww / 2f + 14f, y + px * 0.28f);
                    c.drawRoundRect(r, 16f, 16f, boxPaint);
                    wordColor = Color.parseColor("#0B1117");
                    drawStroke = false;
                } else {
                    wordColor = baseTextColor;
                }
                break;

            case RED_BADGE:
                if (isActive) {
                    boxPaint.reset();
                    boxPaint.setAntiAlias(true);
                    boxPaint.setColor(Color.argb(aInt, 239, 68, 68));
                    RectF r = new RectF(cx - ww / 2f - 14f, y - px * 0.92f, cx + ww / 2f + 14f, y + px * 0.28f);
                    c.drawRoundRect(r, 16f, 16f, boxPaint);
                    wordColor = Color.WHITE;
                    drawStroke = false;
                } else {
                    wordColor = baseTextColor;
                }
                break;

            case MARKER_SWIPE:
                if (isActive) {
                    boxPaint.reset();
                    boxPaint.setAntiAlias(true);
                    boxPaint.setColor(Color.argb(Math.round(aInt * 0.85f), 251, 191, 36));
                    RectF r = new RectF(cx - ww / 2f - 10f, y - px * 0.42f, cx + ww / 2f + 10f, y + px * 0.22f);
                    c.drawRoundRect(r, 8f, 8f, boxPaint);
                    wordColor = Color.parseColor("#0F172A");
                    drawStroke = false;
                } else {
                    wordColor = baseTextColor;
                }
                break;

            case SINGLE_WORD_BOOM:
                wordColor = style.useCustomColor ? style.customTextColor : Color.parseColor("#FACC15");
                strokeW = Math.max(6f, px * 0.19f);
                fillPaint.setShadowLayer(14f, 0f, 6f, Color.argb(230, 0, 0, 0));
                break;

            case PROG_CLEAN_WHITE:
            case MINIMAL_LUX:
                wordColor = baseTextColor;
                drawStroke = false;
                fillPaint.setShadowLayer(12f, 0f, 4f, Color.argb(235, 0, 0, 0));
                break;

            case NEON_LIME:
                wordColor = isActive ? Color.parseColor("#A3E635") : baseTextColor;
                if (isActive) fillPaint.setShadowLayer(18f, 0f, 0f, Color.parseColor("#84CC16"));
                else fillPaint.setShadowLayer(8f, 0f, 3f, Color.BLACK);
                break;

            case CYAN_ELECTRIC:
                wordColor = isActive ? Color.parseColor("#38BDF8") : baseTextColor;
                if (isActive) fillPaint.setShadowLayer(18f, 0f, 0f, Color.parseColor("#0EA5E9"));
                else fillPaint.setShadowLayer(8f, 0f, 3f, Color.BLACK);
                break;

            case CYBER_PURPLE:
                wordColor = isActive ? Color.parseColor("#E879F9") : Color.WHITE;
                fillPaint.setShadowLayer(20f, 0f, 0f, Color.parseColor("#A855F7"));
                strokeCol = Color.parseColor("#3B0764");
                break;

            case HORMOZI_YELLOW:
                wordColor = Color.parseColor("#FDE047");
                strokeW = Math.max(6f, px * 0.20f);
                fillPaint.setShadowLayer(12f, 0f, 6f, Color.BLACK);
                break;

            case SUNSET_GRADIENT:
                fillPaint.setShader(new LinearGradient(cx - ww / 2f, y - px, cx + ww / 2f, y,
                        Color.parseColor("#FDE047"), Color.parseColor("#FB7185"), Shader.TileMode.CLAMP));
                strokeW = Math.max(5f, px * 0.16f);
                break;

            case ICE_GRADIENT:
                fillPaint.setShader(new LinearGradient(cx, y - px, cx, y,
                        Color.WHITE, Color.parseColor("#38BDF8"), Shader.TileMode.CLAMP));
                strokeW = Math.max(5f, px * 0.16f);
                break;

            case DARK_GLASS:
                wordColor = isActive ? Color.parseColor("#F5C428") : Color.WHITE;
                drawStroke = false;
                break;

            case WHITE_PILL:
                wordColor = isActive ? Color.parseColor("#0284C7") : Color.parseColor("#0F172A");
                drawStroke = false;
                break;

            case YELLOW_BOMB:
                wordColor = Color.parseColor("#0B1117");
                drawStroke = false;
                break;

            case BREAKING_NEWS:
                wordColor = isActive ? Color.parseColor("#FDE047") : Color.WHITE;
                drawStroke = false;
                break;

            case SHADOW_3D_CYAN:
                drawStroke = true;
                strokeW = Math.max(4f, px * 0.14f);
                // Hard 3D cyan offset
                accentPaint.reset();
                accentPaint.set(fillPaint);
                accentPaint.setColor(Color.argb(aInt, 6, 182, 212));
                c.drawText(word, cx + 6f, y + 6f, accentPaint);
                wordColor = Color.WHITE;
                break;

            case SHADOW_3D_PINK:
                drawStroke = true;
                strokeW = Math.max(4f, px * 0.14f);
                accentPaint.reset();
                accentPaint.set(fillPaint);
                accentPaint.setColor(Color.argb(aInt, 236, 72, 153));
                c.drawText(word, cx + 6f, y + 6f, accentPaint);
                wordColor = Color.WHITE;
                break;

            case CINEMA_BAR:
                wordColor = Color.WHITE;
                drawStroke = false;
                fillPaint.setShadowLayer(4f, 0f, 2f, Color.BLACK);
                break;

            case SLIDE_SOFT:
                wordColor = isActive ? Color.parseColor("#60A5FA") : baseTextColor;
                fillPaint.setShadowLayer(10f, 0f, 4f, Color.BLACK);
                break;

            default:
                wordColor = baseTextColor;
                break;
        }

        if (drawStroke) {
            strokePaint.setStrokeWidth(strokeW);
            strokePaint.setColor(strokeCol);
            strokePaint.setAlpha(aInt);
            c.drawText(word, cx, y, strokePaint);
        }

        fillPaint.setColor(wordColor);
        fillPaint.setAlpha(aInt);
        c.drawText(word, cx, y, fillPaint);
    }

    private void drawTypewriter(Canvas c, int w, int h, SubtitleLine active, StyleConfig style, float localLine) {
        String full = active.text.trim();
        double dur = Math.max(0.4, active.end - active.start);
        float progress = Math.min(1f, (float) (localLine / (dur * 0.85)));
        int chars = Math.max(1, Math.round(full.length() * progress));
        String shown = full.substring(0, Math.min(full.length(), chars));
        if (progress < 0.98f) shown = shown + "|";

        float cx = w / 2f;
        float cy = h * style.verticalPos;
        float tw = fillPaint.measureText(shown);
        boxPaint.reset();
        boxPaint.setAntiAlias(true);
        boxPaint.setColor(Color.argb(185, 11, 17, 23));
        c.drawRoundRect(new RectF(cx - tw / 2f - 24f, cy - fillPaint.getTextSize() - 12f,
                cx + tw / 2f + 24f, cy + 18f), 16f, 16f, boxPaint);
        fillPaint.setColor(Color.parseColor("#34D399"));
        c.drawText(shown, cx, cy, fillPaint);
    }

    private List<List<Integer>> wrapWordIndices(List<SubtitleLine.WordTiming> words, float maxW) {
        List<List<Integer>> rows = new ArrayList<>();
        List<Integer> cur = new ArrayList<>();
        float spaceW = fillPaint.measureText(" ");
        float curW = 0f;
        for (int i = 0; i < words.size(); i++) {
            float ww = fillPaint.measureText(words.get(i).word);
            float add = cur.isEmpty() ? ww : (spaceW + ww);
            if (!cur.isEmpty() && curW + add > maxW) {
                rows.add(cur);
                cur = new ArrayList<>();
                cur.add(i);
                curW = ww;
            } else {
                cur.add(i);
                curW += add;
            }
        }
        if (!cur.isEmpty()) rows.add(cur);
        return rows;
    }

    private float measureRowWidth(List<SubtitleLine.WordTiming> words, List<Integer> row, float spaceW) {
        float total = 0f;
        for (int i = 0; i < row.size(); i++) {
            total += fillPaint.measureText(words.get(row.get(i)).word);
            if (i > 0) total += spaceW;
        }
        return total;
    }

    private float easeOutBack(float x) {
        float c1 = 1.70158f;
        float c3 = c1 + 1f;
        float xm = x - 1f;
        return 1f + c3 * xm * xm * xm + c1 * xm * xm;
    }

    private SubtitleLine makeDemoLine() {
        List<SubtitleLine.WordTiming> w = new ArrayList<>();
        w.add(new SubtitleLine.WordTiming("فقط", 0.0, 0.4));
        w.add(new SubtitleLine.WordTiming("به", 0.4, 0.6));
        w.add(new SubtitleLine.WordTiming("مدت", 0.6, 1.0));
        w.add(new SubtitleLine.WordTiming("۴۸", 1.0, 1.3));
        w.add(new SubtitleLine.WordTiming("ساعت", 1.3, 1.8));
        return new SubtitleLine("فقط به مدت ۴۸ ساعت", 0.0, 2.0, w);
    }
}
