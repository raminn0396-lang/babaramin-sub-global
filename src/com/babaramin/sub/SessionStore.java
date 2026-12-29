package com.babaramin.sub;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Persists the active video URI, playback position, subtitle lines (with word timings),
 * and visual style settings into internal storage so leaving or restarting the app
 * never loses the user's video or work.
 */
public class SessionStore {
    private static final String FILE_NAME = "last_session_v1.json";

    public static class SessionData {
        public Uri videoUri;
        public double durationSec;
        public int srcW = 9;
        public int srcH = 16;
        public int lastPositionMs = 0;
        public List<SubtitleLine> lines = new ArrayList<>();
    }

    public static void save(Context ctx, Uri videoUri, double durationSec, int srcW, int srcH,
                            int lastPositionMs, List<SubtitleLine> lines, StyleConfig style) {
        try {
            JSONObject root = new JSONObject();
            root.put("videoUri", videoUri != null ? videoUri.toString() : "");
            root.put("durationSec", durationSec);
            root.put("srcW", srcW);
            root.put("srcH", srcH);
            root.put("lastPositionMs", Math.max(0, lastPositionMs));

            if (style != null) {
                JSONObject st = new JSONObject();
                st.put("styleVer", 2);
                st.put("font", style.font.name());
                st.put("preset", style.preset.name());
                st.put("quality", style.quality.name());
                st.put("syncWordReveal", style.syncWordReveal);
                st.put("customTextColor", style.customTextColor);
                st.put("useCustomColor", style.useCustomColor);
                st.put("textSizeSp", style.textSizeSp);
                st.put("verticalPos", style.verticalPos);
                root.put("style", st);
            }

            JSONArray arr = new JSONArray();
            if (lines != null) {
                for (SubtitleLine l : lines) {
                    JSONObject lo = new JSONObject();
                    lo.put("text", l.text);
                    lo.put("start", l.start);
                    lo.put("end", l.end);
                    JSONArray wArr = new JSONArray();
                    if (l.words != null) {
                        for (SubtitleLine.WordTiming wt : l.words) {
                            JSONObject wo = new JSONObject();
                            wo.put("w", wt.word);
                            wo.put("s", wt.start);
                            wo.put("e", wt.end);
                            wArr.put(wo);
                        }
                    }
                    lo.put("words", wArr);
                    arr.put(lo);
                }
            }
            root.put("lines", arr);

            File tmp = new File(ctx.getFilesDir(), FILE_NAME + ".tmp");
            File dst = new File(ctx.getFilesDir(), FILE_NAME);
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(root.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (dst.exists()) dst.delete();
            tmp.renameTo(dst);
        } catch (Exception ignored) {
        }
    }

    public static SessionData load(Context ctx, StyleConfig styleOut) {
        File f = new File(ctx.getFilesDir(), FILE_NAME);
        if (!f.exists() || f.length() < 4) return null;
        try {
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            JSONObject root = new JSONObject(sb.toString());

            // Restore style even if video URI is no longer readable
            JSONObject st = root.optJSONObject("style");
            if (st != null && styleOut != null) {
                try { styleOut.font = StyleConfig.FontChoice.valueOf(st.optString("font", styleOut.font.name())); } catch (Exception ignored) {}
                try { styleOut.preset = StyleConfig.CaptionPreset.valueOf(st.optString("preset", styleOut.preset.name())); } catch (Exception ignored) {}
                try { styleOut.quality = StyleConfig.QualityMode.valueOf(st.optString("quality", styleOut.quality.name())); } catch (Exception ignored) {}
                int ver = st.optInt("styleVer", 1);
                styleOut.syncWordReveal = ver >= 2 ? st.optBoolean("syncWordReveal", false) : false;
                styleOut.customTextColor = st.optInt("customTextColor", styleOut.customTextColor);
                styleOut.useCustomColor = st.optBoolean("useCustomColor", styleOut.useCustomColor);
                styleOut.textSizeSp = (float) st.optDouble("textSizeSp", styleOut.textSizeSp);
                styleOut.verticalPos = (float) st.optDouble("verticalPos", styleOut.verticalPos);
            }

            String uriStr = root.optString("videoUri", "");
            if (uriStr.isEmpty()) return null;
            Uri uri = Uri.parse(uriStr);
            if (!isUriReadable(ctx, uri)) return null;

            SessionData sd = new SessionData();
            sd.videoUri = uri;
            sd.durationSec = root.optDouble("durationSec", 0.0);
            sd.srcW = Math.max(1, root.optInt("srcW", 9));
            sd.srcH = Math.max(1, root.optInt("srcH", 16));
            sd.lastPositionMs = Math.max(0, root.optInt("lastPositionMs", 0));

            JSONArray arr = root.optJSONArray("lines");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject lo = arr.getJSONObject(i);
                    String text = lo.optString("text", "");
                    double start = lo.optDouble("start", 0.0);
                    double end = lo.optDouble("end", 0.0);
                    List<SubtitleLine.WordTiming> words = new ArrayList<>();
                    JSONArray wArr = lo.optJSONArray("words");
                    if (wArr != null) {
                        for (int k = 0; k < wArr.length(); k++) {
                            JSONObject wo = wArr.getJSONObject(k);
                            words.add(new SubtitleLine.WordTiming(
                                    wo.optString("w", ""),
                                    wo.optDouble("s", start),
                                    wo.optDouble("e", end)));
                        }
                    }
                    SubtitleLine sl = new SubtitleLine(text, start, end, words);
                    if (sl.words.isEmpty()) sl.rebuildEstimatedWords();
                    sd.lines.add(sl);
                }
            }
            return sd;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean isUriReadable(Context ctx, Uri uri) {
        if (uri == null) return false;
        try (AssetFileDescriptor afd = ctx.getContentResolver().openAssetFileDescriptor(uri, "r")) {
            return afd != null;
        } catch (Exception e) {
            return false;
        }
    }
}
