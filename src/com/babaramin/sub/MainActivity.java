package com.babaramin.sub;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;

public class MainActivity extends Activity {
    private static final int REQ_PICK_VIDEO = 4001;
    private static final int C_RED = Color.parseColor("#FF4D6D");

    private AppTheme.ThemeId theme;
    private BillingManager billing;
    private String loadedModelFileName = "";
    private StyleConfig style = new StyleConfig();
    private List<SubtitleLine> lines = new ArrayList<>();

    private Typeface uiRegular, uiBold;
    private final Map<StyleConfig.FontChoice, Typeface> subFonts = new HashMap<>();

    // Stage & Transport
    private FrameLayout videoStage, tabContent;
    private VideoView videoView;
    private SubtitleOverlayView overlayView;
    private LinearLayout emptyStageOverlay;
    private TextView timeLabel, playBtn, expandBtn, langPillBtn, themePillBtn;
    private SeekBar videoSeek;

    // Prominent Custom Neon Progress Card (ASR)
    private LinearLayout asrProgressCard;
    private TextView asrStageLabel, asrPctLabel, asrCancelBtn;
    private FrameLayout asrBarTrack;
    private View asrBarFill;
    private int currentAsrPct = 0;

    // Prominent Custom Neon Progress Bar (Export)
    private FrameLayout exportBarTrack;
    private View exportBarFill;
    private TextView exportPctLabel;
    private int currentExportPct = 0;

    // 4 Clean Studio Tabs
    private View panelLines, panelPresets, panelFonts, panelExport;
    private TextView tabLines, tabPresets, tabFonts, tabExport;
    private LinearLayout linesContainer;
    private TextView btnRunAsr, btnPickNew, btnExportMp4, exportStatusText, quotaInfoText;
    private TextView btnSyncToggle, sizeValLabel, posValLabel;
    private SeekBar sizeSeekBar, posSeekBar;

    // Active state maps
    private final Map<StyleConfig.CaptionPreset, View> presetCards = new HashMap<>();
    private final Map<StyleConfig.FontChoice, TextView> fontCards = new HashMap<>();
    private final Map<StyleConfig.QualityMode, TextView> qualChips = new HashMap<>();
    private final Map<Integer, View> colorSwatches = new HashMap<>();
    private final List<View> lineCardViews = new ArrayList<>();
    private int lastHighlightedLine = -1;

    // Session & Playback State
    private Uri selectedVideoUri = null;
    private double videoDurationSec = 0.0;
    private int srcVideoW = 9, srcVideoH = 16;
    private int savedPlayPosMs = 0;
    private boolean expandedPreview = false;
    private long nativeHandle = 0;
    private boolean userSeeking = false;
    private int activeTab = 0;
    private volatile boolean isTranscribing = false;
    private AtomicBoolean cancelAsrFlag = new AtomicBoolean(false);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            double sec = 0.0;
            if (videoView != null && selectedVideoUri != null) {
                int posMs = videoView.getCurrentPosition();
                int durMs = videoView.getDuration();
                if (posMs > 0) savedPlayPosMs = posMs;
                sec = posMs / 1000.0;
                if (durMs > 0) {
                    if (!userSeeking) {
                        videoSeek.setMax(durMs);
                        videoSeek.setProgress(posMs);
                    }
                    timeLabel.setText(SubtitleLine.fmtShort(sec) + " / " + SubtitleLine.fmtShort(durMs / 1000.0));
                }
                playBtn.setText(videoView.isPlaying() ? "❚❚" : "▶");
                highlightActiveLine(sec);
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
        theme = AppTheme.get(this);
        getWindow().setStatusBarColor(theme.bgTop);
        getWindow().setNavigationBarColor(theme.bgBottom);

        billing = new BillingManager(this);
        style.watermark = false;

        uiRegular = loadFont("fonts/Estedad-Medium.ttf", false);
        uiBold = loadFont("fonts/Estedad-Bold.ttf", false);
        for (StyleConfig.FontChoice fc : StyleConfig.FontChoice.values()) {
            subFonts.put(fc, loadFont(fc.assetPath, fc.isVariable));
        }

        SessionStore.SessionData restored = SessionStore.load(this, style);

        buildUi();
        if (restored != null && restored.videoUri != null) {
            selectedVideoUri = restored.videoUri;
            videoDurationSec = restored.durationSec;
            srcVideoW = restored.srcW;
            srcVideoH = restored.srcH;
            savedPlayPosMs = restored.lastPositionMs;
            lines = restored.lines;
            attachVideoUri(selectedVideoUri, savedPlayPosMs);
            renderLinesList();
        }

        updateVideoStageSize();
        refreshAllVisualStates();
        switchTab(0);
        handler.post(ticker);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (videoView != null && selectedVideoUri != null) {
            int pos = videoView.getCurrentPosition();
            if (pos > 0) savedPlayPosMs = pos;
            if (videoView.isPlaying()) videoView.pause();
        }
        persistSessionAsync();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (videoView != null && selectedVideoUri != null) {
            final int targetMs = Math.max(120, savedPlayPosMs);
            handler.postDelayed(() -> {
                if (videoView != null && selectedVideoUri != null && !videoView.isPlaying()) {
                    try {
                        videoView.seekTo(targetMs);
                    } catch (Exception ignored) {
                    }
                }
            }, 150);
        }
    }

