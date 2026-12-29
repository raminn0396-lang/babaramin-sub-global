package com.babaramin.sub;

import android.content.Context;
import android.graphics.Color;

/**
 * 4 curated Neon Studio themes persisted in SharedPreferences.
 */
public class AppTheme {
    private static final String PREFS = "babaramin_global_ui";
    private static final String KEY_THEME = "app_theme_id";

    public enum ThemeId {
        CYBER_NEON(
                "⚡ سایبر نئون",
                "#070712", "#0D0B21",
                "#111226", "#181A36", "#231942", "#2D315C",
                "#00F0FF", "#8B5CF6", "#FF2E97",
                "#10F5A0", "#00D4FF",
                "#F8FAFC", "#94A3B8", "#1F2242"
        ),
        GOLD_LUXE(
                "🔥 طلایی لوکس",
                "#09080C", "#131018",
                "#15131C", "#1F1B29", "#2B2212", "#3A3147",
                "#F5C428", "#FF7A00", "#FFE066",
                "#10B981", "#34D399",
                "#FAFAFA", "#A1A1AA", "#272334"
        ),
        EMERALD_PULSE(
                "💚 نئون زمردی",
                "#050C0A", "#091815",
                "#0E1C18", "#142923", "#103026", "#21463B",
                "#10F5A0", "#00D4FF", "#34D399",
                "#00F0FF", "#10F5A0",
                "#F0FDF4", "#86A89D", "#1B352D"
        ),
        AURORA_PURPLE(
                "💜 کهکشانی بنفش",
                "#090614", "#150A26",
                "#160F2A", "#21163D", "#2E154A", "#3D2966",
                "#C066FF", "#FF4FD8", "#38BDF8",
                "#10F5A0", "#38BDF8",
                "#FAF5FF", "#A79BBF", "#2A1F47"
        );

        public final String label;
        public final int bgTop, bgBottom;
        public final int surface, card, cardActive, border;
        public final int accentStart, accentEnd, secondary;
        public final int exportStart, exportEnd;
        public final int text, muted, track;

        ThemeId(String label,
                String bgTop, String bgBottom,
                String surface, String card, String cardActive, String border,
                String accentStart, String accentEnd, String secondary,
                String exportStart, String exportEnd,
                String text, String muted, String track) {
            this.label = label;
            this.bgTop = Color.parseColor(bgTop);
            this.bgBottom = Color.parseColor(bgBottom);
            this.surface = Color.parseColor(surface);
            this.card = Color.parseColor(card);
            this.cardActive = Color.parseColor(cardActive);
            this.border = Color.parseColor(border);
            this.accentStart = Color.parseColor(accentStart);
            this.accentEnd = Color.parseColor(accentEnd);
            this.secondary = Color.parseColor(secondary);
            this.exportStart = Color.parseColor(exportStart);
            this.exportEnd = Color.parseColor(exportEnd);
            this.text = Color.parseColor(text);
            this.muted = Color.parseColor(muted);
            this.track = Color.parseColor(track);
        }
    }

    public static ThemeId get(Context ctx) {
        String name = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_THEME, ThemeId.CYBER_NEON.name());
        try {
            return ThemeId.valueOf(name);
        } catch (Exception e) {
            return ThemeId.CYBER_NEON;
        }
    }

    public static void set(Context ctx, ThemeId theme) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_THEME, theme.name()).apply();
    }
}
