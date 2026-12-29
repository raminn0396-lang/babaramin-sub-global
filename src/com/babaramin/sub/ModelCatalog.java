package com.babaramin.sub;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Global catalog of TinyASR language models (TelegramMessenger/TinyASR, GPL-3.0).
 * Persian (fa.tzf.gz) and English/Spanish/Italian/Portuguese (en-es-it-pt.tzf.gz)
 * are pre-bundled offline inside the APK; all other language packs download on demand
 * from HuggingFace and run 100% offline forever after.
 */
public class ModelCatalog {
    public static final String HF_BASE_URL =
            "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/";
    private static final String PREFS = "babaramin_global_models";
    private static final String KEY_LANG = "selected_asr_lang";

    private static final Set<String> RTL_LANGS = new HashSet<>(Arrays.asList(
            "fa", "ar", "ur", "he", "ku", "ps"
    ));

    public static class LangPack {
        public final String langCode;      // passed to tinyasr_file_new
        public final String fileName;      // e.g. "fa.tzf.gz"
        public final String flag;          // emoji flag
        public final String nativeName;    // native display name
        public final String englishName;   // English display name
        public final int sizeMb;           // approximate gzipped size
        public final boolean bundled;      // shipped inside APK assets/

        public LangPack(String langCode, String fileName, String flag,
                        String nativeName, String englishName, int sizeMb, boolean bundled) {
            this.langCode = langCode;
            this.fileName = fileName;
            this.flag = flag;
            this.nativeName = nativeName;
            this.englishName = englishName;
            this.sizeMb = sizeMb;
            this.bundled = bundled;
        }

        public String displayLabel() {
            return flag + " " + nativeName + " (" + englishName + ")";
        }
    }

    public interface DownloadListener {
        void onProgress(int percent, long downloadedBytes, long totalBytes);
        void onComplete(File modelFile);
        void onError(String message);
    }

    public static final List<LangPack> ALL = new ArrayList<>();