    private void persistSessionAsync() {
        final Uri u = selectedVideoUri;
        final double dur = videoDurationSec;
        final int w = srcVideoW;
        final int h = srcVideoH;
        final int pos = savedPlayPosMs;
        final List<SubtitleLine> copy = new ArrayList<>(lines);
        new Thread(() -> SessionStore.save(this, u, dur, w, h, pos, copy, style)).start();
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
        root.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{theme.bgTop, theme.bgBottom}));
        root.setLayoutDirection(I18n.isRtlUi(this) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

        // === NEON STUDIO TOP BAR ===
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(10), dp(16), dp(8));

        TextView title = makeText(I18n.t(this, "app_title"), 16, theme.text, uiBold);
        title.setShadowLayer(dp(6), 0, 0, withAlpha(theme.accentStart, 110));
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);

        // Neon Theme Picker Pill
        themePillBtn = makeText("🎨", 13, theme.text, uiBold);
        themePillBtn.setGravity(Gravity.CENTER);
        themePillBtn.setBackground(neonOutlineBg(theme.card, theme.secondary, 15));
        applyNeonShadow(themePillBtn, theme.secondary, 4);
        addPressAnim(themePillBtn);
        LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(dp(34), dp(32));
        thLp.setMarginEnd(dp(8));
        themePillBtn.setLayoutParams(thLp);
        themePillBtn.setOnClickListener(v -> showThemeDialog());
        header.addView(themePillBtn);

        // Unified Neon Language Pill
        langPillBtn = makeText("", 11, theme.text, uiBold);
        langPillBtn.setGravity(Gravity.CENTER);
        langPillBtn.setPadding(dp(12), dp(6), dp(12), dp(6));
        langPillBtn.setBackground(neonOutlineBg(theme.card, theme.accentStart, 16));
        applyNeonShadow(langPillBtn, theme.accentStart, 4);
        addPressAnim(langPillBtn);
        langPillBtn.setOnClickListener(v -> showUnifiedLanguageSheet());
        header.addView(langPillBtn);

        TextView infoBtn = makeText("i", 12, theme.muted, uiBold);
        infoBtn.setGravity(Gravity.CENTER);
        infoBtn.setBackground(roundRect(theme.card, theme.border, 1, 15));
        addPressAnim(infoBtn);
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(dp(30), dp(30));
        infoLp.setMarginStart(dp(8));
        infoBtn.setLayoutParams(infoLp);
        infoBtn.setOnClickListener(v -> showAboutDialog());
        header.addView(infoBtn);
        root.addView(header);

        // === CINEMA PREVIEW STAGE ===
        LinearLayout stageWrap = new LinearLayout(this);
        stageWrap.setOrientation(LinearLayout.VERTICAL);
        stageWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        stageWrap.setPadding(dp(14), dp(2), dp(14), dp(4));

        videoStage = new FrameLayout(this);
        videoStage.setBackground(neonOutlineBg(Color.parseColor("#0B0B14"), withAlpha(theme.accentStart, 150), 20));
        videoStage.setClipToOutline(true);
        applyNeonShadow(videoStage, theme.accentStart, 6);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(dp(190), dp(306));
        stLp.gravity = Gravity.CENTER_HORIZONTAL;
        videoStage.setLayoutParams(stLp);

        videoView = new VideoView(this);
        videoStage.addView(videoView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));

        overlayView = new SubtitleOverlayView(this);
        videoStage.addView(overlayView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Neon Empty-State Overlay
        emptyStageOverlay = new LinearLayout(this);
        emptyStageOverlay.setOrientation(LinearLayout.VERTICAL);
        emptyStageOverlay.setGravity(Gravity.CENTER);
        emptyStageOverlay.setPadding(dp(16), dp(16), dp(16), dp(16));
        emptyStageOverlay.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{theme.surface, theme.bgTop}));

        TextView plusCircle = makeText("+", 28, Color.parseColor("#06060C"), uiBold);
        plusCircle.setGravity(Gravity.CENTER);
        plusCircle.setBackground(neonCircleGradient(theme.accentStart, theme.accentEnd));
        applyNeonShadow(plusCircle, theme.accentStart, 10);
        LinearLayout.LayoutParams pcLp = new LinearLayout.LayoutParams(dp(56), dp(56));
        pcLp.bottomMargin = dp(12);
        plusCircle.setLayoutParams(pcLp);
        emptyStageOverlay.addView(plusCircle);

        TextView emptyTitle = makeText(I18n.t(this, "empty_stage_title"), 13, theme.text, uiBold);
        emptyTitle.setGravity(Gravity.CENTER);
        emptyStageOverlay.addView(emptyTitle);

        TextView emptySub = makeText(I18n.t(this, "empty_stage_sub"), 10, theme.muted, uiRegular);
        emptySub.setGravity(Gravity.CENTER);
        emptySub.setPadding(0, dp(4), 0, 0);
        emptyStageOverlay.addView(emptySub);

        videoStage.addView(emptyStageOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Floating Fullscreen Toggle
        expandBtn = makeText("⛶", 13, theme.text, uiBold);
        expandBtn.setGravity(Gravity.CENTER);
        expandBtn.setBackground(neonOutlineBg(Color.argb(180, 14, 14, 24), withAlpha(theme.accentStart, 180), 10));
        addPressAnim(expandBtn);
        FrameLayout.LayoutParams exLp = new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.TOP | Gravity.END);
        exLp.setMargins(dp(8), dp(8), dp(8), dp(8));
        expandBtn.setLayoutParams(exLp);
        expandBtn.setOnClickListener(v -> {
            expandedPreview = !expandedPreview;
            updateVideoStageSize();
        });
        videoStage.addView(expandBtn);

        videoStage.setOnClickListener(v -> togglePlay());
        stageWrap.addView(videoStage);

        // === NEON TRANSPORT BAR ===
        LinearLayout playerBar = new LinearLayout(this);
        playerBar.setOrientation(LinearLayout.HORIZONTAL);
        playerBar.setGravity(Gravity.CENTER_VERTICAL);
        playerBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        playerBar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        playerBar.setPadding(dp(2), dp(8), dp(2), dp(4));

        playBtn = makeText("▶", 12, Color.parseColor("#06060C"), uiBold);
        playBtn.setGravity(Gravity.CENTER);
        playBtn.setBackground(neonCircleGradient(theme.accentStart, theme.accentEnd));
        applyNeonShadow(playBtn, theme.accentStart, 8);
        addPressAnim(playBtn);
        playBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
        playBtn.setOnClickListener(v -> togglePlay());
        playerBar.addView(playBtn);

        videoSeek = new SeekBar(this);
        styleSeekBar(videoSeek);
        LinearLayout.LayoutParams skLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        skLp.setMargins(dp(8), 0, dp(8), 0);
        videoSeek.setLayoutParams(skLp);
        videoSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser && selectedVideoUri != null) {
                    videoView.seekTo(p);
                    savedPlayPosMs = p;
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { userSeeking = true; }
            @Override public void onStopTrackingTouch(SeekBar sb) { userSeeking = false; }
        });
        playerBar.addView(videoSeek);

        timeLabel = makeText("00:00 / 00:00", 11, theme.muted, uiRegular);
        timeLabel.setPadding(dp(2), 0, dp(2), 0);
        playerBar.addView(timeLabel);
        stageWrap.addView(playerBar);

        // === PROMINENT NEON LIVE PROGRESS CARD ===
        asrProgressCard = new LinearLayout(this);
        asrProgressCard.setOrientation(LinearLayout.VERTICAL);
        asrProgressCard.setBackground(neonOutlineBg(theme.surface, withAlpha(theme.accentStart, 180), 16));
        applyNeonShadow(asrProgressCard, theme.accentStart, 6);
        asrProgressCard.setPadding(dp(14), dp(10), dp(14), dp(12));
        LinearLayout.LayoutParams pcCardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pcCardLp.setMargins(0, dp(4), 0, dp(4));
        asrProgressCard.setLayoutParams(pcCardLp);

        LinearLayout pTopRow = new LinearLayout(this);
        pTopRow.setOrientation(LinearLayout.HORIZONTAL);
        pTopRow.setGravity(Gravity.CENTER_VERTICAL);

        asrStageLabel = makeText("", 12, theme.text, uiBold);
        asrStageLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        pTopRow.addView(asrStageLabel);

        asrPctLabel = makeText("0%", 13, theme.accentStart, uiBold);
        asrPctLabel.setShadowLayer(dp(5), 0, 0, withAlpha(theme.accentStart, 160));
        asrPctLabel.setPadding(dp(8), 0, dp(8), 0);
        pTopRow.addView(asrPctLabel);

        asrCancelBtn = makeText(I18n.t(this, "cancel"), 11, C_RED, uiBold);
        asrCancelBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
        asrCancelBtn.setBackground(neonOutlineBg(Color.parseColor("#2A1019"), C_RED, 10));
        addPressAnim(asrCancelBtn);
        asrCancelBtn.setOnClickListener(v -> cancelAsrFlag.set(true));
        pTopRow.addView(asrCancelBtn);
        asrProgressCard.addView(pTopRow);

        asrBarTrack = new FrameLayout(this);
        asrBarTrack.setBackground(roundRect(theme.track, theme.border, 1, 6));
        LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(11));
        btLp.topMargin = dp(8);
        asrBarTrack.setLayoutParams(btLp);

        asrBarFill = new View(this);
        asrBarFill.setBackground(neonGradientBg(theme.accentStart, theme.accentEnd, 6));
        asrBarFill.setLayoutParams(new FrameLayout.LayoutParams(dp(10), ViewGroup.LayoutParams.MATCH_PARENT));
        asrBarTrack.addView(asrBarFill);
        asrBarTrack.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) -> updateCustomBar(asrBarTrack, asrBarFill, currentAsrPct));

        asrProgressCard.addView(asrBarTrack);
        asrProgressCard.setVisibility(View.GONE);
        stageWrap.addView(asrProgressCard);

        root.addView(stageWrap);

        // === NEON SEGMENTED 4-TAB BAR ===
        LinearLayout tabShell = new LinearLayout(this);
        tabShell.setOrientation(LinearLayout.HORIZONTAL);
        tabShell.setBackground(roundRect(theme.surface, theme.border, 1, 16));
        tabShell.setPadding(dp(4), dp(4), dp(4), dp(4));
        LinearLayout.LayoutParams tsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tsLp.setMargins(dp(14), dp(4), dp(14), dp(6));
        tabShell.setLayoutParams(tsLp);

        tabLines = makeTabBtn(I18n.t(this, "tab_text"), 0);
        tabPresets = makeTabBtn(I18n.t(this, "tab_style"), 1);
        tabFonts = makeTabBtn(I18n.t(this, "tab_font"), 2);
        tabExport = makeTabBtn(I18n.t(this, "tab_export"), 3);
        tabShell.addView(tabLines);
        tabShell.addView(tabPresets);
        tabShell.addView(tabFonts);
        tabShell.addView(tabExport);
        root.addView(tabShell);

        // === TAB CONTENT ===
        tabContent = new FrameLayout(this);
        tabContent.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        tabContent.setBackgroundColor(Color.TRANSPARENT);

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

    private void setAsrProgress(int pct, String stageText) {
        currentAsrPct = Math.max(0, Math.min(100, pct));
        asrProgressCard.setVisibility(View.VISIBLE);
        asrStageLabel.setText(stageText);
        asrPctLabel.setText(currentAsrPct + "%");
        updateCustomBar(asrBarTrack, asrBarFill, currentAsrPct);
    }

    private void setExportProgress(int pct, String label) {
        currentExportPct = Math.max(0, Math.min(100, pct));
        exportPctLabel.setText(currentExportPct + "%");
        exportStatusText.setText(label);
        updateCustomBar(exportBarTrack, exportBarFill, currentExportPct);
    }

    private void updateCustomBar(FrameLayout track, View fill, int pct) {
        if (track == null || fill == null) return;
        int trackW = track.getWidth();
        if (trackW <= 0) return;
        int fillW = pct <= 0 ? 0 : Math.max(dp(12), Math.round(trackW * (pct / 100f)));
        ViewGroup.LayoutParams lp = fill.getLayoutParams();
        if (lp.width != fillW) {
            lp.width = fillW;
            fill.setLayoutParams(lp);
        }
    }

    private View buildLinesPanel() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(14), dp(4), dp(14), dp(8));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setClipChildren(false);
        actions.setClipToPadding(false);
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        aLp.bottomMargin = dp(10);
        actions.setLayoutParams(aLp);

        btnPickNew = makeNeonOutlineBtn(I18n.t(this, "new_video"), theme.secondary);
        btnRunAsr = makeNeonFilledBtn("⚡  " + I18n.t(this, "generate"), theme.accentStart, theme.accentEnd);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp1.setMarginEnd(dp(10));
        btnPickNew.setLayoutParams(lp1);
        btnRunAsr.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.5f));

        btnPickNew.setOnClickListener(v -> pickVideo());
        btnRunAsr.setOnClickListener(v -> startTranscription());
        actions.addView(btnPickNew);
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
        col.setPadding(dp(14), dp(4), dp(14), dp(18));

        btnSyncToggle = makeNeonOutlineBtn("", theme.accentStart);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        tLp.bottomMargin = dp(10);
        btnSyncToggle.setLayoutParams(tLp);
        btnSyncToggle.setOnClickListener(v -> {
            style.syncWordReveal = !style.syncWordReveal;
            refreshAllVisualStates();
            persistSessionAsync();
        });
        col.addView(btnSyncToggle);

        col.addView(makeSectionLabel(I18n.t(this, "presets_label")));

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
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        addPressAnim(card);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(52), 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        card.setLayoutParams(lp);

        View dot = new View(this);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dp(12), dp(12));
        dLp.setMarginEnd(dp(10));
        dot.setLayoutParams(dLp);
        dot.setBackground(circleSwatch(Color.parseColor(preset.accentHex), false));
        card.addView(dot);

        TextView lbl = makeText(preset.label, 12, theme.text, uiBold);
        lbl.setSingleLine(true);
        card.addView(lbl);

        card.setOnClickListener(v -> {
            style.preset = preset;
            style.useCustomColor = false;
            refreshAllVisualStates();
            persistSessionAsync();
        });
        presetCards.put(preset, card);
        return card;
    }

    private View buildFontsPanel() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(4), dp(14), dp(18));

        LinearLayout ctrlCard = new LinearLayout(this);
        ctrlCard.setOrientation(LinearLayout.VERTICAL);
        ctrlCard.setBackground(roundRect(theme.surface, theme.border, 1, 16));
        ctrlCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ccLp.bottomMargin = dp(12);
        ctrlCard.setLayoutParams(ccLp);

        LinearLayout sizeHead = new LinearLayout(this);
        sizeHead.setOrientation(LinearLayout.HORIZONTAL);
        TextView sLbl = makeText(I18n.t(this, "size_label"), 12, theme.text, uiBold);
        sLbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sizeValLabel = makeText(String.valueOf((int) style.textSizeSp), 12, theme.accentStart, uiBold);
        sizeHead.addView(sLbl);
        sizeHead.addView(sizeValLabel);
        ctrlCard.addView(sizeHead);

        sizeSeekBar = new SeekBar(this);
        styleSeekBar(sizeSeekBar);
        sizeSeekBar.setMax(20);
        sizeSeekBar.setProgress(Math.max(0, Math.min(20, (int) (style.textSizeSp - 14))));
        sizeSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                style.textSizeSp = 14 + p;
                sizeValLabel.setText(String.valueOf((int) style.textSizeSp));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) { persistSessionAsync(); }
        });
        ctrlCard.addView(sizeSeekBar);

        LinearLayout posHead = new LinearLayout(this);
        posHead.setOrientation(LinearLayout.HORIZONTAL);
        posHead.setPadding(0, dp(8), 0, 0);
        TextView pLbl = makeText(I18n.t(this, "pos_label"), 12, theme.text, uiBold);
        pLbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        posValLabel = makeText(Math.round(style.verticalPos * 100f) + "%", 12, theme.accentStart, uiBold);
        posHead.addView(pLbl);
        posHead.addView(posValLabel);
        ctrlCard.addView(posHead);

        posSeekBar = new SeekBar(this);
        styleSeekBar(posSeekBar);
        posSeekBar.setMax(73);
        posSeekBar.setProgress(Math.max(0, Math.min(73, Math.round(style.verticalPos * 100f) - 15)));
        posSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                int pct = 15 + p;
                style.verticalPos = pct / 100f;
                posValLabel.setText(pct + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) { persistSessionAsync(); }
        });
        ctrlCard.addView(posSeekBar);

        TextView cLbl = makeText(I18n.t(this, "color_label"), 12, theme.text, uiBold);
        cLbl.setPadding(0, dp(10), 0, dp(8));
        ctrlCard.addView(cLbl);

        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        colorRow.setGravity(Gravity.CENTER_VERTICAL);
        int[] palette = {
                Color.WHITE,
                Color.parseColor("#F5C428"),
                Color.parseColor("#00F0FF"),
                Color.parseColor("#10F5A0"),
                Color.parseColor("#FF2E97"),
                Color.parseColor("#C084FC"),
                Color.parseColor("#111827")
        };
        for (int colVal : palette) {
            View sw = new View(this);
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(32), dp(32));
            swLp.setMargins(dp(5), 0, dp(5), 0);
            sw.setLayoutParams(swLp);
            addPressAnim(sw);
            sw.setOnClickListener(v -> {
                style.customTextColor = colVal;
                style.useCustomColor = true;
                refreshAllVisualStates();
                persistSessionAsync();
            });
            colorSwatches.put(colVal, sw);
            colorRow.addView(sw);
        }
        ctrlCard.addView(colorRow);
        col.addView(ctrlCard);

        col.addView(makeSectionLabel(I18n.t(this, "fonts_label")));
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
        TextView tv = makeText(fc.label, 14, theme.text, subFonts.get(fc));
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(10), dp(10), dp(10), dp(10));
        addPressAnim(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> {
            style.font = fc;
            refreshAllVisualStates();
            persistSessionAsync();
        });
        fontCards.put(fc, tv);
        return tv;
    }

    private View buildExportPanel() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(4), dp(14), dp(18));

        col.addView(makeSectionLabel(I18n.t(this, "quality_label")));
        LinearLayout qRow = new LinearLayout(this);
        qRow.setOrientation(LinearLayout.HORIZONTAL);
        for (StyleConfig.QualityMode qm : StyleConfig.QualityMode.values()) {
            TextView chip = makeText(qm.label, 13, theme.text, uiBold);
            chip.setGravity(Gravity.CENTER);
            addPressAnim(chip);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1f);
            lp.setMargins(dp(4), 0, dp(4), 0);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                style.quality = qm;
                refreshAllVisualStates();
                persistSessionAsync();
            });
            qualChips.put(qm, chip);
            qRow.addView(chip);
        }
        col.addView(qRow);

        // Neon Export Progress Card
        LinearLayout exProgCard = new LinearLayout(this);
        exProgCard.setOrientation(LinearLayout.VERTICAL);
        exProgCard.setBackground(neonOutlineBg(theme.surface, withAlpha(theme.exportStart, 160), 16));
        exProgCard.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams epLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        epLp.setMargins(0, dp(14), 0, dp(14));
        exProgCard.setLayoutParams(epLp);

        LinearLayout epTop = new LinearLayout(this);
        epTop.setOrientation(LinearLayout.HORIZONTAL);
        exportStatusText = makeText(I18n.t(this, "export_ready"), 12, theme.muted, uiRegular);
        exportStatusText.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        exportPctLabel = makeText("0%", 12, theme.exportStart, uiBold);
        epTop.addView(exportStatusText);
        epTop.addView(exportPctLabel);
        exProgCard.addView(epTop);

        exportBarTrack = new FrameLayout(this);
        exportBarTrack.setBackground(roundRect(theme.track, theme.border, 1, 6));
        LinearLayout.LayoutParams ebtLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(11));
        ebtLp.topMargin = dp(8);
        exportBarTrack.setLayoutParams(ebtLp);

        exportBarFill = new View(this);
        exportBarFill.setBackground(neonGradientBg(theme.exportStart, theme.exportEnd, 6));
        exportBarFill.setLayoutParams(new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
        exportBarTrack.addView(exportBarFill);
        exportBarTrack.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) -> updateCustomBar(exportBarTrack, exportBarFill, currentExportPct));
        exProgCard.addView(exportBarTrack);
        col.addView(exProgCard);

        btnExportMp4 = makeNeonFilledBtn("🎬  " + I18n.t(this, "export_mp4"), theme.exportStart, theme.exportEnd);
        LinearLayout.LayoutParams exLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        exLp.bottomMargin = dp(12);
        btnExportMp4.setLayoutParams(exLp);
        btnExportMp4.setOnClickListener(v -> startExportMp4());
        col.addView(btnExportMp4);

        LinearLayout srtRow = new LinearLayout(this);
        srtRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        srLp.bottomMargin = dp(14);
        srtRow.setLayoutParams(srLp);

        TextView btnCopy = makeNeonOutlineBtn(I18n.t(this, "copy_srt"), theme.accentStart);
        TextView btnShare = makeNeonOutlineBtn(I18n.t(this, "share_srt"), theme.secondary);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        half.setMargins(dp(4), 0, dp(4), 0);
        btnCopy.setLayoutParams(half);
        btnShare.setLayoutParams(half);
        btnCopy.setOnClickListener(v -> copySrt());
        btnShare.setOnClickListener(v -> shareSrt());
        srtRow.addView(btnCopy);
        srtRow.addView(btnShare);
        col.addView(srtRow);

        quotaInfoText = makeText("", 11, theme.muted, uiRegular);
        quotaInfoText.setGravity(Gravity.CENTER);
        quotaInfoText.setPadding(dp(12), dp(10), dp(12), dp(10));
        quotaInfoText.setBackground(roundRect(theme.surface, theme.border, 1, 14));
        col.addView(quotaInfoText);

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
        int maxW = dm.widthPixels - dp(expandedPreview ? 16 : 28);
        int maxH = Math.round(dm.heightPixels * (expandedPreview ? 0.72f : 0.36f));

        float ar = (float) Math.max(1, srcVideoW) / Math.max(1, srcVideoH);
        int fitH = maxH;
        int fitW = Math.round(fitH * ar);
        if (fitW > maxW) {
            fitW = maxW;
            fitH = Math.round(fitW / ar);
        }
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) videoStage.getLayoutParams();
        lp.width = selectedVideoUri == null ? Math.min(maxW, dp(220)) : Math.max(dp(120), fitW);
        lp.height = Math.max(dp(150), fitH);
        videoStage.setLayoutParams(lp);

        if (emptyStageOverlay != null) {
            emptyStageOverlay.setVisibility(selectedVideoUri == null ? View.VISIBLE : View.GONE);
        }
        if (expandBtn != null) {
            expandBtn.setVisibility(selectedVideoUri == null ? View.GONE : View.VISIBLE);
            expandBtn.setText(expandedPreview ? "✕" : "⛶");
            expandBtn.setTextColor(expandedPreview ? Color.parseColor("#06060C") : theme.text);
            expandBtn.setBackground(expandedPreview
                    ? neonGradientBg(theme.accentStart, theme.accentEnd, 10)
                    : neonOutlineBg(Color.argb(180, 14, 14, 24), withAlpha(theme.accentStart, 180), 10));
        }
        tabContent.setVisibility(expandedPreview ? View.GONE : View.VISIBLE);
    }

    private void styleTabBtn(TextView tv, boolean active) {
        if (active) {
            tv.setTextColor(Color.parseColor("#06060C"));
            tv.setBackground(neonGradientBg(theme.accentStart, theme.accentEnd, 12));
            applyNeonShadow(tv, theme.accentStart, 6);
        } else {
            tv.setTextColor(theme.muted);
            tv.setBackground(null);
            tv.setElevation(0);
        }
    }

    private void styleSeekBar(SeekBar sb) {
        sb.setProgressTintList(ColorStateList.valueOf(theme.accentStart));
        sb.setThumbTintList(ColorStateList.valueOf(theme.text));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(theme.track));
    }

    private void refreshAllVisualStates() {
        style.watermark = false;
        ModelCatalog.LangPack activeLp = ModelCatalog.findByCode(ModelCatalog.getSelectedLang(this));
        langPillBtn.setText(activeLp.flag + " " + activeLp.nativeName + " ▾");
        quotaInfoText.setText(I18n.t(this, "badge_free") + "  •  " + theme.label + "  •  " + activeLp.displayLabel());

        if (!style.syncWordReveal) {
            btnSyncToggle.setText("🎬  " + I18n.t(this, "sync_off"));
            btnSyncToggle.setTextColor(Color.parseColor("#06060C"));
            btnSyncToggle.setBackground(neonGradientBg(theme.accentStart, theme.accentEnd, 14));
            applyNeonShadow(btnSyncToggle, theme.accentStart, 6);
        } else {
            btnSyncToggle.setText("⚡  " + I18n.t(this, "sync_on"));
            btnSyncToggle.setTextColor(theme.text);
            btnSyncToggle.setBackground(neonOutlineBg(theme.card, theme.secondary, 14));
            applyNeonShadow(btnSyncToggle, theme.secondary, 4);
        }

        for (Map.Entry<StyleConfig.CaptionPreset, View> e : presetCards.entrySet()) {
            boolean sel = (e.getKey() == style.preset);
            e.getValue().setBackground(sel
                    ? neonOutlineBg(theme.cardActive, theme.accentStart, 14)
                    : roundRect(theme.surface, theme.border, 1, 14));
            applyNeonShadow(e.getValue(), theme.accentStart, sel ? 6 : 0);
        }
        for (Map.Entry<StyleConfig.FontChoice, TextView> e : fontCards.entrySet()) {
            boolean sel = (e.getKey() == style.font);
            e.getValue().setTextColor(sel ? Color.parseColor("#06060C") : theme.text);
            e.getValue().setBackground(sel
                    ? neonGradientBg(theme.accentStart, theme.accentEnd, 14)
                    : roundRect(theme.surface, theme.border, 1, 14));
            applyNeonShadow(e.getValue(), theme.accentStart, sel ? 6 : 0);
        }
        for (Map.Entry<StyleConfig.QualityMode, TextView> e : qualChips.entrySet()) {
            boolean sel = (e.getKey() == style.quality);
            e.getValue().setTextColor(sel ? Color.parseColor("#06060C") : theme.text);
            e.getValue().setBackground(sel
                    ? neonGradientBg(theme.accentStart, theme.accentEnd, 14)
                    : neonOutlineBg(theme.card, theme.border, 14));
            applyNeonShadow(e.getValue(), theme.accentStart, sel ? 6 : 0);
        }
        for (Map.Entry<Integer, View> e : colorSwatches.entrySet()) {
            boolean sel = style.useCustomColor && (e.getKey() == style.customTextColor);
            e.getValue().setBackground(circleSwatch(e.getKey(), sel));
        }
    }

    private void showThemeDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        box.setBackgroundColor(theme.surface);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("🎨  " + I18n.t(this, "theme_title"))
                .setView(box)
                .setNegativeButton("OK", null)
                .create();

        for (final AppTheme.ThemeId tid : AppTheme.ThemeId.values()) {
            boolean active = (tid == theme);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));
            row.setBackground(active
                    ? neonOutlineBg(tid.cardActive, tid.accentStart, 14)
                    : roundRect(tid.card, tid.border, 1, 14));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
            rLp.bottomMargin = dp(8);
            row.setLayoutParams(rLp);

            View swatch = new View(this);
            swatch.setBackground(neonCircleGradient(tid.accentStart, tid.accentEnd));
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(26), dp(26));
            swLp.setMarginEnd(dp(12));
            swatch.setLayoutParams(swLp);
            row.addView(swatch);

            TextView lbl = makeText(tid.label + (active ? "  ✓" : ""), 13, active ? tid.accentStart : tid.text, uiBold);
            lbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(lbl);

            row.setOnClickListener(v -> {
                AppTheme.set(this, tid);
                persistSessionAsync();
                dialog.dismiss();
                recreate();
            });
            box.addView(row);
        }
        dialog.show();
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
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQ_PICK_VIDEO);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_VIDEO && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            try {
                final int takeFlags = data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION;
                getContentResolver().takePersistableUriPermission(
                        uri, takeFlags != 0 ? takeFlags : Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
            }

            if (isTranscribing) cancelAsrFlag.set(true);
            selectedVideoUri = uri;
            savedPlayPosMs = 0;
            lines.clear();
            attachVideoUri(uri, 120);
            renderLinesList();
            switchTab(0);
            persistSessionAsync();
        }
    }

    private void attachVideoUri(Uri uri, int seekMs) {
        videoView.setVideoURI(uri);
        videoView.setOnPreparedListener(mp -> {
            videoDurationSec = mp.getDuration() / 1000.0;
            if (mp.getVideoWidth() > 0 && mp.getVideoHeight() > 0) {
                srcVideoW = mp.getVideoWidth();
                srcVideoH = mp.getVideoHeight();
            }
            updateVideoStageSize();
            videoSeek.setMax(Math.max(1, mp.getDuration()));
            int target = Math.min(Math.max(120, seekMs), Math.max(120, mp.getDuration() - 100));
            videoView.seekTo(target);
            persistSessionAsync();
        });
        updateVideoStageSize();
    }

    private void startTranscription() {
        if (selectedVideoUri == null) {
            pickVideo();
            return;
        }
        if (isTranscribing) return;

        ModelCatalog.LangPack lp = ModelCatalog.findByCode(ModelCatalog.getSelectedLang(this));
        if (!ModelCatalog.isAvailableOffline(this, lp)) {
            showSpeechLanguageDialog();
            Toast.makeText(this, I18n.t(this, "download") + ": " + lp.nativeName + " (~" + lp.sizeMb + " MB)", Toast.LENGTH_LONG).show();
            return;
        }

        isTranscribing = true;
        cancelAsrFlag = new AtomicBoolean(false);
        btnRunAsr.setEnabled(false);
        btnRunAsr.setAlpha(0.55f);
        setAsrProgress(3, I18n.t(this, "status_loading") + " (" + lp.flag + " " + lp.nativeName + ")");

        final Uri vUri = selectedVideoUri;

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
                if (cancelAsrFlag.get()) throw new InterruptedException("Cancelled");

                if (nativeHandle == 0 || !lp.fileName.equals(loadedModelFileName)) {
                    if (nativeHandle != 0) {
                        TinyAsrNative.nativeFree(nativeHandle);
                        nativeHandle = 0;
                    }
                    nativeHandle = TinyAsrNative.nativeLoad(modelOut.getAbsolutePath(), vadOut.getAbsolutePath());
                    if (nativeHandle == 0) throw new RuntimeException("Model load failed: " + lp.fileName);
                    loadedModelFileName = lp.fileName;
                }

                runOnUiThread(() -> setAsrProgress(8, I18n.t(this, "status_extracting") + "..."));

                final List<SubtitleLine.WordTiming> rawWords = new ArrayList<>();
                final long[] totalDecodeMs = {0L};
                final double[] totalAudioSec = {0.0};

                double measuredDur = AudioExtractor.stream16kMonoChunks(
                        this, vUri, 60.0, cancelAsrFlag,
                        new AudioExtractor.ChunkListener() {
                            @Override
                            public void onExtractProgress(int percent, double currentSec, double totalSec) {
                                int mappedPct = 8 + Math.round(percent * 0.42f);
                                String lbl = String.format(Locale.US, "%s  %s / %s",
                                        I18n.t(MainActivity.this, "status_extracting"),
                                        SubtitleLine.fmtShort(currentSec),
                                        SubtitleLine.fmtShort(totalSec));
                                runOnUiThread(() -> setAsrProgress(mappedPct, lbl));
                            }

                            @Override
                            public void onChunkReady(float[] pcm16k, double chunkStartSec, double chunkEndSec, double totalDurSec) throws Exception {
                                if (cancelAsrFlag.get()) throw new InterruptedException("Cancelled");
                                if (pcm16k.length == 0) return;

                                totalAudioSec[0] += pcm16k.length / 16000.0;
                                double frac = totalDurSec > 0.1 ? Math.min(1.0, chunkEndSec / totalDurSec) : 0.9;
                                int trPct = Math.min(98, 50 + (int) Math.round(frac * 48.0));
                                String lbl = String.format(Locale.US, "%s  %s–%s",
                                        I18n.t(MainActivity.this, "status_transcribing"),
                                        SubtitleLine.fmtShort(chunkStartSec),
                                        SubtitleLine.fmtShort(chunkEndSec));
                                runOnUiThread(() -> setAsrProgress(trPct, lbl));

                                long t1 = System.currentTimeMillis();
                                String json = TinyAsrNative.nativeTranscribe(nativeHandle, lp.langCode, pcm16k);
                                totalDecodeMs[0] += (System.currentTimeMillis() - t1);

                                JSONArray arr = new JSONArray(json);
                                for (int i = 0; i < arr.length(); i++) {
                                    JSONObject o = arr.getJSONObject(i);
                                    String w = o.getString("text").trim();
                                    if (w.isEmpty()) continue;
                                    double s = o.getDouble("start") + chunkStartSec;
                                    double e = o.getDouble("end") + chunkStartSec;
                                    rawWords.add(new SubtitleLine.WordTiming(w, s, e));
                                }

                                List<SubtitleLine> partialLines = SmartSegmenter.segment(rawWords);
                                runOnUiThread(() -> {
                                    lines = partialLines;
                                    renderLinesList();
                                });
                            }
                        }
                );

                videoDurationSec = Math.max(videoDurationSec, measuredDur);
                List<SubtitleLine> smartLines = SmartSegmenter.segment(rawWords);
                double decodeSec = totalDecodeMs[0] / 1000.0;
                double speed = decodeSec > 0 ? totalAudioSec[0] / decodeSec : 0;

                runOnUiThread(() -> {
                    lines = smartLines;
                    renderLinesList();
                    setAsrProgress(100, String.format(Locale.US,
                            "✓ %d جمله (%.1fs • %.0fx)", lines.size(), decodeSec, speed));
                    isTranscribing = false;
                    btnRunAsr.setEnabled(true);
                    btnRunAsr.setAlpha(1f);
                    persistSessionAsync();
                    handler.postDelayed(() -> {
                        if (!isTranscribing) asrProgressCard.setVisibility(View.GONE);
                    }, 2200);
                    videoView.seekTo(0);
                    videoView.start();
                });
            } catch (InterruptedException cancelled) {
                runOnUiThread(() -> {
                    isTranscribing = false;
                    btnRunAsr.setEnabled(true);
                    btnRunAsr.setAlpha(1f);
                    asrProgressCard.setVisibility(View.GONE);
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    isTranscribing = false;
                    btnRunAsr.setEnabled(true);
                    btnRunAsr.setAlpha(1f);
                    asrProgressCard.setVisibility(View.GONE);
                    Toast.makeText(this, "Error: " + ex.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private void highlightActiveLine(double sec) {
        if (lines.isEmpty() || lineCardViews.size() != lines.size()) return;
        int found = -1;
        for (int i = 0; i < lines.size(); i++) {
            SubtitleLine l = lines.get(i);
            if (sec >= l.start && sec <= l.end) {
                found = i;
                break;
            }
        }
        if (found == lastHighlightedLine) return;
        if (lastHighlightedLine >= 0 && lastHighlightedLine < lineCardViews.size()) {
            lineCardViews.get(lastHighlightedLine).setBackground(roundRect(theme.surface, theme.border, 1, 14));
            lineCardViews.get(lastHighlightedLine).setElevation(0);
        }
        if (found >= 0 && found < lineCardViews.size()) {
            lineCardViews.get(found).setBackground(neonOutlineBg(theme.cardActive, theme.accentStart, 14));
            applyNeonShadow(lineCardViews.get(found), theme.accentStart, 5);
        }
        lastHighlightedLine = found;
    }

    private void renderLinesList() {
        linesContainer.removeAllViews();
        lineCardViews.clear();
        lastHighlightedLine = -1;

        if (lines.isEmpty()) {
            TextView empty = makeText(I18n.t(this, "empty_lines"), 13, theme.muted, uiRegular);
            empty.setGravity(Gravity.CENTER);
            empty.setLineSpacing(dp(6), 1f);
            empty.setPadding(dp(20), dp(34), dp(20), dp(20));
            linesContainer.addView(empty);
            return;
        }
        for (int i = 0; i < lines.size(); i++) {
            final int idx = i;
            SubtitleLine l = lines.get(i);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(roundRect(theme.surface, theme.border, 1, 14));
            card.setPadding(dp(14), dp(10), dp(14), dp(10));
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.bottomMargin = dp(8);
            card.setLayoutParams(cLp);

            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView timePill = makeText(
                    SubtitleLine.fmtShort(l.start) + " – " + SubtitleLine.fmtShort(l.end),
                    11, theme.accentStart, uiBold);
            timePill.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            topRow.addView(timePill);

            TextView editBtn = makeText(I18n.t(this, "edit"), 11, theme.secondary, uiBold);
            editBtn.setPadding(dp(10), dp(3), dp(10), dp(3));
            editBtn.setBackground(neonOutlineBg(theme.card, withAlpha(theme.secondary, 180), 9));
            addPressAnim(editBtn);
            editBtn.setOnClickListener(v -> showEditLineDialog(idx));
            topRow.addView(editBtn);
            card.addView(topRow);

            TextView txt = makeText(l.text, 14, theme.text, uiBold);
            txt.setPadding(0, dp(5), 0, 0);
            card.addView(txt);

            card.setOnClickListener(v -> {
                if (selectedVideoUri != null) {
                    int ms = (int) Math.max(0, l.start * 1000.0);
                    videoView.seekTo(ms);
                    savedPlayPosMs = ms;
                }
            });
            lineCardViews.add(card);
            linesContainer.addView(card);
        }
    }

    private void showEditLineDialog(int idx) {
        SubtitleLine l = lines.get(idx);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(8));

        EditText et = new EditText(this);
        et.setText(l.text);
        et.setTypeface(uiRegular);
        box.addView(et);

        new AlertDialog.Builder(this)
                .setTitle(I18n.t(this, "edit") + " #" + (idx + 1))
                .setView(box)
                .setPositiveButton("ذخیره", (d, w) -> {
                    l.text = et.getText().toString().trim();
                    l.rebuildEstimatedWords();
                    renderLinesList();
                    persistSessionAsync();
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
                        persistSessionAsync();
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
                        persistSessionAsync();
                    }
                })
                .show();
    }

    private void startExportMp4() {
        if (selectedVideoUri == null || lines.isEmpty()) {
            Toast.makeText(this, I18n.t(this, "empty_lines"), Toast.LENGTH_SHORT).show();
            return;
        }
        if (videoView.isPlaying()) videoView.pause();
        btnExportMp4.setEnabled(false);
        btnExportMp4.setAlpha(0.55f);
        setExportProgress(2, "GPU rendering...");
        style.watermark = false;

        new Thread(() -> {
            try {
                long t0 = System.currentTimeMillis();
                String saved = VideoExporter.exportMp4WithSubtitles(
                        this, selectedVideoUri, lines, style, currentSubFont(), videoDurationSec,
                        (pct, label) -> runOnUiThread(() -> setExportProgress(pct, label))
                );
                double sec = (System.currentTimeMillis() - t0) / 1000.0;
                runOnUiThread(() -> {
                    refreshAllVisualStates();
                    btnExportMp4.setEnabled(true);
                    btnExportMp4.setAlpha(1f);
                    setExportProgress(100, String.format(Locale.US, "✓ %.1fs • %s", sec, saved));
                    Toast.makeText(this, "Saved MP4 to Gallery! ✅", Toast.LENGTH_LONG).show();
                });
            } catch (Exception ex) {
                runOnUiThread(() -> {
                    btnExportMp4.setEnabled(true);
                    btnExportMp4.setAlpha(1f);
                    setExportProgress(0, "Export error: " + ex.getMessage());
                });
            }
        }).start();
    }

    private void showUnifiedLanguageSheet() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        box.setBackgroundColor(theme.surface);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(I18n.t(this, "models_title") + " & " + I18n.t(this, "ui_lang_title"))
                .setView(box)
                .setNegativeButton("OK", null)
                .create();

        ModelCatalog.LangPack curLp = ModelCatalog.findByCode(ModelCatalog.getSelectedLang(this));
        TextView btnSpeech = makeNeonFilledBtn(
                I18n.t(this, "models_title") + ":  " + curLp.flag + " " + curLp.nativeName,
                theme.accentStart, theme.accentEnd);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        sLp.bottomMargin = dp(10);
        btnSpeech.setLayoutParams(sLp);
        btnSpeech.setOnClickListener(v -> {
            dialog.dismiss();
            showSpeechLanguageDialog();
        });
        box.addView(btnSpeech);

        TextView btnUi = makeNeonOutlineBtn(
                I18n.t(this, "ui_lang_title") + ":  " + I18n.getUiLang(this).toUpperCase(Locale.US),
                theme.secondary);
        btnUi.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        btnUi.setOnClickListener(v -> {
            dialog.dismiss();
            showUiLanguageDialog();
        });
        box.addView(btnUi);

        dialog.show();
    }

    private void showUiLanguageDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(12));
        box.setBackgroundColor(theme.surface);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(I18n.t(this, "ui_lang_title"))
                .setView(box)
                .setNegativeButton("OK", null)
                .create();

        String curUi = I18n.getUiLang(this);
        for (int i = 0; i < I18n.SUPPORTED.length; i++) {
            final String code = I18n.SUPPORTED[i];
            boolean active = code.equals(curUi);
            TextView btn = active
                    ? makeNeonFilledBtn(I18n.SUPPORTED_LABELS[i] + "  ✓", theme.accentStart, theme.accentEnd)
                    : makeNeonOutlineBtn(I18n.SUPPORTED_LABELS[i], theme.border);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
            lp.bottomMargin = dp(8);
            btn.setLayoutParams(lp);
            btn.setOnClickListener(v -> {
                I18n.setUiLang(this, code);
                persistSessionAsync();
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
        box.setBackgroundColor(theme.surface);
        sv.addView(box);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(I18n.t(this, "models_title"))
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
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(active
                    ? neonOutlineBg(theme.cardActive, theme.accentStart, 12)
                    : roundRect(theme.card, theme.border, 1, 12));
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = dp(6);
            row.setLayoutParams(rLp);

            TextView label = makeText(lp.displayLabel(), 12, active ? theme.accentStart : theme.text, uiBold);
            label.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(label);

            final TextView actionBtn = makeText(
                    active ? "✓" : (ready ? I18n.t(this, "installed") : ("⬇ " + lp.sizeMb + " MB")),
                    10,
                    active ? Color.parseColor("#06060C") : (ready ? theme.accentStart : theme.text),
                    uiBold);
            actionBtn.setGravity(Gravity.CENTER);
            actionBtn.setPadding(dp(10), dp(5), dp(10), dp(5));
            actionBtn.setBackground(active
                    ? neonGradientBg(theme.accentStart, theme.accentEnd, 10)
                    : neonOutlineBg(theme.surface, ready ? withAlpha(theme.accentStart, 160) : theme.border, 10));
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
                                Toast.makeText(MainActivity.this, lp.flag + " " + lp.nativeName + " ✅", Toast.LENGTH_LONG).show();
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
                .setMessage("Version 1.6-global (Free & Unlimited • Open Source GPL-3.0)\n"
                        + "• Full sentence retention + smooth end-of-sentence hold\n"
                        + "• 4 Neon Studio Themes with glowing gradient controls\n"
                        + "• Fast single-pass RAM audio extraction + live progress\n"
                        + "• Automatic session restore across app switches\n"
                        + "• 22 CapCut-style animated presets & 26 fonts\n"
                        + "• 50+ offline languages powered by TinyASR (GPL-3.0) & Silero VAD (MIT)")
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
        Toast.makeText(this, "SRT کپی شد ✅", Toast.LENGTH_SHORT).show();
    }

    private void shareSrt() {
        if (lines.isEmpty()) return;
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, buildSrtString());
        startActivity(Intent.createChooser(i, I18n.t(this, "share_srt")));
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

    // === NEON UI HELPERS ===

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
        TextView tv = makeText(txt, 11, theme.muted, uiBold);
        tv.setPadding(dp(2), dp(6), dp(2), dp(8));
        return tv;
    }

    private TextView makeTabBtn(String txt, int idx) {
        TextView tv = makeText(txt, 12, theme.muted, uiBold);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(4), dp(10), dp(4), dp(10));
        addPressAnim(tv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(2), 0, dp(2), 0);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> switchTab(idx));
        return tv;
    }

    private TextView makeNeonFilledBtn(String txt, int startCol, int endCol) {
        TextView tv = makeText(txt, 12.5f, Color.parseColor("#06060C"), uiBold);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(14), dp(10), dp(14), dp(10));
        tv.setBackground(neonGradientBg(startCol, endCol, 14));
        applyNeonShadow(tv, startCol, 8);
        addPressAnim(tv);
        return tv;
    }

    private TextView makeNeonOutlineBtn(String txt, int neonCol) {
        TextView tv = makeText(txt, 12, theme.text, uiBold);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(12), dp(10), dp(12), dp(10));
        tv.setBackground(neonOutlineBg(theme.card, neonCol, 14));
        applyNeonShadow(tv, neonCol, 4);
        addPressAnim(tv);
        return tv;
    }

    private LayerDrawable neonGradientBg(int startCol, int endCol, int radiusDp) {
        GradientDrawable glowOuter = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{withAlpha(startCol, 90), withAlpha(endCol, 90)});
        glowOuter.setCornerRadius(dp(radiusDp + 2));

        GradientDrawable core = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{startCol, endCol});
        core.setCornerRadius(dp(radiusDp));
        core.setStroke(dp(1), Color.argb(95, 255, 255, 255));

        LayerDrawable ld = new LayerDrawable(new GradientDrawable[]{glowOuter, core});
        int inset = dp(2);
        ld.setLayerInset(1, inset, inset, inset, inset);
        return ld;
    }

    private LayerDrawable neonOutlineBg(int fillCol, int neonBorderCol, int radiusDp) {
        GradientDrawable outerHalo = new GradientDrawable();
        outerHalo.setColor(withAlpha(neonBorderCol, 38));
        outerHalo.setCornerRadius(dp(radiusDp + 2));

        GradientDrawable inner = new GradientDrawable();
        inner.setColor(fillCol);
        inner.setCornerRadius(dp(radiusDp));
        inner.setStroke(Math.max(2, dp(1)), neonBorderCol);

        LayerDrawable ld = new LayerDrawable(new GradientDrawable[]{outerHalo, inner});
        int inset = dp(2);
        ld.setLayerInset(1, inset, inset, inset, inset);
        return ld;
    }

    private GradientDrawable neonCircleGradient(int startCol, int endCol) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{startCol, endCol});
        d.setShape(GradientDrawable.OVAL);
        d.setStroke(dp(1), Color.argb(120, 255, 255, 255));
        return d;
    }

    private void applyNeonShadow(View v, int glowColor, int elevDp) {
        v.setElevation(elevDp > 0 ? dp(elevDp) : 0);
        if (Build.VERSION.SDK_INT >= 28 && elevDp > 0) {
            v.setOutlineAmbientShadowColor(glowColor);
            v.setOutlineSpotShadowColor(glowColor);
        }
    }

    private void addPressAnim(View v) {
        v.setOnTouchListener((view, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(80).start();
            } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(110).start();
            }
            return false;
        });
    }

    private int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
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
        d.setStroke(dp(selected ? 3 : 1), selected ? theme.accentStart : theme.border);
        return d;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelAsrFlag.set(true);
        handler.removeCallbacks(ticker);
        if (nativeHandle != 0) {
            TinyAsrNative.nativeFree(nativeHandle);
            nativeHandle = 0;
        }
    }
}
