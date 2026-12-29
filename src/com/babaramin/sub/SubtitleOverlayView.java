package com.babaramin.sub;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.view.View;
import java.util.List;

/**
 * Live WYSIWYG transparent overlay view on top of VideoView.
 * Uses the exact same SubtitleRenderer as the GPU MP4 exporter!
 */
public class SubtitleOverlayView extends View {
    private final SubtitleRenderer renderer = new SubtitleRenderer();
    private List<SubtitleLine> lines;
    private StyleConfig style;
    private Typeface typeface;
    private double currentSec = 0.0;
    private boolean showSampleIfIdle = false;

    public SubtitleOverlayView(Context ctx) {
        super(ctx);
        setWillNotDraw(false);
    }

    public void update(List<SubtitleLine> lines, StyleConfig style, Typeface tf, double sec, boolean showSample) {
        this.lines = lines;
        this.style = style;
        this.typeface = tf;
        this.currentSec = sec;
        this.showSampleIfIdle = showSample;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (style == null || typeface == null) return;
        renderer.draw(canvas, getWidth(), getHeight(), lines, style, typeface, currentSec, showSampleIfIdle);
    }
}
