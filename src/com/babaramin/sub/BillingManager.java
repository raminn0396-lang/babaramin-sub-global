package com.babaramin.sub;

import android.content.Context;

/**
 * Open-source GPL-3.0 edition: completely free, unlimited exports, unlimited duration, no watermark.
 */
public class BillingManager {
    public static final int FREE_MAX_VIDEOS = Integer.MAX_VALUE;
    public static final long FREE_MAX_DURATION_MS = Long.MAX_VALUE;

    private final Context ctx;

    public BillingManager(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    public boolean isPro() {
        return true;
    }

    public void setPro(boolean pro) {
        // Always free in the open-source global edition
    }

    public int getUsedFreeExports() {
        return 0;
    }

    public int getRemainingFreeExports() {
        return Integer.MAX_VALUE;
    }

    public boolean canExportVideo(long durationMs) {
        return true;
    }

    public void recordFreeExport() {
        // No limits in open-source edition
    }

    public String getStatusBadge() {
        return "FREE • GPL-3.0";
    }
}
