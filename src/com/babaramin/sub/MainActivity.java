package com.babaramin.sub;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

public class MainActivity extends Activity {
    private static final int REQ_PICK_VIDEO = 4001;

    private static final int C_BG = Color.parseColor("#0A0D14");
    private static final int C_SURFACE = Color.parseColor("#131823");
    private static final int C_CARD = Color.parseColor("#1B2232");
    private static final int C_BORDER = Color.parseColor("#2A344B");
    private static final int C_GOLD = Color.parseColor("#F5C428");
    private static final int C_BLUE = Color.parseColor("#38BDF8");
    private static final int C_GREEN = Color.parseColor("#16A34A");
    private static final int C_TEXT = Color.parseColor("#F8FAFC");
    private static final int C_MUTED = Color.parseColor("#94A3B8");

    private BillingManager billing;
    private String loadedModelFileName = "";
    private TextView btnLang;
    private StyleConfig style = new StyleConfig();
    private List<SubtitleLine> lines = new ArrayList<>();

    private Typeface uiRegular, uiBold;
    private Map<StyleConfig.FontChoice, Typeface> subFonts = new HashMap<>();

    private FrameLayout videoStage, tabContent;
    private VideoView videoView;
    private SubtitleOverlayView overlayView;
    private TextView timeLabel, playBtn, expandBtn, statusBanner, badgeText;
    private SeekBar videoSeek;
    private ProgressBar exportProgress;

    // 4 CapCut-style tabs
    private View panelLines, panelPresets, panelFonts, panelExport;
    private TextView tabLines, tabPresets, tabFonts, tabExport;
    private LinearLayout linesContainer;
    private TextView btnRunAsr, btnExportMp4, exportStatusText, quotaInfoText;
    private TextView btnSyncToggle, sizeValLabel, posValLabel;

    // Active state visuals
    private Map<StyleConfig.CaptionPreset, View> presetCards = new HashMap<>();
    private Map<StyleConfig.FontChoice, TextView> fontCards = new HashMap<>();
    private Map<StyleConfig.QualityMode, TextView> qualChips = new HashMap<>();
    private Map<Integer, View> colorSwatches = new HashMap<>();

