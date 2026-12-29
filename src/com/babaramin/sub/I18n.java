package com.babaramin.sub;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Lightweight zero-dependency localization helper supporting:
 * English (en), Persian (fa, RTL), Arabic (ar, RTL), Turkish (tr), Spanish (es), Russian (ru).
 * Contributors can add any new language by adding a single Map entry below.
 */
public class I18n {
    private static final String PREFS = "babaramin_global_ui";
    private static final String KEY_UI_LANG = "ui_lang";

    public static final String[] SUPPORTED = {"en", "fa", "ar", "tr", "es", "ru"};
    public static final String[] SUPPORTED_LABELS = {
            "🇬🇧 English",
            "🇮🇷 فارسی",
            "🇸🇦 العربية",
            "🇹🇷 Türkçe",
            "🇪🇸 Español",
            "🇷🇺 Русский"
    };

    private static final Map<String, Map<String, String>> DICT = new HashMap<>();

    static {
        Map<String, String> en = new HashMap<>();
        en.put("app_title", "BabaRamin Sub");
        en.put("pick_video", "📁 Pick Video");
        en.put("generate", "⚡ Auto Subtitle");
        en.put("tab_text", "📝 Text");
        en.put("tab_style", "✨ Style (22)");
        en.put("tab_font", "🔤 Font (26)");
        en.put("tab_export", "🎬 Export");
        en.put("export_mp4", "🎬 Export MP4 to Gallery");
        en.put("export_srt", "📄 Share SRT File");
        en.put("status_idle", "Pick a video and tap Auto Subtitle");
        en.put("status_extracting", "Extracting audio from video...");
        en.put("status_loading", "Loading offline model...");
        en.put("status_transcribing", "Transcribing offline...");
        en.put("models_title", "🌍 Speech Language Model");
        en.put("ui_lang_title", "UI Language");
        en.put("badge_free", "FREE • 75 langs");
        en.put("installed", "Offline Ready");
        en.put("download", "Download");
        en.put("downloading", "Downloading...");
        en.put("about_title", "BabaRamin Sub — Global Open Source");
        DICT.put("en", en);

        Map<String, String> fa = new HashMap<>();
        fa.put("app_title", "زیرنویس بابا رامین");
        fa.put("pick_video", "📁 انتخاب ویدیو");
        fa.put("generate", "⚡ ساخت زیرنویس هوشمند");
        fa.put("tab_text", "📝 متن");
        fa.put("tab_style", "✨ طرح (۲۲)");
        fa.put("tab_font", "🔤 فونت (۲۶)");
        fa.put("tab_export", "🎬 خروجی");
        fa.put("export_mp4", "🎬 خروجی MP4 در گالری");
        fa.put("export_srt", "📄 اشتراک فایل SRT");
        fa.put("status_idle", "یک ویدیو انتخاب کن و ساخت زیرنویس را بزن");
        fa.put("status_extracting", "در حال استخراج صدای ویدیو...");
        fa.put("status_loading", "در حال بارگذاری مدل آفلاین...");
        fa.put("status_transcribing", "در حال تبدیل صدا به زیرنویس...");
        fa.put("models_title", "🌍 زبان تبدیل صدا به متن");
        fa.put("ui_lang_title", "زبان برنامه");
        fa.put("badge_free", "رایگان • ۷۵ زبان");
        fa.put("installed", "آماده آفلاین");
        fa.put("download", "دانلود");
        fa.put("downloading", "در حال دانلود...");
        fa.put("about_title", "زیرنویس بابا رامین — متن‌باز جهانی");
        DICT.put("fa", fa);

        Map<String, String> ar = new HashMap<>();
        ar.put("app_title", "ترجمة بابا رامين");
        ar.put("pick_video", "📁 اختر فيديو");
        ar.put("generate", "⚡ إنشاء ترجمة تلقائية");
        ar.put("tab_text", "📝 النص");
        ar.put("tab_style", "✨ النمط (22)");
        ar.put("tab_font", "🔤 الخط (26)");
        ar.put("tab_export", "🎬 تصدير");
        ar.put("export_mp4", "🎬 تصدير MP4 للمعرض");
        ar.put("export_srt", "📄 مشاركة ملف SRT");
        ar.put("status_idle", "اختر فيديو ثم اضغط إنشاء ترجمة");
        ar.put("status_extracting", "جاري استخراج الصوت...");
        ar.put("status_loading", "جاري تحميل النموذج...");
        ar.put("status_transcribing", "جاري التحويل إلى نص...");
        ar.put("models_title", "🌍 لغة التعرف على الكلام");
        ar.put("ui_lang_title", "لغة الواجهة");
        ar.put("badge_free", "مجاني • 75 لغة");
        ar.put("installed", "جاهز بدون إنترنت");
        ar.put("download", "تنزيل");
        ar.put("downloading", "جاري التنزيل...");
        ar.put("about_title", "ترجمة بابا رامين — مفتوح المصدر");
        DICT.put("ar", ar);

        Map<String, String> tr = new HashMap<>();
        tr.put("app_title", "BabaRamin Sub");
        tr.put("pick_video", "📁 Video Seç");
        tr.put("generate", "⚡ Altyazı Oluştur");
        tr.put("tab_text", "📝 Metin");
        tr.put("tab_style", "✨ Stil (22)");
        tr.put("tab_font", "🔤 Font (26)");
        tr.put("tab_export", "🎬 Dışa Aktar");
        tr.put("export_mp4", "🎬 MP4 Galeriye Kaydet");
        tr.put("export_srt", "📄 SRT Paylaş");
        tr.put("status_idle", "Video seçin ve Altyazı Oluştur'a basın");
        tr.put("status_extracting", "Ses çıkarılıyor...");
        tr.put("status_loading", "Çevrimdışı model yükleniyor...");
        tr.put("status_transcribing", "Metne dönüştürülüyor...");
        tr.put("models_title", "🌍 Konuşma Dili Modeli");
        tr.put("ui_lang_title", "Arayüz Dili");
        tr.put("badge_free", "ÜCRETSİZ • 75 dil");
        tr.put("installed", "Çevrimdışı Hazır");
        tr.put("download", "İndir");
        tr.put("downloading", "İndiriliyor...");
        tr.put("about_title", "BabaRamin Sub — Açık Kaynak");
        DICT.put("tr", tr);

        Map<String, String> es = new HashMap<>();
        es.put("app_title", "BabaRamin Sub");
        es.put("pick_video", "📁 Elegir Video");
        es.put("generate", "⚡ Crear Subtítulos");
        es.put("tab_text", "📝 Texto");
        es.put("tab_style", "✨ Estilo (22)");
        es.put("tab_font", "🔤 Fuente (26)");
        es.put("tab_export", "🎬 Exportar");
        es.put("export_mp4", "🎬 Guardar MP4 en Galería");
        es.put("export_srt", "📄 Compartir SRT");
        es.put("status_idle", "Elige un video y pulsa Crear Subtítulos");
        es.put("status_extracting", "Extrayendo audio...");
        es.put("status_loading", "Cargando modelo sin conexión...");
        es.put("status_transcribing", "Transcribiendo...");
        es.put("models_title", "🌍 Idioma del Audio");
        es.put("ui_lang_title", "Idioma de la App");
        es.put("badge_free", "GRATIS • 75 idiomas");
        es.put("installed", "Listo Offline");
        es.put("download", "Descargar");
        es.put("downloading", "Descargando...");
        es.put("about_title", "BabaRamin Sub — Código Abierto");
        DICT.put("es", es);

        Map<String, String> ru = new HashMap<>();
        ru.put("app_title", "BabaRamin Sub");
        ru.put("pick_video", "📁 Выбрать видео");
        ru.put("generate", "⚡ Создать субтитры");
        ru.put("tab_text", "📝 Текст");
        ru.put("tab_style", "✨ Стиль (22)");
        ru.put("tab_font", "🔤 Шрифт (26)");
        ru.put("tab_export", "🎬 Экспорт");
        ru.put("export_mp4", "🎬 Сохранить MP4");
        ru.put("export_srt", "📄 Поделиться SRT");
        ru.put("status_idle", "Выберите видео и нажмите Создать субтитры");
        ru.put("status_extracting", "Извлечение аудио...");
        ru.put("status_loading", "Загрузка офлайн-модели...");
        ru.put("status_transcribing", "Распознавание речи...");
        ru.put("models_title", "🌍 Язык распознавания");
        ru.put("ui_lang_title", "Язык интерфейса");
        ru.put("badge_free", "БЕСПЛАТНО • 75 языков");
        ru.put("installed", "Готово офлайн");
        ru.put("download", "Скачать");
        ru.put("downloading", "Загрузка...");
        ru.put("about_title", "BabaRamin Sub — Open Source");
        DICT.put("ru", ru);
    }

    public static String getUiLang(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String saved = sp.getString(KEY_UI_LANG, null);
        if (saved != null && DICT.containsKey(saved)) return saved;
        String sys = Locale.getDefault().getLanguage().toLowerCase(Locale.US);
        return DICT.containsKey(sys) ? sys : "en";
    }

    public static void setUiLang(Context ctx, String code) {
        if (!DICT.containsKey(code)) code = "en";
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_UI_LANG, code).apply();
    }

    public static boolean isRtlUi(Context ctx) {
        String l = getUiLang(ctx);
        return "fa".equals(l) || "ar".equals(l);
    }

    public static String t(Context ctx, String key) {
        String lang = getUiLang(ctx);
        Map<String, String> m = DICT.get(lang);
        if (m != null && m.containsKey(key)) return m.get(key);
        Map<String, String> en = DICT.get("en");
        return (en != null && en.containsKey(key)) ? en.get(key) : key;
    }
}