    static {
        // Bundled offline inside APK
        ALL.add(new LangPack("fa", "fa.tzf.gz", "🇮🇷", "فارسی", "Persian", 35, true));
        ALL.add(new LangPack("en", "en-es-it-pt.tzf.gz", "🇬🇧", "English", "English", 31, true));
        ALL.add(new LangPack("es", "en-es-it-pt.tzf.gz", "🇪🇸", "Español", "Spanish", 31, true));
        ALL.add(new LangPack("it", "en-es-it-pt.tzf.gz", "🇮🇹", "Italiano", "Italian", 31, true));
        ALL.add(new LangPack("pt", "en-es-it-pt.tzf.gz", "🇧🇷", "Português", "Portuguese", 31, true));

        // On-demand HuggingFace packs (100% offline after single download)
        ALL.add(new LangPack("ar", "ar.tzf.gz", "🇸🇦", "العربية", "Arabic", 30, false));
        ALL.add(new LangPack("tr", "tr-az.tzf.gz", "🇹🇷", "Türkçe", "Turkish", 30, false));
        ALL.add(new LangPack("az", "tr-az.tzf.gz", "🇦🇿", "Azərbaycanca", "Azerbaijani", 30, false));
        ALL.add(new LangPack("ru", "en-ru-uk.tzf.gz", "🇷🇺", "Русский", "Russian", 32, false));
        ALL.add(new LangPack("uk", "en-ru-uk.tzf.gz", "🇺🇦", "Українська", "Ukrainian", 32, false));
        ALL.add(new LangPack("fr", "fr-de.tzf.gz", "🇫🇷", "Français", "French", 31, false));
        ALL.add(new LangPack("de", "fr-de.tzf.gz", "🇩🇪", "Deutsch", "German", 31, false));
        ALL.add(new LangPack("ku", "ku.tzf.gz", "☀️", "کوردی", "Kurdish", 36, false));
        ALL.add(new LangPack("hi", "hi-mr-ur.tzf.gz", "🇮🇳", "हिन्दी", "Hindi", 31, false));
        ALL.add(new LangPack("ur", "hi-mr-ur.tzf.gz", "🇵🇰", "اردو", "Urdu", 31, false));
        ALL.add(new LangPack("zh", "zh.tzf.gz", "🇨🇳", "中文", "Chinese", 36, false));
        ALL.add(new LangPack("yue", "yue.tzf.gz", "🇭🇰", "廣東話", "Cantonese", 38, false));
        ALL.add(new LangPack("ja", "ja.tzf.gz", "🇯🇵", "日本語", "Japanese", 37, false));
        ALL.add(new LangPack("ko", "ko.tzf.gz", "🇰🇷", "한국어", "Korean", 37, false));
        ALL.add(new LangPack("he", "he.tzf.gz", "🇮🇱", "עברית", "Hebrew", 37, false));
        ALL.add(new LangPack("id", "id-ms.tzf.gz", "🇮🇩", "Bahasa Indonesia", "Indonesian", 30, false));
        ALL.add(new LangPack("ms", "id-ms.tzf.gz", "🇲🇾", "Bahasa Melayu", "Malay", 30, false));
        ALL.add(new LangPack("vi", "vi.tzf.gz", "🇻🇳", "Tiếng Việt", "Vietnamese", 36, false));
        ALL.add(new LangPack("th", "th-lo.tzf.gz", "🇹🇭", "ไทย", "Thai", 36, false));
        ALL.add(new LangPack("bn", "bn.tzf.gz", "🇧🇩", "বাংলা", "Bengali", 35, false));
        ALL.add(new LangPack("pl", "pl-cs-sk.tzf.gz", "🇵🇱", "Polski", "Polish", 31, false));
        ALL.add(new LangPack("cs", "pl-cs-sk.tzf.gz", "🇨🇿", "Čeština", "Czech", 31, false));
        ALL.add(new LangPack("sk", "pl-cs-sk.tzf.gz", "🇸🇰", "Slovenčina", "Slovak", 31, false));
        ALL.add(new LangPack("nl", "nl-sv-no-da-is-af.tzf.gz", "🇳🇱", "Nederlands", "Dutch", 37, false));
        ALL.add(new LangPack("sv", "nl-sv-no-da-is-af.tzf.gz", "🇸🇪", "Svenska", "Swedish", 37, false));
        ALL.add(new LangPack("no", "nl-sv-no-da-is-af.tzf.gz", "🇳🇴", "Norsk", "Norwegian", 37, false));
        ALL.add(new LangPack("da", "nl-sv-no-da-is-af.tzf.gz", "🇩🇰", "Dansk", "Danish", 37, false));
        ALL.add(new LangPack("el", "el.tzf.gz", "🇬🇷", "Ελληνικά", "Greek", 35, false));
        ALL.add(new LangPack("ro", "ro-sq.tzf.gz", "🇷🇴", "Română", "Romanian", 36, false));
        ALL.add(new LangPack("sq", "ro-sq.tzf.gz", "🇦🇱", "Shqip", "Albanian", 36, false));
        ALL.add(new LangPack("hu", "hu-fi-et.tzf.gz", "🇭🇺", "Magyar", "Hungarian", 37, false));
        ALL.add(new LangPack("fi", "hu-fi-et.tzf.gz", "🇫🇮", "Suomi", "Finnish", 37, false));
        ALL.add(new LangPack("uz", "uz.tzf.gz", "🇺🇿", "Oʻzbekcha", "Uzbek", 33, false));
        ALL.add(new LangPack("kk", "kk-ky.tzf.gz", "🇰🇿", "Қазақша", "Kazakh", 37, false));
        ALL.add(new LangPack("ky", "kk-ky.tzf.gz", "🇰🇬", "Кыргызча", "Kyrgyz", 37, false));
        ALL.add(new LangPack("tg", "tg.tzf.gz", "🇹🇯", "Тоҷикӣ", "Tajik", 36, false));
        ALL.add(new LangPack("tk", "tk.tzf.gz", "🇹🇲", "Türkmençe", "Turkmen", 36, false));
        ALL.add(new LangPack("ka", "ka-hy.tzf.gz", "🇬🇪", "ქართული", "Georgian", 36, false));
        ALL.add(new LangPack("hy", "ka-hy.tzf.gz", "🇦🇲", "Հայերեն", "Armenian", 36, false));
        ALL.add(new LangPack("bg", "bg-sr-hr-bs-sl-mk.tzf.gz", "🇧🇬", "Български", "Bulgarian", 36, false));
        ALL.add(new LangPack("sr", "bg-sr-hr-bs-sl-mk.tzf.gz", "🇷🇸", "Српски", "Serbian", 36, false));
        ALL.add(new LangPack("hr", "bg-sr-hr-bs-sl-mk.tzf.gz", "🇭🇷", "Hrvatski", "Croatian", 36, false));
        ALL.add(new LangPack("be", "be.tzf.gz", "🇧🇾", "Беларуская", "Belarusian", 36, false));
        ALL.add(new LangPack("lt", "lt-lv.tzf.gz", "🇱🇹", "Lietuvių", "Lithuanian", 36, false));
        ALL.add(new LangPack("lv", "lt-lv.tzf.gz", "🇱🇻", "Latviešu", "Latvian", 36, false));
        ALL.add(new LangPack("mn", "mn.tzf.gz", "🇲🇳", "Монгол", "Mongolian", 36, false));
        ALL.add(new LangPack("am", "am.tzf.gz", "🇪🇹", "አማርኛ", "Amharic", 36, false));
        ALL.add(new LangPack("my", "my.tzf.gz", "🇲🇲", "မြန်မာ", "Burmese", 35, false));
        ALL.add(new LangPack("ta", "ta-te-kn-ml.tzf.gz", "🇮🇳", "தமிழ்", "Tamil", 37, false));
        ALL.add(new LangPack("te", "ta-te-kn-ml.tzf.gz", "🇮🇳", "తెలుగు", "Telugu", 37, false));
    }

