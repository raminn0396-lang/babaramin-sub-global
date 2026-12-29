package com.babaramin.sub;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Map;

/**
 * Lightweight zero-dependency localization helper supporting:
 * English (en), Persian (fa, RTL), Arabic (ar, RTL), Turkish (tr), Spanish (es), Russian (ru).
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
        en.put("pick_video", "Select Video");
        en.put("new_video", "New Video");
        en.put("generate", "Auto Subtitle");
        en.put("cancel", "Stop");
        en.put("tab_text", "Captions");
        en.put("tab_style", "Styles");
        en.put("tab_font", "Font");
        en.put("tab_export", "Export");
        en.put("export_mp4", "Save MP4 to Gallery");
        en.put("copy_srt", "Copy SRT");
        en.put("share_srt", "Share SRT");
        en.put("status_idle", "Select a video to start");
        en.put("status_ready_video", "Video ready — tap Auto Subtitle");
        en.put("status_extracting", "Extracting audio");
        en.put("status_loading", "Loading offline model");
        en.put("status_transcribing", "Transcribing speech");
        en.put("status_restored", "Previous project restored");
        en.put("empty_stage_title", "Tap to Select Video");
        en.put("empty_stage_sub", "100% offline • Fast • Unlimited");
        en.put("empty_lines", "No captions yet.\nTap Auto Subtitle to generate.");
        en.put("models_title", "Speech Language");
        en.put("ui_lang_title", "App Language");
        en.put("badge_free", "FREE • Open Source");
        en.put("installed", "Ready");
        en.put("download", "Download");
        en.put("downloading", "Downloading...");
        en.put("about_title", "BabaRamin Sub");
        en.put("sync_on", "Word-by-Word Sync: ON");
        en.put("sync_off", "Word-by-Word Sync: OFF");
        en.put("size_label", "Text Size");
        en.put("pos_label", "Vertical Position");
        en.put("color_label", "Text Color");
        en.put("fonts_label", "Fonts (26)");
        en.put("presets_label", "Caption Styles (22)");
        en.put("quality_label", "Export Quality");
        en.put("export_ready", "Original audio & timing preserved");
        en.put("edit", "Edit");
        en.put("theme_title", "App Theme");
        DICT.put("en", en);

        Map<String, String> fa = new HashMap<>();
        fa.put("app_title", "زیرنویس بابا رامین");
        fa.put("pick_video", "انتخاب ویدیو");
        fa.put("new_video", "ویدیو جدید");
        fa.put("generate", "ساخت زیرنویس");
        fa.put("cancel", "توقف");
        fa.put("tab_text", "متن");
        fa.put("tab_style", "طرح‌ها");
        fa.put("tab_font", "فونت");
        fa.put("tab_export", "خروجی");
        fa.put("export_mp4", "ذخیره ویدیو در گالری (MP4)");
        fa.put("copy_srt", "کپی SRT");
        fa.put("share_srt", "اشتراک SRT");
        fa.put("status_idle", "یک ویدیو انتخاب کنید");
        fa.put("status_ready_video", "ویدیو آماده است — «ساخت زیرنویس» را بزنید");
        fa.put("status_extracting", "در حال استخراج صدا");
        fa.put("status_loading", "آماده‌سازی مدل آفلاین");
        fa.put("status_transcribing", "تبدیل گفتار به متن");
        fa.put("status_restored", "پروژه قبلی بازیابی شد");
        fa.put("empty_stage_title", "برای انتخاب ویدیو لمس کنید");
        fa.put("empty_stage_sub", "۱۰۰٪ آفلاین • سریع • بدون واترمارک");
        fa.put("empty_lines", "هنوز زیرنویسی ساخته نشده.\nدکمه «ساخت زیرنویس» را بزنید.");
        fa.put("models_title", "زبان گفتار ویدیو");
        fa.put("ui_lang_title", "زبان برنامه");
        fa.put("badge_free", "رایگان • متن‌باز");
        fa.put("installed", "آماده");
        fa.put("download", "دانلود");
        fa.put("downloading", "در حال دانلود...");
        fa.put("about_title", "زیرنویس بابا رامین");
        fa.put("sync_on", "نمایش هم‌زمان با صدا: فعال");
        fa.put("sync_off", "نمایش هم‌زمان با صدا: غیرفعال");
        fa.put("size_label", "اندازه متن");
        fa.put("pos_label", "ارتفاع زیرنویس");
        fa.put("color_label", "رنگ متن");
        fa.put("fonts_label", "فونت‌ها (۲۶)");
        fa.put("presets_label", "طرح‌های آماده (۲۲)");
        fa.put("quality_label", "کیفیت خروجی");
        fa.put("export_ready", "رندر سخت‌افزاری GPU با حفظ کامل صدای اصلی");
        fa.put("edit", "ویرایش");
        fa.put("theme_title", "تم برنامه");
        DICT.put("fa", fa);

        Map<String, String> ar = new HashMap<>();
        ar.put("app_title", "ترجمة بابا رامين");
        ar.put("pick_video", "اختر فيديو");
        ar.put("new_video", "فيديو جديد");
        ar.put("generate", "إنشاء ترجمة");
        ar.put("cancel", "إيقاف");
        ar.put("tab_text", "النص");
        ar.put("tab_style", "الأنماط");
        ar.put("tab_font", "الخط");
        ar.put("tab_export", "تصدير");
        ar.put("export_mp4", "حفظ MP4 في المعرض");
        ar.put("copy_srt", "نسخ SRT");
        ar.put("share_srt", "مشاركة SRT");
        ar.put("status_idle", "اختر فيديو للبدء");
        ar.put("status_ready_video", "الفيديو جاهز — اضغط إنشاء ترجمة");
        ar.put("status_extracting", "استخراج الصوت");
        ar.put("status_loading", "تحميل النموذج");
        ar.put("status_transcribing", "تحويل الكلام إلى نص");
        ar.put("status_restored", "تم استعادة المشروع السابق");
        ar.put("empty_stage_title", "اضغط لاختيار فيديو");
        ar.put("empty_stage_sub", "بدون إنترنت • سريع • مجاني");
        ar.put("empty_lines", "لا توجد ترجمة بعد.\nاضغط إنشاء ترجمة.");
        ar.put("models_title", "لغة الفيديو");
        ar.put("ui_lang_title", "لغة التطبيق");
        ar.put("badge_free", "مجاني • مفتوح المصدر");
        ar.put("installed", "جاهز");
        ar.put("download", "تنزيل");
        ar.put("downloading", "جاري التنزيل...");
        ar.put("about_title", "ترجمة بابا رامين");
        ar.put("sync_on", "مزامنة كلمة بكلمة: مفعل");
        ar.put("sync_off", "مزامنة كلمة بكلمة: متوقف");
        ar.put("size_label", "حجم الخط");
        ar.put("pos_label", "الموضع الرأسي");
        ar.put("color_label", "لون النص");
        ar.put("fonts_label", "الخطوط (26)");
        ar.put("presets_label", "الأنماط (22)");
        ar.put("quality_label", "جودة التصدير");
        ar.put("export_ready", "تصدير سريع مع الحفاظ على الصوت الأصلي");
        ar.put("edit", "تعديل");
        ar.put("theme_title", "مظهر التطبيق");
        DICT.put("ar", ar);

        Map<String, String> tr = new HashMap<>();
        tr.put("app_title", "BabaRamin Sub");
        tr.put("pick_video", "Video Seç");
        tr.put("new_video", "Yeni Video");
        tr.put("generate", "Altyazı Oluştur");
        tr.put("cancel", "Durdur");
        tr.put("tab_text", "Metin");
        tr.put("tab_style", "Stil");
        tr.put("tab_font", "Font");
        tr.put("tab_export", "Dışa Aktar");
        tr.put("export_mp4", "MP4 Galeriye Kaydet");
        tr.put("copy_srt", "SRT Kopyala");
        tr.put("share_srt", "SRT Paylaş");
        tr.put("status_idle", "Başlamak için video seçin");
        tr.put("status_ready_video", "Video hazır — Altyazı Oluştur'a basın");
        tr.put("status_extracting", "Ses çıkarılıyor");
        tr.put("status_loading", "Model yükleniyor");
        tr.put("status_transcribing", "Konuşma metne çevriliyor");
        tr.put("status_restored", "Önceki proje geri yüklendi");
        tr.put("empty_stage_title", "Video Seçmek İçin Dokunun");
        tr.put("empty_stage_sub", "%100 Çevrimdışı • Hızlı • Sınırsız");
        tr.put("empty_lines", "Henüz altyazı yok.\nAltyazı Oluştur'a basın.");
        tr.put("models_title", "Video Dili");
        tr.put("ui_lang_title", "Uygulama Dili");
        tr.put("badge_free", "ÜCRETSİZ • Açık Kaynak");
        tr.put("installed", "Hazır");
        tr.put("download", "İndir");
        tr.put("downloading", "İndiriliyor...");
        tr.put("about_title", "BabaRamin Sub");
        tr.put("sync_on", "Kelime Senkronizasyonu: AÇIK");
        tr.put("sync_off", "Kelime Senkronizasyonu: KAPALI");
        tr.put("size_label", "Yazı Boyutu");
        tr.put("pos_label", "Dikey Konum");
        tr.put("color_label", "Metin Rengi");
        tr.put("fonts_label", "Fontlar (26)");
        tr.put("presets_label", "Stiller (22)");
        tr.put("quality_label", "Dışa Aktarma Kalitesi");
        tr.put("export_ready", "Orijinal ses ve zamanlama korunur");
        tr.put("edit", "Düzenle");
        tr.put("theme_title", "Uygulama Teması");
        DICT.put("tr", tr);

        Map<String, String> es = new HashMap<>();
        es.put("app_title", "BabaRamin Sub");
        es.put("pick_video", "Elegir Video");
        es.put("new_video", "Nuevo Video");
        es.put("generate", "Crear Subtítulos");
        es.put("cancel", "Detener");
        es.put("tab_text", "Texto");
        es.put("tab_style", "Estilo");
        es.put("tab_font", "Fuente");
        es.put("tab_export", "Exportar");
        es.put("export_mp4", "Guardar MP4 en Galería");
        es.put("copy_srt", "Copiar SRT");
        es.put("share_srt", "Compartir SRT");
        es.put("status_idle", "Elige un video para empezar");
        es.put("status_ready_video", "Video listo — pulsa Crear Subtítulos");
        es.put("status_extracting", "Extrayendo audio");
        es.put("status_loading", "Cargando modelo");
        es.put("status_transcribing", "Transcribiendo audio");
        es.put("status_restored", "Proyecto anterior restaurado");
        es.put("empty_stage_title", "Toca para Elegir Video");
        es.put("empty_stage_sub", "100% sin conexión • Rápido • Gratis");
        es.put("empty_lines", "Aún no hay subtítulos.\nPulsa Crear Subtítulos.");
        es.put("models_title", "Idioma del Video");
        es.put("ui_lang_title", "Idioma de la App");
        es.put("badge_free", "GRATIS • Código Abierto");
        es.put("installed", "Listo");
        es.put("download", "Descargar");
        es.put("downloading", "Descargando...");
        es.put("about_title", "BabaRamin Sub");
        es.put("sync_on", "Sincronización por palabra: SÍ");
        es.put("sync_off", "Sincronización por palabra: NO");
        es.put("size_label", "Tamaño del Texto");
        es.put("pos_label", "Posición Vertical");
        es.put("color_label", "Color del Texto");
        es.put("fonts_label", "Fuentes (26)");
        es.put("presets_label", "Estilos (22)");
        es.put("quality_label", "Calidad de Exportación");
        es.put("export_ready", "Audio original y sincronización preservados");
        es.put("edit", "Editar");
        es.put("theme_title", "Tema");
        DICT.put("es", es);

        Map<String, String> ru = new HashMap<>();
        ru.put("app_title", "BabaRamin Sub");
        ru.put("pick_video", "Выбрать видео");
        ru.put("new_video", "Новое видео");
        ru.put("generate", "Создать субтитры");
        ru.put("cancel", "Стоп");
        ru.put("tab_text", "Текст");
        ru.put("tab_style", "Стили");
        ru.put("tab_font", "Шрифт");
        ru.put("tab_export", "Экспорт");
        ru.put("export_mp4", "Сохранить MP4 в галерею");
        ru.put("copy_srt", "Копировать SRT");
        ru.put("share_srt", "Поделиться SRT");
        ru.put("status_idle", "Выберите видео для начала");
        ru.put("status_ready_video", "Видео готово — нажмите Создать субтитры");
        ru.put("status_extracting", "Извлечение аудио");
        ru.put("status_loading", "Загрузка модели");
        ru.put("status_transcribing", "Распознавание речи");
        ru.put("status_restored", "Предыдущий проект восстановлен");
        ru.put("empty_stage_title", "Нажмите, чтобы выбрать видео");
        ru.put("empty_stage_sub", "100% офлайн • Быстро • Бесплатно");
        ru.put("empty_lines", "Субтитров пока нет.\nНажмите Создать субтитры.");
        ru.put("models_title", "Язык видео");
        ru.put("ui_lang_title", "Язык приложения");
        ru.put("badge_free", "БЕСПЛАТНО • Open Source");
        ru.put("installed", "Готово");
        ru.put("download", "Скачать");
        ru.put("downloading", "Загрузка...");
        ru.put("about_title", "BabaRamin Sub");
        ru.put("sync_on", "Синхронизация по словам: ВКЛ");
        ru.put("sync_off", "Синхронизация по словам: ВЫКЛ");
        ru.put("size_label", "Размер текста");
        ru.put("pos_label", "Позиция по вертикали");
        ru.put("color_label", "Цвет текста");
        ru.put("fonts_label", "Шрифты (26)");
        ru.put("presets_label", "Стили (22)");
        ru.put("quality_label", "Качество экспорта");
        ru.put("export_ready", "Оригинальный звук и тайминг сохраняются");
        ru.put("edit", "Изменить");
        ru.put("theme_title", "Тема");
        DICT.put("ru", ru);
    }

    public static String getUiLang(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String saved = sp.getString(KEY_UI_LANG, null);
        if (saved != null && DICT.containsKey(saved)) return saved;
        return "fa";
    }

    public static void setUiLang(Context ctx, String code) {
        if (!DICT.containsKey(code)) code = "fa";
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
