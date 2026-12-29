package com.babaramin.sub;

import android.graphics.Color;

public class StyleConfig {
    public enum FontChoice {
        ESTEDAD_BOLD("استعداد بولد", "fonts/Estedad-Bold.ttf", false),
        ESTEDAD_BLACK("استعداد بلک", "fonts/Estedad-Black.ttf", false),
        LALEZAR("لاله‌زار", "fonts/Lalezar-Regular.ttf", false),
        SAHEL("ساحل", "fonts/Sahel-Bold.ttf", false),
        SHABNAM("شبنم", "fonts/Shabnam-Bold.ttf", false),
        VAZIR_BOLD("وزیرمتن بولد", "fonts/Vazirmatn-Bold.ttf", false),
        VAZIR_BLACK("وزیرمتن بلک", "fonts/Vazirmatn-Black.ttf", false),
        GULZAR("گلزار (نستعلیق)", "fonts/Gulzar-Regular.ttf", false),
        SAMIM("صمیم", "fonts/Samim-Bold.ttf", false),
        GANDOM("گندم", "fonts/Gandom.ttf", false),
        TANHA("تنها", "fonts/Tanha.ttf", false),
        PARASTOO("پرستو", "fonts/Parastoo-Bold.ttf", false),
        NAHID("ناهید", "fonts/Nahid.ttf", false),
        CAIRO("قاهره (مدرن)", "fonts/Cairo.ttf", true),
        CHANGA("چانگا (گیمینگ)", "fonts/Changa.ttf", true),
        BALOO("بالو (فانتزی)", "fonts/BalooBhaijaan2.ttf", true),
        READEX("ریدکس پرو", "fonts/ReadexPro.ttf", true),
        ELMESSIRI("المسیری (لوکس)", "fonts/ElMessiri.ttf", true),
        RUBIK("روبیک", "fonts/Rubik-Bold.ttf", true),
        TAJAWAL("تجوال", "fonts/Tajawal-ExtraBold.ttf", false),
        ALMARAI("المراعی", "fonts/Almarai-ExtraBold.ttf", false),
        LEMONADA("لمونادا", "fonts/Lemonada.ttf", true),
        MARHEY("مرحی (کارتونی)", "fonts/Marhey.ttf", true),
        AMIRI("امیری (کلاسیک)", "fonts/Amiri-Bold.ttf", false),
        MIRZA("میرزا (هنری)", "fonts/Mirza-Bold.ttf", false),
        REEMKUFI("کوفی مدرن", "fonts/ReemKufi.ttf", true);

        public final String label;
        public final String assetPath;
        public final boolean isVariable;

        FontChoice(String label, String assetPath, boolean isVariable) {
            this.label = label;
            this.assetPath = assetPath;
            this.isVariable = isVariable;
        }
    }

    public enum CaptionPreset {
        WORD_GOLD("⚡ دونه‌دونه طلایی", "#F5C428"),
        HORMOZI_PILL("🔥 کپسول فعال زرد", "#FACC15"),
        SINGLE_WORD_BOOM("💥 تک‌کلمه‌ای بوم", "#FB923C"),
        PROG_CLEAN_WHITE("✨ سفید ظاهرشونده", "#F8FAFC"),
        NEON_LIME("🟢 نئون سبز برقی", "#A3E635"),
        RED_BADGE("🔴 باکس فعال قرمز", "#EF4444"),
        CYAN_ELECTRIC("🔵 آبی برقی", "#38BDF8"),
        CYBER_PURPLE("🟣 نئون بنفش سایبر", "#C084FC"),
        HORMOZI_YELLOW("💛 زرد هورموزی", "#FDE047"),
        MARKER_SWIPE("🖍️ ماژیک هایلایت", "#FBBF24"),
        SUNSET_GRADIENT("🌅 گرادیان غروب", "#FB7185"),
        ICE_GRADIENT("🧊 گرادیان یخی", "#67E8F9"),
        DARK_GLASS("🖤 کپسول شیشه‌ای", "#475569"),
        WHITE_PILL("🤍 کپسول سفید", "#E2E8F0"),
        YELLOW_BOMB("🟡 کپسول زرد بمب", "#EAB308"),
        BREAKING_NEWS("📺 تیتر خبری فوری", "#DC2626"),
        SHADOW_3D_CYAN("💎 سه‌بعدی فیروزه‌ای", "#06B6D4"),
        SHADOW_3D_PINK("🌸 سه‌بعدی سرخابی", "#EC4899"),
        TYPEWRITER("⌨️ تایپ زنده", "#34D399"),
        CINEMA_BAR("🎬 سینمایی فیلم", "#64748B"),
        SLIDE_SOFT("🌊 اسلاید نرم", "#60A5FA"),
        MINIMAL_LUX("✨ مینیمال بدون کادر", "#CBD5E1");

        public final String label;
        public final String accentHex;
        CaptionPreset(String label, String accentHex) {
            this.label = label;
            this.accentHex = accentHex;
        }
    }

    public enum QualityMode {
        HD_720("720p سریع", 720),
        FHD_1080("1080p باکیفیت", 1080);

        public final String label;
        public final int maxDim;
        QualityMode(String label, int maxDim) {
            this.label = label;
            this.maxDim = maxDim;
        }
    }

    public FontChoice font = FontChoice.ESTEDAD_BOLD;
    public CaptionPreset preset = CaptionPreset.WORD_GOLD;
    public QualityMode quality = QualityMode.HD_720;

    public boolean syncWordReveal = false; // Default: full-sentence movie subtitles (user can toggle word-by-word)
    public int customTextColor = Color.WHITE; // Used for presets that respect custom color
    public boolean useCustomColor = false;
    public float textSizeSp = 22f; // 14 .. 34
    public float verticalPos = 0.78f; // 0.15 top .. 0.88 bottom
    public boolean watermark = true;
}