    private Uri selectedVideoUri = null;
    private double videoDurationSec = 0.0;
    private int srcVideoW = 9, srcVideoH = 16;
    private boolean expandedPreview = false;
    private long nativeHandle = 0;
    private boolean userSeeking = false;
    private int activeTab = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            double sec = 0.0;
            if (videoView != null && selectedVideoUri != null) {
                int posMs = videoView.getCurrentPosition();
                int durMs = videoView.getDuration();
                sec = posMs / 1000.0;
                if (durMs > 0) {
                    if (!userSeeking) {
                        videoSeek.setMax(durMs);
                        videoSeek.setProgress(posMs);
                    }
                    timeLabel.setText(SubtitleLine.fmtShort(sec) + " / " + SubtitleLine.fmtShort(durMs / 1000.0));
                }
                playBtn.setText(videoView.isPlaying() ? "⏸" : "▶");
            }
            boolean showSample = (activeTab == 1 || activeTab == 2) && (videoView == null || !videoView.isPlaying());
            if (overlayView != null) {
                overlayView.update(lines, style, currentSubFont(), sec, showSample);
            }
            handler.postDelayed(this, 45);
        }
    };

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(C_BG);
        getWindow().setNavigationBarColor(C_BG);

        billing = new BillingManager(this);
        style.watermark = false;

        uiRegular = loadFont("fonts/Estedad-Medium.ttf", false);
        uiBold = loadFont("fonts/Estedad-Bold.ttf", false);
        for (StyleConfig.FontChoice fc : StyleConfig.FontChoice.values()) {
            subFonts.put(fc, loadFont(fc.assetPath, fc.isVariable));
        }

        buildUi();
        updateVideoStageSize();
        refreshAllVisualStates();
        switchTab(0);
        handler.post(ticker);
    }

    private Typeface loadFont(String path, boolean isVariable) {
        try {
            if (isVariable) {
                return new Typeface.Builder(getAssets(), path)
                        .setFontVariationSettings("'wght' 800")
                        .build();
            }
            return Typeface.createFromAsset(getAssets(), path);
        } catch (Exception e) {
            try { return Typeface.createFromAsset(getAssets(), path); }
            catch (Exception e2) { return Typeface.DEFAULT_BOLD; }
        }
    }

    private Typeface currentSubFont() {
        Typeface tf = subFonts.get(style.font);
        return tf != null ? tf : uiBold;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_BG);
        root.setLayoutDirection(I18n.isRtlUi(this) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

        // === TOP HEADER ===
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(12), dp(16), dp(8));

        TextView title = makeText(I18n.t(this, "app_title"), 17, C_TEXT, uiBold);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);

        btnLang = makeText("🌐", 13, C_TEXT, uiBold);
        btnLang.setGravity(Gravity.CENTER);
        btnLang.setPadding(dp(9), dp(5), dp(9), dp(5));
        btnLang.setBackground(roundRect(C_CARD, C_BORDER, 1, 13));
        LinearLayout.LayoutParams langLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28));
        langLp.setMarginEnd(dp(6));
        btnLang.setLayoutParams(langLp);
        btnLang.setOnClickListener(v -> showUiLanguageDialog());
        header.addView(btnLang);

        badgeText = makeText("", 11, C_GOLD, uiBold);
        badgeText.setPadding(dp(10), dp(5), dp(10), dp(5));
        badgeText.setOnClickListener(v -> showSpeechLanguageDialog());
        header.addView(badgeText);

        TextView infoBtn = makeText("i", 12, C_MUTED, uiBold);
        infoBtn.setGravity(Gravity.CENTER);
        infoBtn.setBackground(roundRect(C_CARD, C_BORDER, 1, 13));
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(dp(26), dp(26));
        infoLp.setMarginStart(dp(6));
        infoBtn.setLayoutParams(infoLp);
        infoBtn.setOnClickListener(v -> showAboutDialog());
        header.addView(infoBtn);
        root.addView(header);

        // === CLEAR LANGUAGE HINT BANNER ===
        android.content.SharedPreferences hintPrefs = getSharedPreferences("babaramin_global_ui", MODE_PRIVATE);
        if (!hintPrefs.getBoolean("lang_hint_dismissed", false)) {
            LinearLayout hintBar = new LinearLayout(this);
            hintBar.setOrientation(LinearLayout.HORIZONTAL);
            hintBar.setGravity(Gravity.CENTER_VERTICAL);
            hintBar.setPadding(dp(12), dp(6), dp(10), dp(6));
            hintBar.setBackground(roundRect(Color.parseColor("#1D1A36"), C_BORDER, 1, 10));
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hLp.setMargins(dp(12), 0, dp(12), dp(6));
            hintBar.setLayoutParams(hLp);

            String hintTxt = I18n.isRtlUi(this)
                    ? "برای تغییر زبان برنامه بزن روی 🌐 — برای تغییر زبان ویدیو بزن روی 🎙"
                    : "Tap 🌐 for App Language — Tap 🎙 for Video Speech Language";
            TextView hTv = makeText(hintTxt, 10, C_BLUE, uiBold);
            hTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            hintBar.addView(hTv);

            TextView closeHint = makeText("✕", 11, C_MUTED, uiBold);
            closeHint.setPadding(dp(8), dp(2), dp(4), dp(2));
            closeHint.setOnClickListener(v -> {
                hintBar.setVisibility(View.GONE);
                hintPrefs.edit().putBoolean("lang_hint_dismissed", true).apply();
            });
            hintBar.addView(closeHint);
            root.addView(hintBar);
        }

        // === VIDEO STAGE + TRUE WYSIWYG OVERLAY (ZERO BLACK SIDEBARS) ===
        LinearLayout stageWrap = new LinearLayout(this);
        stageWrap.setOrientation(LinearLayout.VERTICAL);
        stageWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        stageWrap.setPadding(dp(12), 0, dp(12), dp(4));

        videoStage = new FrameLayout(this);
        videoStage.setBackground(roundRect(Color.BLACK, C_BORDER, 1, 16));
        videoStage.setClipToOutline(true);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(dp(190), dp(330));
        stLp.gravity = Gravity.CENTER_HORIZONTAL;
        videoStage.setLayoutParams(stLp);

        videoView = new VideoView(this);
        videoStage.addView(videoView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));

        overlayView = new SubtitleOverlayView(this);
        videoStage.addView(overlayView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        videoStage.setOnClickListener(v -> togglePlay());
        stageWrap.addView(videoStage);

        // Player bar
        LinearLayout playerBar = new LinearLayout(this);
        playerBar.setOrientation(LinearLayout.HORIZONTAL);
        playerBar.setGravity(Gravity.CENTER_VERTICAL);
        playerBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        playerBar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        playerBar.setPadding(dp(4), dp(6), dp(4), dp(2));

        playBtn = makeText("▶", 13, C_BG, uiBold);
        playBtn.setGravity(Gravity.CENTER);
        playBtn.setBackground(roundRect(C_GOLD, 0, 0, 15));
        playBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(28)));
        playBtn.setOnClickListener(v -> togglePlay());
        playerBar.addView(playBtn);

        videoSeek = new SeekBar(this);
        videoSeek.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        videoSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser && selectedVideoUri != null) {
                    videoView.seekTo(p);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { userSeeking = true; }
            @Override public void onStopTrackingTouch(SeekBar sb) { userSeeking = false; }
        });
        playerBar.addView(videoSeek);

        timeLabel = makeText("00:00 / 00:00", 11, C_MUTED, uiRegular);
        timeLabel.setPadding(0, 0, dp(6), 0);
        playerBar.addView(timeLabel);

        expandBtn = makeText("⛶", 14, C_TEXT, uiBold);
        expandBtn.setGravity(Gravity.CENTER);
        expandBtn.setBackground(roundRect(C_CARD, C_BORDER, 1, 10));
        expandBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(32), dp(28)));
        expandBtn.setOnClickListener(v -> {
            expandedPreview = !expandedPreview;
            updateVideoStageSize();
        });
        playerBar.addView(expandBtn);
        stageWrap.addView(playerBar);

        statusBanner = makeText("یک ویدیوی فارسی از گالری انتخاب کن", 11, C_BLUE, uiRegular);
        statusBanner.setGravity(Gravity.CENTER);
        statusBanner.setPadding(dp(6), dp(1), dp(6), dp(4));
        stageWrap.addView(statusBanner);

        root.addView(stageWrap);

        // === 4-TAB CAPCUT BAR ===
        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackgroundColor(C_SURFACE);
        tabBar.setPadding(dp(8), dp(6), dp(8), dp(6));

        tabLines = makeTabBtn("📝 متن", 0);
        tabPresets = makeTabBtn("✨ طرح (۲۲)", 1);
        tabFonts = makeTabBtn("🔤 فونت (۲۶)", 2);
        tabExport = makeTabBtn("🎬 خروجی", 3);
        tabBar.addView(tabLines);
        tabBar.addView(tabPresets);
        tabBar.addView(tabFonts);
        tabBar.addView(tabExport);
        root.addView(tabBar);

        // === TAB CONTENT ===
        tabContent = new FrameLayout(this);
        tabContent.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        tabContent.setBackgroundColor(C_BG);

        panelLines = buildLinesPanel();
        panelPresets = buildPresetsPanel();
        panelFonts = buildFontsPanel();
        panelExport = buildExportPanel();

        tabContent.addView(panelLines);
        tabContent.addView(panelPresets);
        tabContent.addView(panelFonts);
        tabContent.addView(panelExport);
        root.addView(tabContent);

        setContentView(root);
    }

    private View buildLinesPanel() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(12), dp(10), dp(12), dp(8));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        aLp.bottomMargin = dp(8);
        actions.setLayoutParams(aLp);

        TextView btnPick = makePillBtn(I18n.t(this, "pick_video"), C_CARD, C_TEXT, C_BORDER);
        btnRunAsr = makePillBtn(I18n.t(this, "generate"), C_GOLD, C_BG, 0);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        half.setMargins(dp(4), 0, dp(4), 0);
        btnPick.setLayoutParams(half);
        btnRunAsr.setLayoutParams(half);
        btnPick.setOnClickListener(v -> pickVideo());
        btnRunAsr.setOnClickListener(v -> startTranscription());
        actions.addView(btnPick);
        actions.addView(btnRunAsr);
        wrap.addView(actions);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        linesContainer = new LinearLayout(this);
        linesContainer.setOrientation(LinearLayout.VERTICAL);
        sv.addView(linesContainer);
        wrap.addView(sv);

        renderLinesList();
        return wrap;
    }

    private View buildPresetsPanel() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(12), dp(10), dp(12), dp(18));

        // Real-time speech-synced word reveal toggle (ON by default!)
        btnSyncToggle = makePillBtn("", C_CARD, C_TEXT, C_BORDER);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        tLp.bottomMargin = dp(10);
        btnSyncToggle.setLayoutParams(tLp);
        btnSyncToggle.setOnClickListener(v -> {
            style.syncWordReveal = !style.syncWordReveal;
            refreshAllVisualStates();
        });
        col.addView(btnSyncToggle);

        col.addView(makeSectionLabel("۲۲ طرح و انیمیشن آماده شبیه کپ‌کات (لمس کن و زنده روی ویدیو ببین)"));

        // 2-column grid of all 22 presets
        StyleConfig.CaptionPreset[] all = StyleConfig.CaptionPreset.values();
        for (int i = 0; i < all.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = dp(8);
            row.setLayoutParams(rLp);

            row.addView(makePresetCard(all[i]));
            if (i + 1 < all.length) {
                row.addView(makePresetCard(all[i + 1]));
            } else {
                View spacer = new View(this);
                spacer.setLayoutParams(new LinearLayout.LayoutParams(0, dp(1), 1f));
                row.addView(spacer);
            }
            col.addView(row);
        }

        sv.addView(col);
        return sv;
    }

    private View makePresetCard(StyleConfig.CaptionPreset preset) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        card.setLayoutParams(lp);

        View dot = new View(this);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dp(10), dp(10));
        dLp.setMarginEnd(dp(8));
        dot.setLayoutParams(dLp);
        dot.setBackground(circleSwatch(Color.parseColor(preset.accentHex), false));
        card.addView(dot);

        TextView lbl = makeText(preset.label, 12, C_TEXT, uiBold);
        lbl.setSingleLine(true);
        card.addView(lbl);

        card.setOnClickListener(v -> {
            style.preset = preset;
            style.useCustomColor = false;
            refreshAllVisualStates();
        });
        presetCards.put(preset, card);
        return card;
    }

    private View buildFontsPanel() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(12), dp(8), dp(12), dp(18));

        // Sliders at top for quick live adjustment
        LinearLayout sizeHead = new LinearLayout(this);
        sizeHead.setOrientation(LinearLayout.HORIZONTAL);
        TextView sLbl = makeSectionLabel("اندازه متن");
        sLbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sizeValLabel = makeText("22", 12, C_GOLD, uiBold);
        sizeValLabel.setPadding(0, dp(8), 0, dp(2));
        sizeHead.addView(sLbl);
        sizeHead.addView(sizeValLabel);
        col.addView(sizeHead);

        SeekBar sizeSeek = new SeekBar(this);
        sizeSeek.setMax(20);
        sizeSeek.setProgress((int) (style.textSizeSp - 14));
        sizeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                style.textSizeSp = 14 + p;
                sizeValLabel.setText(String.valueOf((int) style.textSizeSp));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        col.addView(sizeSeek);

        LinearLayout posHead = new LinearLayout(this);
        posHead.setOrientation(LinearLayout.HORIZONTAL);
        TextView pLbl = makeSectionLabel("ارتفاع زیرنویس (بالا / پایین)");
        pLbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        posValLabel = makeText("78%", 12, C_GOLD, uiBold);
        posValLabel.setPadding(0, dp(8), 0, dp(2));
        posHead.addView(pLbl);
        posHead.addView(posValLabel);
        col.addView(posHead);

        SeekBar posSeek = new SeekBar(this);
        posSeek.setMax(73);
        posSeek.setProgress(Math.round(style.verticalPos * 100f) - 15);
        posSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                int pct = 15 + p;
                style.verticalPos = pct / 100f;
                posValLabel.setText(pct + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        col.addView(posSeek);

        // Color swatches
        col.addView(makeSectionLabel("رنگ دلخواه متن"));
        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        colorRow.setPadding(0, dp(2), 0, dp(8));
        int[] palette = {
                Color.WHITE,
                Color.parseColor("#F5C428"),
                Color.parseColor("#38BDF8"),
                Color.parseColor("#A3E635"),
                Color.parseColor("#FB7185"),
                Color.parseColor("#C084FC"),
                Color.parseColor("#111827")
        };
        for (int colVal : palette) {
            View sw = new View(this);
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(30), dp(30));
            swLp.setMargins(dp(5), 0, dp(5), 0);
            sw.setLayoutParams(swLp);
            sw.setOnClickListener(v -> {
                style.customTextColor = colVal;
                style.useCustomColor = true;
                refreshAllVisualStates();
            });
            colorSwatches.put(colVal, sw);
            colorRow.addView(sw);
        }
        col.addView(colorRow);

        // 2-column grid of ALL 26 Persian fonts (each rendered in its own real font!)
        col.addView(makeSectionLabel("۲۶ فونت فارسی (هر فونت با شکل واقعی خودش)"));
        StyleConfig.FontChoice[] fonts = StyleConfig.FontChoice.values();
        for (int i = 0; i < fonts.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = dp(8);
            row.setLayoutParams(rLp);

            row.addView(makeFontCard(fonts[i]));
            if (i + 1 < fonts.length) {
                row.addView(makeFontCard(fonts[i + 1]));
            }
            col.addView(row);
        }

        sv.addView(col);
        return sv;
    }

    private TextView makeFontCard(StyleConfig.FontChoice fc) {
        TextView tv = makeText(fc.label, 14, C_TEXT, subFonts.get(fc));
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(8), dp(8), dp(8), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> {
            style.font = fc;
            refreshAllVisualStates();
        });
        fontCards.put(fc, tv);
        return tv;
    }

    private View buildExportPanel() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(12), dp(14), dp(18));

        col.addView(makeSectionLabel("کیفیت خروجی (شتاب‌دهنده GPU سخت‌افزاری)"));
        LinearLayout qRow = new LinearLayout(this);
        qRow.setOrientation(LinearLayout.HORIZONTAL);
        for (StyleConfig.QualityMode qm : StyleConfig.QualityMode.values()) {
            TextView chip = makeText(qm.label, 13, C_TEXT, uiBold);
            chip.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            lp.setMargins(dp(4), 0, dp(4), 0);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                style.quality = qm;
                refreshAllVisualStates();
            });
            qualChips.put(qm, chip);
            qRow.addView(chip);
        }
        col.addView(qRow);

        exportProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        exportProgress.setMax(100);
        exportProgress.setProgress(0);
        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(10));
        prLp.topMargin = dp(16);
        prLp.bottomMargin = dp(6);
        exportProgress.setLayoutParams(prLp);
        col.addView(exportProgress);

        exportStatusText = makeText("آماده خروجی — صدای اصلی و زمان ویدیو ۱۰۰٪ هماهنگ", 12, C_MUTED, uiRegular);
        exportStatusText.setGravity(Gravity.CENTER);
        exportStatusText.setPadding(0, 0, 0, dp(12));
        col.addView(exportStatusText);

        btnExportMp4 = makePillBtn("🎬 ذخیره ویدیو با زیرنویس در گالری (MP4)", C_GREEN, Color.WHITE, 0);
        LinearLayout.LayoutParams exLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        exLp.bottomMargin = dp(10);
        btnExportMp4.setLayoutParams(exLp);
        btnExportMp4.setOnClickListener(v -> startExportMp4());
        col.addView(btnExportMp4);

        LinearLayout srtRow = new LinearLayout(this);
        srtRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        srLp.bottomMargin = dp(14);
        srtRow.setLayoutParams(srLp);

        TextView btnCopy = makePillBtn("📋 کپی SRT", C_CARD, C_TEXT, C_BORDER);
        TextView btnShare = makePillBtn("📤 اشتراک SRT", C_CARD, C_TEXT, C_BORDER);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        half.setMargins(dp(4), 0, dp(4), 0);
        btnCopy.setLayoutParams(half);
        btnShare.setLayoutParams(half);
        btnCopy.setOnClickListener(v -> copySrt());
        btnShare.setOnClickListener(v -> shareSrt());
        srtRow.addView(btnCopy);
        srtRow.addView(btnShare);
        col.addView(srtRow);

        LinearLayout qCard = new LinearLayout(this);
        qCard.setOrientation(LinearLayout.VERTICAL);
        qCard.setBackground(roundRect(C_SURFACE, C_BORDER, 1, 16));
        qCard.setPadding(dp(14), dp(12), dp(14), dp(12));

        quotaInfoText = makeText("", 12, C_TEXT, uiRegular);
        quotaInfoText.setPadding(0, 0, 0, dp(8));
        qCard.addView(quotaInfoText);

        LinearLayout twoBtns = new LinearLayout(this);
        twoBtns.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnUiL = makePillBtn("🌐 " + I18n.t(this, "ui_lang_title"), C_CARD, C_TEXT, C_BORDER);
        TextView btnAsrL = makePillBtn("🎙 " + I18n.t(this, "models_title"), C_GOLD, C_BG, 0);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        hlp.setMargins(dp(3), 0, dp(3), 0);
        btnUiL.setLayoutParams(hlp);
        btnAsrL.setLayoutParams(hlp);
        btnUiL.setOnClickListener(v -> showUiLanguageDialog());
        btnAsrL.setOnClickListener(v -> showSpeechLanguageDialog());
        twoBtns.addView(btnUiL);
        twoBtns.addView(btnAsrL);
        qCard.addView(twoBtns);
        col.addView(qCard);

        sv.addView(col);
        return sv;
    }

    private void switchTab(int idx) {
        activeTab = idx;
        panelLines.setVisibility(idx == 0 ? View.VISIBLE : View.GONE);
        panelPresets.setVisibility(idx == 1 ? View.VISIBLE : View.GONE);
        panelFonts.setVisibility(idx == 2 ? View.VISIBLE : View.GONE);
        panelExport.setVisibility(idx == 3 ? View.VISIBLE : View.GONE);

        styleTabBtn(tabLines, idx == 0);
        styleTabBtn(tabPresets, idx == 1);
        styleTabBtn(tabFonts, idx == 2);
        styleTabBtn(tabExport, idx == 3);
        if (expandedPreview) {
            expandedPreview = false;
            updateVideoStageSize();
        }
    }

    private void updateVideoStageSize() {
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int maxW = dm.widthPixels - dp(expandedPreview ? 16 : 24);
        int maxH = Math.round(dm.heightPixels * (expandedPreview ? 0.72f : 0.39f));

        float ar = (float) Math.max(1, srcVideoW) / Math.max(1, srcVideoH);
        int fitH = maxH;
        int fitW = Math.round(fitH * ar);
        if (fitW > maxW) {
            fitW = maxW;
            fitH = Math.round(fitW / ar);
        }
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) videoStage.getLayoutParams();
        lp.width = Math.max(dp(120), fitW);
        lp.height = Math.max(dp(140), fitH);
        videoStage.setLayoutParams(lp);
        tabContent.setVisibility(expandedPreview ? View.GONE : View.VISIBLE);
        if (expandBtn != null) {
            expandBtn.setText(expandedPreview ? "✕" : "⛶");
            expandBtn.setTextColor(expandedPreview ? C_BG : C_TEXT);
            expandBtn.setBackground(roundRect(expandedPreview ? C_GOLD : C_CARD, C_BORDER, 1, 10));
        }
    }

    private void styleTabBtn(TextView tv, boolean active) {
        tv.setTextColor(active ? C_BG : C_MUTED);
        tv.setBackground(roundRect(active ? C_GOLD : Color.TRANSPARENT, 0, 0, 11));
    }

    private void refreshAllVisualStates() {
        style.watermark = false;
        ModelCatalog.LangPack activeLp = ModelCatalog.findByCode(ModelCatalog.getSelectedLang(this));
        badgeText.setText("🎙 " + activeLp.flag + " " + activeLp.langCode.toUpperCase(Locale.US));
        badgeText.setTextColor(C_BG);
        badgeText.setBackground(roundRect(C_GOLD, 0, 0, 14));
        quotaInfoText.setText(I18n.t(this, "badge_free") + " • " + activeLp.displayLabel());

        if (style.syncWordReveal) {
            btnSyncToggle.setText("✅ نمایش دقیق هم‌زمان با صدا (کلمه زودتر ظاهر نمی‌شه)");
            btnSyncToggle.setTextColor(C_BG);
            btnSyncToggle.setBackground(roundRect(C_BLUE, C_BLUE, 1, 12));
        } else {
            btnSyncToggle.setText("⬜ نمایش یکجای کل خط (کلیک برای حالت هم‌زمان با صدا)");
            btnSyncToggle.setTextColor(C_TEXT);
            btnSyncToggle.setBackground(roundRect(C_CARD, C_BORDER, 1, 12));
        }

        for (Map.Entry<StyleConfig.CaptionPreset, View> e : presetCards.entrySet()) {
            boolean sel = (e.getKey() == style.preset);
            e.getValue().setBackground(roundRect(sel ? Color.parseColor("#282414") : C_SURFACE,
                    sel ? C_GOLD : C_BORDER, sel ? 2 : 1, 12));
        }
        for (Map.Entry<StyleConfig.FontChoice, TextView> e : fontCards.entrySet()) {
            boolean sel = (e.getKey() == style.font);
            e.getValue().setTextColor(sel ? C_BG : C_TEXT);
            e.getValue().setBackground(roundRect(sel ? C_GOLD : C_SURFACE,
                    sel ? C_GOLD : C_BORDER, 1, 12));
        }
        for (Map.Entry<StyleConfig.QualityMode, TextView> e : qualChips.entrySet()) {
            boolean sel = (e.getKey() == style.quality);
            e.getValue().setTextColor(sel ? C_BG : C_TEXT);
            e.getValue().setBackground(roundRect(sel ? C_GOLD : C_CARD, sel ? C_GOLD : C_BORDER, 1, 12));
        }
        for (Map.Entry<Integer, View> e : colorSwatches.entrySet()) {
            boolean sel = style.useCustomColor && (e.getKey() == style.customTextColor);
            e.getValue().setBackground(circleSwatch(e.getKey(), sel));
        }
    }

    private void togglePlay() {
        if (selectedVideoUri == null) {
            pickVideo();
            return;
        }
        if (videoView.isPlaying()) videoView.pause();
        else videoView.start();
    }

    private void pickVideo() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("video/*");
        startActivityForResult(i, REQ_PICK_VIDEO);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_VIDEO && resultCode == RESULT_OK && data != null) {
            selectedVideoUri = data.getData();
            lines.clear();
            videoView.setVideoURI(selectedVideoUri);
            videoView.setOnPreparedListener(mp -> {
                videoDurationSec = mp.getDuration() / 1000.0;
                if (mp.getVideoWidth() > 0 && mp.getVideoHeight() > 0) {
                    srcVideoW = mp.getVideoWidth();
                    srcVideoH = mp.getVideoHeight();
                    updateVideoStageSize();
                }
                videoSeek.setMax(mp.getDuration());
                videoView.seekTo(120);
                statusBanner.setText(String.format(Locale.US, "%s (%.0fs)", I18n.t(this, "generate"), videoDurationSec));
            });
            renderLinesList();
            switchTab(0);
        }
    }

    private void startTranscription() {
        if (selectedVideoUri == null) {
            Toast.makeText(this, I18n.t(this, "pick_video"), Toast.LENGTH_SHORT).show();
            return;
        }
        ModelCatalog.LangPack lp = ModelCatalog.findByCode(ModelCatalog.getSelectedLang(this));
        if (!ModelCatalog.isAvailableOffline(this, lp)) {
            showSpeechLanguageDialog();
            Toast.makeText(this, I18n.t(this, "download") + ": " + lp.nativeName + " (~" + lp.sizeMb + " MB)", Toast.LENGTH_LONG).show();
            return;
        }
        btnRunAsr.setEnabled(false);
        statusBanner.setText(I18n.t(this, "status_loading") + " (" + lp.flag + " " + lp.langCode + ")");

        new Thread(() -> {
            try {
                File vadOut = ensureAsset("silero_vad.onnx.gz", "silero_vad.onnx");
                File modelOut;
                String baseName = lp.fileName.replace(".gz", "");
                if (lp.bundled) {
                    modelOut = ensureAsset(lp.fileName, baseName);
                } else {
                    File gzFile = ModelCatalog.getModelFile(this, lp);
                    modelOut = ensureDecompressedFile(gzFile, new File(getFilesDir(), baseName));
                }
                if (nativeHandle == 0 || !lp.fileName.equals(loadedModelFileName)) {
                    if (nativeHandle != 0) {
                        TinyAsrNative.nativeFree(nativeHandle);
                        nativeHandle = 0;
                    }
                    nativeHandle = TinyAsrNative.nativeLoad(modelOut.getAbsolutePath(), vadOut.getAbsolutePath());
                    if (nativeHandle == 0) throw new RuntimeException("Model load failed: " + lp.fileName);
                    loadedModelFileName = lp.fileName;
                }
                runOnUiThread(() -> statusBanner.setText(I18n.t(this, "status_extracting")));
                float[] pcm = AudioExtractor.extract16kMonoFloat(this, selectedVideoUri);
                double audioSec = pcm.length / 16000.0;
                videoDurationSec = Math.max(videoDurationSec, audioSec);

                long t1 = System.currentTimeMillis();
                String json = TinyAsrNative.nativeTranscribe(nativeHandle, lp.langCode, pcm);
                long t2 = System.currentTimeMillis();

                JSONArray arr = new JSONArray(json);
                List<SubtitleLine.WordTiming> rawWords = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    String w = o.getString("text").trim();
                    if (w.isEmpty()) continue;
                    double s = o.getDouble("start");
                    double e = o.getDouble("end");
                    rawWords.add(new SubtitleLine.WordTiming(w, s, e));
                }

                // Smart pause-aware + Persian-grammar-aware phrase grouping!
                List<SubtitleLine> smartLines = SmartSegmenter.segment(rawWords);

                double decodeSec = (t2 - t1) / 1000.0;
                double speed = decodeSec > 0 ? audioSec / decodeSec : 0;
                runOnUiThread(() -> {
                    lines = smartLines;
                    renderLinesList();
                    statusBanner.setText(String.format(Locale.US,
                            "تموم شد! %d جمله هوشمند در %.2f ثانیه (%.0fx سریع‌تر)", lines.size(), decodeSec, speed));
                    btnRunAsr.setEnabled(true);
                    videoView.seekTo(0);
                    videoView.start();
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    statusBanner.setText("خطا: " + ex.getMessage());
                    btnRunAsr.setEnabled(true);
                });
            }
        }).start();
    }

    private void renderLinesList() {
        linesContainer.removeAllViews();
        if (lines.isEmpty()) {
            TextView empty = makeText("۱. ویدیو رو انتخاب کن\n۲. «ساخت زیرنویس هوشمند» رو بزن\n۳. از ۲۲ طرح کپ‌کات و ۲۶ فونت فارسی انتخاب کن!", 13, C_MUTED, uiRegular);
            empty.setGravity(Gravity.CENTER);
            empty.setLineSpacing(dp(6), 1f);
            empty.setPadding(dp(16), dp(24), dp(16), dp(16));
            linesContainer.addView(empty);
            return;
        }
        for (int i = 0; i < lines.size(); i++) {
            final int idx = i;
            SubtitleLine l = lines.get(i);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(roundRect(C_SURFACE, C_BORDER, 1, 13));
            card.setPadding(dp(12), dp(9), dp(12), dp(9));
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.bottomMargin = dp(7);
            card.setLayoutParams(cLp);

            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            TextView timePill = makeText(SubtitleLine.fmtShort(l.start) + "  ←  " + SubtitleLine.fmtShort(l.end), 11, C_GOLD, uiBold);
            timePill.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView editHint = makeText("ویرایش ✎", 11, C_BLUE, uiRegular);
            topRow.addView(timePill);
            topRow.addView(editHint);
            card.addView(topRow);

            TextView txt = makeText(l.text, 14, C_TEXT, uiBold);
            txt.setPadding(0, dp(3), 0, 0);
            card.addView(txt);

            card.setOnClickListener(v -> showEditLineDialog(idx));
            linesContainer.addView(card);
        }
    }

    private void showEditLineDialog(int idx) {
        SubtitleLine l = lines.get(idx);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(6));

        EditText et = new EditText(this);
        et.setText(l.text);
        et.setTypeface(uiRegular);
        box.addView(et);

        new AlertDialog.Builder(this)
                .setTitle("ویرایش جمله " + (idx + 1))
                .setView(box)
                .setPositiveButton("ذخیره", (d, w) -> {
                    l.text = et.getText().toString().trim();
                    l.rebuildEstimatedWords();
                    renderLinesList();
                })
                .setNeutralButton("تقسیم خط", (d, w) -> {
                    String[] parts = et.getText().toString().trim().split("\\s+");
                    if (parts.length >= 2) {
                        int mid = parts.length / 2;
                        StringBuilder a = new StringBuilder(), c = new StringBuilder();
                        for (int k = 0; k < parts.length; k++) {
                            if (k < mid) { if (a.length() > 0) a.append(" "); a.append(parts[k]); }
                            else { if (c.length() > 0) c.append(" "); c.append(parts[k]); }
                        }
                        double mTime = (l.start + l.end) / 2.0;
                        double oldEnd = l.end;
                        l.text = a.toString();
                        l.end = mTime;
                        l.rebuildEstimatedWords();
                        SubtitleLine second = new SubtitleLine(c.toString(), mTime, oldEnd);
                        second.rebuildEstimatedWords();
                        lines.add(idx + 1, second);
                        renderLinesList();
                    }
                })
                .setNegativeButton("ادغام با بعدی", (d, w) -> {
                    if (idx + 1 < lines.size()) {
                        SubtitleLine next = lines.get(idx + 1);
                        l.text = l.text + " " + next.text;
                        l.end = next.end;
                        l.words.addAll(next.words);
                        lines.remove(idx + 1);
                        renderLinesList();
                    }
                })
                .show();
    }

    private void startExportMp4() {
        if (selectedVideoUri == null || lines.isEmpty()) {
            Toast.makeText(this, "اول ویدیو رو انتخاب و زیرنویس بساز", Toast.LENGTH_SHORT).show();
            return;
        }
        if (videoView.isPlaying()) videoView.pause();
        btnExportMp4.setEnabled(false);
        exportProgress.setProgress(2);
        exportStatusText.setText("GPU rendering...");
        style.watermark = false;

        new Thread(() -> {
            try {
                long t0 = System.currentTimeMillis();
                String saved = VideoExporter.exportMp4WithSubtitles(
                        this, selectedVideoUri, lines, style, currentSubFont(), videoDurationSec,
                        (pct, label) -> runOnUiThread(() -> {
                            exportProgress.setProgress(pct);
                            exportStatusText.setText(label);
                            statusBanner.setText(label);
                        })
                );
                double sec = (System.currentTimeMillis() - t0) / 1000.0;
                runOnUiThread(() -> {
                    refreshAllVisualStates();
                    btnExportMp4.setEnabled(true);
                    exportProgress.setProgress(100);
                    String msg = String.format(Locale.US, "Done in %.1fs ✅ %s", sec, saved);
                    exportStatusText.setText(msg);
                    statusBanner.setText(msg);
                    Toast.makeText(this, "Saved MP4 to Gallery! 🎬✅", Toast.LENGTH_LONG).show();
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    btnExportMp4.setEnabled(true);
                    exportStatusText.setText("Export error: " + ex.getMessage());
                    statusBanner.setText("Export error: " + ex.getMessage());
                });
            }
        }).start();
    }

    private void showUiLanguageDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(12));
        box.setBackgroundColor(C_SURFACE);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("🌐 " + I18n.t(this, "ui_lang_title"))
                .setView(box)
                .setNegativeButton("OK", null)
                .create();

        String curUi = I18n.getUiLang(this);
        for (int i = 0; i < I18n.SUPPORTED.length; i++) {
            final String code = I18n.SUPPORTED[i];
            boolean active = code.equals(curUi);
            TextView btn = makePillBtn(I18n.SUPPORTED_LABELS[i] + (active ? "  ✓" : ""),
                    active ? C_GOLD : C_CARD, active ? C_BG : C_TEXT, active ? 0 : C_BORDER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
            lp.bottomMargin = dp(7);
            btn.setLayoutParams(lp);
            btn.setOnClickListener(v -> {
                I18n.setUiLang(this, code);
                dialog.dismiss();
                recreate();
            });
            box.addView(btn);
        }
        dialog.show();
    }

    private void showSpeechLanguageDialog() {
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(16), dp(12));
        box.setBackgroundColor(C_SURFACE);
        sv.addView(box);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("🎙 " + I18n.t(this, "models_title"))
                .setView(sv)
                .setNegativeButton("OK", null)
                .create();

        String curAsr = ModelCatalog.getSelectedLang(this);

        for (final ModelCatalog.LangPack lp : ModelCatalog.ALL) {
            final boolean ready = ModelCatalog.isAvailableOffline(this, lp);
            final boolean active = lp.langCode.equalsIgnoreCase(curAsr);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            row.setBackground(roundRect(active ? Color.parseColor("#2A2411") : C_CARD,
                    active ? C_GOLD : C_BORDER, active ? 2 : 1, 12));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = dp(6);
            row.setLayoutParams(rLp);

            TextView label = makeText(lp.displayLabel(), 12, active ? C_GOLD : C_TEXT, uiBold);
            label.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(label);

            final TextView actionBtn = makePillBtn(
                    active ? "✓ Active" : (ready ? I18n.t(this, "installed") : ("⬇ " + lp.sizeMb + " MB")),
                    active ? C_GOLD : (ready ? Color.parseColor("#132A2E") : C_CARD),
                    active ? C_BG : (ready ? C_BLUE : C_TEXT),
                    active ? 0 : C_BORDER);
            actionBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            actionBtn.setPadding(dp(8), dp(5), dp(8), dp(5));
            row.addView(actionBtn);

            View.OnClickListener pickOrDownload = v -> {
                if (ModelCatalog.isAvailableOffline(this, lp)) {
                    ModelCatalog.setSelectedLang(this, lp.langCode);
                    refreshAllVisualStates();
                    Toast.makeText(this, lp.flag + " " + lp.nativeName + " ✓", Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                } else {
                    actionBtn.setEnabled(false);
                    actionBtn.setText(I18n.t(this, "downloading"));
                    ModelCatalog.downloadModel(this, lp, new ModelCatalog.DownloadListener() {
                        @Override
                        public void onProgress(int percent, long downloadedBytes, long totalBytes) {
                            runOnUiThread(() -> actionBtn.setText(percent + "%"));
                        }
                        @Override
                        public void onComplete(File modelFile) {
                            runOnUiThread(() -> {
                                ModelCatalog.setSelectedLang(MainActivity.this, lp.langCode);
                                refreshAllVisualStates();
                                Toast.makeText(MainActivity.this, lp.flag + " " + lp.nativeName + " — " + I18n.t(MainActivity.this, "installed") + " ✅", Toast.LENGTH_LONG).show();
                                dialog.dismiss();
                            });
                        }
                        @Override
                        public void onError(String message) {
                            runOnUiThread(() -> {
                                actionBtn.setEnabled(true);
                                actionBtn.setText("Retry");
                                Toast.makeText(MainActivity.this, "Download error: " + message, Toast.LENGTH_LONG).show();
                            });
                        }
                    });
                }
            };
            row.setOnClickListener(pickOrDownload);
            actionBtn.setOnClickListener(pickOrDownload);
            box.addView(row);
        }

        dialog.show();
    }

    private void showAboutDialog() {
        new AlertDialog.Builder(this)
                .setTitle(I18n.t(this, "about_title"))
                .setMessage("Version 1.0-global (Free & Unlimited • Open Source GPL-3.0)\n"
                        + "• 22 CapCut-style animated caption presets\n"
                        + "• 26 real Persian & modern fonts\n"
                        + "• Pre-bundled: Persian (fa) + English/Spanish/Italian/Portuguese\n"
                        + "• Download 50+ additional languages on demand (100% offline after download)\n"
                        + "• GPU-accelerated MP4 export & SRT sharing\n\n"
                        + "Powered by TelegramMessenger/TinyASR (GPL-3.0) & Silero VAD (MIT).\n"
                        + "huggingface.co/TelegramMessenger/TinyASR")
                .setPositiveButton("OK", null)
                .show();
    }

    private String buildSrtString() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            SubtitleLine l = lines.get(i);
            sb.append(i + 1).append("\n")
              .append(SubtitleLine.fmtSrt(l.start)).append(" --> ").append(SubtitleLine.fmtSrt(l.end)).append("\n")
              .append(l.text).append("\n\n");
        }
        return sb.toString();
    }

    private void copySrt() {
        if (lines.isEmpty()) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("BabaRamin SRT", buildSrtString()));
        Toast.makeText(this, "زیرنویس SRT کپی شد ✅", Toast.LENGTH_SHORT).show();
    }

    private void shareSrt() {
        if (lines.isEmpty()) return;
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, buildSrtString());
        startActivity(Intent.createChooser(i, "اشتراک‌گذاری زیرنویس SRT"));
    }

    private File ensureAsset(String assetName, String outName) throws Exception {
        File out = new File(getFilesDir(), outName);
        if (out.exists() && out.length() > 1000) return out;
        File tmp = new File(getFilesDir(), outName + ".tmp");
        try (InputStream is = getAssets().open(assetName);
             GZIPInputStream gis = new GZIPInputStream(is);
             FileOutputStream fos = new FileOutputStream(tmp)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = gis.read(buf)) > 0) fos.write(buf, 0, n);
        }
        tmp.renameTo(out);
        return out;
    }

    private File ensureDecompressedFile(File gzFile, File out) throws Exception {
        if (out.exists() && out.length() > 1000) return out;
        File tmp = new File(out.getParentFile(), out.getName() + ".tmp");
        try (InputStream is = new java.io.FileInputStream(gzFile);
             GZIPInputStream gis = new GZIPInputStream(is);
             FileOutputStream fos = new FileOutputStream(tmp)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = gis.read(buf)) > 0) fos.write(buf, 0, n);
        }
        if (out.exists()) out.delete();
        tmp.renameTo(out);
        return out;
    }

    private TextView makeText(String txt, float sp, int color, Typeface tf) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        tv.setTypeface(tf);
        tv.setIncludeFontPadding(false);
        return tv;
    }

    private TextView makeSectionLabel(String txt) {
        TextView tv = makeText(txt, 11, C_MUTED, uiBold);
        tv.setPadding(0, dp(8), 0, dp(6));
        return tv;
    }

    private TextView makeTabBtn(String txt, int idx) {
        TextView tv = makeText(txt, 11, C_MUTED, uiBold);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(4), dp(9), dp(4), dp(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> switchTab(idx));
        return tv;
    }

    private TextView makePillBtn(String txt, int bg, int fg, int stroke) {
        TextView tv = makeText(txt, 12, fg, uiBold);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(10), dp(8), dp(10), dp(8));
        tv.setBackground(roundRect(bg, stroke, stroke != 0 ? 1 : 0, 12));
        return tv;
    }

    private GradientDrawable roundRect(int fill, int stroke, int strokeDp, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0 && stroke != 0) d.setStroke(dp(strokeDp), stroke);
        return d;
    }

    private GradientDrawable circleSwatch(int fill, boolean selected) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        d.setStroke(dp(selected ? 3 : 1), selected ? C_GOLD : C_BORDER);
        return d;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(ticker);
        if (nativeHandle != 0) {
            TinyAsrNative.nativeFree(nativeHandle);
            nativeHandle = 0;
        }
    }
}