    public static boolean isRtlLang(String langCode) {
        return langCode != null && RTL_LANGS.contains(langCode.toLowerCase(Locale.US));
    }

    public static LangPack findByCode(String code) {
        for (LangPack lp : ALL) {
            if (lp.langCode.equalsIgnoreCase(code)) return lp;
        }
        return ALL.get(1); // default English
    }

    public static String getSelectedLang(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String saved = sp.getString(KEY_LANG, null);
        if (saved != null) return saved;
        String sys = Locale.getDefault().getLanguage().toLowerCase(Locale.US);
        for (LangPack lp : ALL) {
            if (lp.langCode.equals(sys)) return sys;
        }
        return "en";
    }

    public static void setSelectedLang(Context ctx, String langCode) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_LANG, langCode).apply();
    }

    public static File getModelsDir(Context ctx) {
        File dir = new File(ctx.getFilesDir(), "models");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static File getModelFile(Context ctx, LangPack lp) {
        return new File(getModelsDir(ctx), lp.fileName);
    }

    public static boolean isAvailableOffline(Context ctx, LangPack lp) {
        File f = getModelFile(ctx, lp);
        return lp.bundled || (f.exists() && f.length() > 1024 * 1024);
    }

    public static boolean deleteDownloaded(Context ctx, LangPack lp) {
        if (lp.bundled) return false;
        File f = getModelFile(ctx, lp);
        return !f.exists() || f.delete();
    }

    public static void ensureAssetCopied(Context ctx, String assetName, File dst) throws IOException {
        if (dst.exists() && dst.length() > 100_000) return;
        File tmp = new File(dst.getParentFile(), assetName + ".tmp");
        try (InputStream in = ctx.getAssets().open(assetName);
             FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        }
        if (dst.exists()) dst.delete();
        if (!tmp.renameTo(dst)) throw new IOException("Failed to rename " + assetName);
    }

    public static File resolveModelFile(Context ctx, LangPack lp) throws IOException {
        File dst = getModelFile(ctx, lp);
        if (lp.bundled && (!dst.exists() || dst.length() < 1024 * 1024)) {
            ensureAssetCopied(ctx, lp.fileName, dst);
        }
        if (!dst.exists() || dst.length() < 1024 * 1024) {
            throw new IOException("Model not downloaded: " + lp.fileName);
        }
        return dst;
    }

    public static void downloadModel(Context ctx, LangPack lp, DownloadListener listener) {
        new Thread(() -> {
            File dst = getModelFile(ctx, lp);
            File tmp = new File(getModelsDir(ctx), lp.fileName + ".download");
            HttpURLConnection conn = null;
            try {
                URL url = new URL(HF_BASE_URL + lp.fileName);
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setInstanceFollowRedirects(true);
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    throw new IOException("HTTP " + code);
                }
                long total = conn.getContentLengthLong();
                long downloaded = 0;
                int lastPct = -1;
                try (BufferedInputStream in = new BufferedInputStream(conn.getInputStream());
                     FileOutputStream out = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[32768];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        out.write(buf, 0, n);
                        downloaded += n;
                        if (total > 0) {
                            int pct = (int) ((downloaded * 100L) / total);
                            if (pct != lastPct) {
                                lastPct = pct;
                                listener.onProgress(pct, downloaded, total);
                            }
                        }
                    }
                }
                if (dst.exists()) dst.delete();
                if (!tmp.renameTo(dst)) throw new IOException("Rename failed");
                listener.onComplete(dst);
            } catch (Exception e) {
                if (tmp.exists()) tmp.delete();
                listener.onError(e.getMessage() != null ? e.getMessage() : "Download failed");
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }
}
