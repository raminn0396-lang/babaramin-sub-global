package com.babaramin.sub;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.MediaStore;
import android.view.Surface;
import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Hardware-accelerated GPU Video Exporter (MediaCodec Decoder -> SurfaceTexture -> OpenGL ES 2.0
 * + Subtitle Overlay Texture -> EGLExt.eglPresentationTimeANDROID -> MediaCodec H.264 Encoder)
 * with interleaved A/V muxing for instant seeking, exact duration, and 100% lip-sync.
 */
public class VideoExporter {
    public interface ProgressListener {
        void onProgress(int percent, String label);
    }

    private static final int EGL_RECORDABLE_ANDROID = 0x3142;

    private static final String VS_OES =
            "uniform mat4 uMVPMatrix;\n" +
            "uniform mat4 uSTMatrix;\n" +
            "attribute vec4 aPosition;\n" +
            "attribute vec4 aTexCoord;\n" +
            "varying vec2 vTexCoord;\n" +
            "void main() {\n" +
            "  gl_Position = uMVPMatrix * aPosition;\n" +
            "  vTexCoord = (uSTMatrix * aTexCoord).xy;\n" +
            "}\n";

    private static final String FS_OES =
            "#extension GL_OES_EGL_image_external : require\n" +
            "precision mediump float;\n" +
            "varying vec2 vTexCoord;\n" +
            "uniform samplerExternalOES sTexture;\n" +
            "void main() {\n" +
            "  gl_FragColor = texture2D(sTexture, vTexCoord);\n" +
            "}\n";

    private static final String VS_2D =
            "attribute vec4 aPosition;\n" +
            "attribute vec2 aTexCoord;\n" +
            "varying vec2 vTexCoord;\n" +
            "void main() {\n" +
            "  gl_Position = aPosition;\n" +
            "  vTexCoord = aTexCoord;\n" +
            "}\n";

    private static final String FS_2D =
            "precision mediump float;\n" +
            "varying vec2 vTexCoord;\n" +
            "uniform sampler2D sTexture;\n" +
            "void main() {\n" +
            "  gl_FragColor = texture2D(sTexture, vTexCoord);\n" +
            "}\n";

    private static final float[] QUAD_VIDEO = {
            // X, Y, U, V
            -1f, -1f, 0f, 0f,
             1f, -1f, 1f, 0f,
            -1f,  1f, 0f, 1f,
             1f,  1f, 1f, 1f
    };

    // Bitmap row 0 (top) maps to V=0, bottom row maps to V=1
    private static final float[] QUAD_OVERLAY = {
            -1f, -1f, 0f, 1f,
             1f, -1f, 1f, 1f,
            -1f,  1f, 0f, 0f,
             1f,  1f, 1f, 0f
    };

    public static String exportMp4WithSubtitles(
            Context ctx,
            Uri videoUri,
            List<SubtitleLine> lines,
            StyleConfig style,
            Typeface typeface,
            double durationSec,
            ProgressListener listener
    ) throws Exception {

        int rot = 0;
        double metaDurSec = durationSec;
        try {
            MediaMetadataRetriever mmr = new MediaMetadataRetriever();
            mmr.setDataSource(ctx, videoUri);
            String rStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            if (rStr != null) rot = Integer.parseInt(rStr);
            String dStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (dStr != null) metaDurSec = Math.max(metaDurSec, Long.parseLong(dStr) / 1000.0);
            mmr.release();
        } catch (Exception ignored) {}

        MediaExtractor vidExt = new MediaExtractor();
        vidExt.setDataSource(ctx, videoUri, null);
        int videoTrackIdx = -1;
        MediaFormat inVidFmt = null;
        for (int i = 0; i < vidExt.getTrackCount(); i++) {
            MediaFormat f = vidExt.getTrackFormat(i);
            String m = f.getString(MediaFormat.KEY_MIME);
            if (m != null && m.startsWith("video/")) {
                videoTrackIdx = i;
                inVidFmt = f;
                break;
            }
        }
        if (videoTrackIdx < 0 || inVidFmt == null) {
            vidExt.release();
            throw new IllegalStateException("تراک ویدیو پیدا نشد");
        }
        vidExt.selectTrack(videoTrackIdx);

        int rawW = inVidFmt.getInteger(MediaFormat.KEY_WIDTH);
        int rawH = inVidFmt.getInteger(MediaFormat.KEY_HEIGHT);
        int dispW = (rot == 90 || rot == 270) ? rawH : rawW;
        int dispH = (rot == 90 || rot == 270) ? rawW : rawH;

        int maxDim = style.quality != null ? style.quality.maxDim : 720;
        int outW = dispW, outH = dispH;
        if (Math.max(outW, outH) > maxDim) {
            float sc = (float) maxDim / Math.max(outW, outH);
            outW = Math.round(outW * sc);
            outH = Math.round(outH * sc);
        }
        outW = Math.max(16, (outW / 16) * 16);
        outH = Math.max(16, (outH / 16) * 16);

        int inFps = 30;
        if (inVidFmt.containsKey(MediaFormat.KEY_FRAME_RATE)) {
            try { inFps = Math.max(15, Math.min(60, inVidFmt.getInteger(MediaFormat.KEY_FRAME_RATE))); }
            catch (Exception ignored) {}
        }

        // Audio extractor for interleaved passthrough
        MediaExtractor audioExt = new MediaExtractor();
        audioExt.setDataSource(ctx, videoUri, null);
        int audioTrackIdx = -1;
        MediaFormat audioFormat = null;
        for (int i = 0; i < audioExt.getTrackCount(); i++) {
            MediaFormat f = audioExt.getTrackFormat(i);
            String m = f.getString(MediaFormat.KEY_MIME);
            if (m != null && m.startsWith("audio/")) {
                audioTrackIdx = i;
                audioFormat = f;
                break;
            }
        }
        if (audioTrackIdx >= 0) {
            audioExt.selectTrack(audioTrackIdx);
        }

        File tmpOut = new File(ctx.getCacheDir(), "babaramin_export_" + System.currentTimeMillis() + ".mp4");
        MediaMuxer muxer = new MediaMuxer(tmpOut.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        muxer.setOrientationHint(0);

        // Configure H.264 encoder
        MediaFormat encFmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, outW, outH);
        encFmt.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        encFmt.setInteger(MediaFormat.KEY_BIT_RATE, Math.max(2_200_000, outW * outH * 4));
        encFmt.setInteger(MediaFormat.KEY_FRAME_RATE, inFps);
        encFmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);

        MediaCodec encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        encoder.configure(encFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        Surface encInputSurface = encoder.createInputSurface();
        encoder.start();

        // Setup EGL on encoder surface
        EGLDisplay eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] ver = new int[2];
        if (!EGL14.eglInitialize(eglDisplay, ver, 0, ver, 1)) {
            throw new RuntimeException("خطای راه‌اندازی GPU (EGL)");
        }
        int[] cfgAttr = {
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL_RECORDABLE_ANDROID, 1,
                EGL14.EGL_NONE
        };
        EGLConfig[] configs = new EGLConfig[1];
        int[] numCfg = new int[1];
        EGL14.eglChooseConfig(eglDisplay, cfgAttr, 0, configs, 0, 1, numCfg, 0);
        int[] ctxAttr = { EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE };
        EGLContext eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttr, 0);
        int[] surfAttr = { EGL14.EGL_NONE };
        EGLSurface eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], encInputSurface, surfAttr, 0);
        if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
            throw new RuntimeException("خطای اتصال Surface گرافیکی");
        }

        // Compile GL programs & buffers
        int progOes = createProgram(VS_OES, FS_OES);
        int prog2d = createProgram(VS_2D, FS_2D);

        int[] texIds = new int[2];
        GLES20.glGenTextures(2, texIds, 0);
        int oesTexId = texIds[0];
        int overlayTexId = texIds[1];

        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlayTexId);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);

        FloatBuffer vidBuf = makeFloatBuf(QUAD_VIDEO);
        FloatBuffer ovlBuf = makeFloatBuf(QUAD_OVERLAY);

        float[] mvpMatrix = new float[16];
        Matrix.setIdentityM(mvpMatrix, 0);
        if (rot != 0) {
            Matrix.setRotateM(mvpMatrix, 0, -rot, 0f, 0f, 1f);
        }
        float[] stMatrix = new float[16];

        // SurfaceTexture + dedicated HandlerThread for hardware decoder
        HandlerThread stThread = new HandlerThread("babaramin-st");
        stThread.start();
        Handler stHandler = new Handler(stThread.getLooper());
        final Object frameSync = new Object();
        final boolean[] frameReady = { false };

        SurfaceTexture surfaceTexture = new SurfaceTexture(oesTexId);
        surfaceTexture.setOnFrameAvailableListener(st -> {
            synchronized (frameSync) {
                frameReady[0] = true;
                frameSync.notifyAll();
            }
        }, stHandler);
        Surface decSurface = new Surface(surfaceTexture);

        // Configure hardware video decoder directly to SurfaceTexture
        String inMime = inVidFmt.getString(MediaFormat.KEY_MIME);
        MediaCodec decoder = MediaCodec.createDecoderByType(inMime);
        decoder.configure(inVidFmt, decSurface, null, 0);
        decoder.start();

        // Reusable transparent overlay Bitmap & Canvas
        Bitmap overlayBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        Canvas overlayCanvas = new Canvas(overlayBmp);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, overlayBmp, 0);

        SubtitleRenderer subRenderer = new SubtitleRenderer();

        MediaCodec.BufferInfo decInfo = new MediaCodec.BufferInfo();
        MediaCodec.BufferInfo encInfo = new MediaCodec.BufferInfo();
        ByteBuffer audioBuf = ByteBuffer.allocateDirect(512 * 1024);
        MediaCodec.BufferInfo audioInfo = new MediaCodec.BufferInfo();

        int muxVideoTrack = -1;
        int muxAudioTrack = -1;
        boolean muxStarted = false;
        boolean audioDone = (audioTrackIdx < 0);
        long firstVideoPtsUs = Long.MIN_VALUE;
        long lastVideoPtsUs = -1;
        long firstAudioPtsUs = Long.MIN_VALUE;
        long lastAudioPtsUs = -1;
        int audioPacketsWritten = 0;
        long totalDurUs = (long) (Math.max(1.0, metaDurSec) * 1_000_000L);

        boolean sawInEOS = false;
        boolean sawOutEOS = false;
        int frameCount = 0;
        String lastOverlayKey = "__init__";

        while (!sawOutEOS) {
            if (!sawInEOS) {
                int inIdx = decoder.dequeueInputBuffer(10000);
                if (inIdx >= 0) {
                    ByteBuffer inBuf = decoder.getInputBuffer(inIdx);
                    int sz = vidExt.readSampleData(inBuf, 0);
                    if (sz < 0) {
                        decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        sawInEOS = true;
                    } else {
                        decoder.queueInputBuffer(inIdx, 0, sz, vidExt.getSampleTime(), 0);
                        vidExt.advance();
                    }
                }
            }

            int decIdx = decoder.dequeueOutputBuffer(decInfo, 10000);
            if (decIdx >= 0) {
                boolean doRender = (decInfo.size > 0);
                synchronized (frameSync) {
                    if (doRender) frameReady[0] = false;
                }
                decoder.releaseOutputBuffer(decIdx, doRender);

                if (doRender) {
                    boolean got = false;
                    synchronized (frameSync) {
                        long deadline = System.currentTimeMillis() + 2000;
                        while (!frameReady[0]) {
                            long rem = deadline - System.currentTimeMillis();
                            if (rem <= 0) break;
                            frameSync.wait(rem);
                        }
                        got = frameReady[0];
                        frameReady[0] = false;
                    }
                    if (got) {
                        surfaceTexture.updateTexImage();
                        surfaceTexture.getTransformMatrix(stMatrix);

                        long rawPtsUs = decInfo.presentationTimeUs;
                        if (firstVideoPtsUs == Long.MIN_VALUE) firstVideoPtsUs = rawPtsUs;
                        long relPtsUs = Math.max(0L, rawPtsUs - firstVideoPtsUs);
                        if (relPtsUs <= lastVideoPtsUs) relPtsUs = lastVideoPtsUs + 1000L;
                        lastVideoPtsUs = relPtsUs;
                        double tSec = relPtsUs / 1_000_000.0;

                        // Redraw & upload subtitle overlay ONLY when visual state changes!
                        String ovlKey = subRenderer.computeStateKey(lines, style, tSec);
                        if (!ovlKey.equals(lastOverlayKey)) {
                            lastOverlayKey = ovlKey;
                            overlayCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
                            subRenderer.draw(overlayCanvas, outW, outH, lines, style, typeface, tSec, false);
                            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, overlayTexId);
                            GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, overlayBmp);
                        }

                        // Draw GPU video frame + alpha-blended subtitle overlay
                        GLES20.glViewport(0, 0, outW, outH);
                        GLES20.glClearColor(0f, 0f, 0f, 1f);
                        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);

                        GLES20.glDisable(GLES20.GL_BLEND);
                        drawOesQuad(progOes, oesTexId, vidBuf, mvpMatrix, stMatrix);

                        GLES20.glEnable(GLES20.GL_BLEND);
                        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
                        draw2dQuad(prog2d, overlayTexId, ovlBuf);
                        GLES20.glDisable(GLES20.GL_BLEND);

                        // CRITICAL: Stamp exact original video presentation timestamp in nanoseconds!
                        EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, relPtsUs * 1000L);
                        EGL14.eglSwapBuffers(eglDisplay, eglSurface);
                        frameCount++;

                        // Drain encoder
                        while (true) {
                            int outIdx = encoder.dequeueOutputBuffer(encInfo, 0);
                            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) break;
                            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                                muxVideoTrack = muxer.addTrack(encoder.getOutputFormat());
                                if (audioTrackIdx >= 0 && audioFormat != null) {
                                    try {
                                        muxAudioTrack = muxer.addTrack(audioFormat);
                                    } catch (Exception ignored) {
                                        muxAudioTrack = -1;
                                        audioDone = true;
                                    }
                                }
                                muxer.start();
                                muxStarted = true;
                            } else if (outIdx >= 0) {
                                ByteBuffer buf = encoder.getOutputBuffer(outIdx);
                                if ((encInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) encInfo.size = 0;
                                if (encInfo.size > 0 && muxStarted) {
                                    buf.position(encInfo.offset);
                                    buf.limit(encInfo.offset + encInfo.size);
                                    muxer.writeSampleData(muxVideoTrack, buf, encInfo);
                                }
                                encoder.releaseOutputBuffer(outIdx, false);
                            }
                        }

                        // Interleave audio packets up to current video timestamp
                        if (muxStarted && !audioDone && muxAudioTrack >= 0) {
                            while (!audioDone) {
                                if (audioExt.getSampleTrackIndex() < 0) {
                                    audioDone = true;
                                    break;
                                }
                                long aSampleTime = audioExt.getSampleTime();
                                if (firstAudioPtsUs == Long.MIN_VALUE) firstAudioPtsUs = aSampleTime;
                                long relAudioUs = Math.max(0L, aSampleTime - firstAudioPtsUs);
                                if (relAudioUs > relPtsUs + 150_000L) break;

                                audioBuf.clear();
                                int aSz = audioExt.readSampleData(audioBuf, 0);
                                if (aSz < 0) {
                                    audioDone = true;
                                    break;
                                }
                                if (relAudioUs <= lastAudioPtsUs) relAudioUs = lastAudioPtsUs + 1L;
                                lastAudioPtsUs = relAudioUs;
                                audioBuf.position(0);
                                audioBuf.limit(aSz);
                                audioInfo.offset = 0;
                                audioInfo.size = aSz;
                                audioInfo.presentationTimeUs = relAudioUs;
                                int extFlags = audioExt.getSampleFlags();
                                audioInfo.flags = ((extFlags & MediaExtractor.SAMPLE_FLAG_SYNC) != 0)
                                        ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                                muxer.writeSampleData(muxAudioTrack, audioBuf, audioInfo);
                                audioPacketsWritten++;
                                if (!audioExt.advance()) {
                                    audioDone = true;
                                }
                            }
                        }

                        if (listener != null && frameCount % 10 == 0) {
                            int pct = Math.min(92, (int) ((relPtsUs * 92L) / totalDurUs));
                            listener.onProgress(pct, "در حال رندر GPU سریع... " + pct + "%");
                        }
                    }
                }

                if ((decInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    sawOutEOS = true;
                }
            }
        }

        // Flush remaining encoded video frames
        encoder.signalEndOfInputStream();
        while (true) {
            int outIdx = encoder.dequeueOutputBuffer(encInfo, 10000);
            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) break;
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !muxStarted) {
                muxVideoTrack = muxer.addTrack(encoder.getOutputFormat());
                if (audioTrackIdx >= 0 && audioFormat != null) {
                    try {
                        muxAudioTrack = muxer.addTrack(audioFormat);
                    } catch (Exception ignored) {
                        muxAudioTrack = -1;
                        audioDone = true;
                    }
                }
                muxer.start();
                muxStarted = true;
            } else if (outIdx >= 0) {
                ByteBuffer buf = encoder.getOutputBuffer(outIdx);
                if ((encInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) encInfo.size = 0;
                if (encInfo.size > 0 && muxStarted) {
                    buf.position(encInfo.offset);
                    buf.limit(encInfo.offset + encInfo.size);
                    muxer.writeSampleData(muxVideoTrack, buf, encInfo);
                }
                encoder.releaseOutputBuffer(outIdx, false);
                if ((encInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
            }
        }

        // Write any remaining audio up to end of video
        if (muxStarted && !audioDone && muxAudioTrack >= 0) {
            long maxAudioUs = Math.max(lastVideoPtsUs, totalDurUs) + 300_000L;
            while (audioExt.getSampleTrackIndex() >= 0) {
                long aSampleTime = audioExt.getSampleTime();
                if (firstAudioPtsUs == Long.MIN_VALUE) firstAudioPtsUs = aSampleTime;
                long relAudioUs = Math.max(0L, aSampleTime - firstAudioPtsUs);
                if (relAudioUs > maxAudioUs) break;
                audioBuf.clear();
                int aSz = audioExt.readSampleData(audioBuf, 0);
                if (aSz < 0) break;
                if (relAudioUs <= lastAudioPtsUs) relAudioUs = lastAudioPtsUs + 1L;
                lastAudioPtsUs = relAudioUs;
                audioBuf.position(0);
                audioBuf.limit(aSz);
                audioInfo.offset = 0;
                audioInfo.size = aSz;
                audioInfo.presentationTimeUs = relAudioUs;
                int extFlags = audioExt.getSampleFlags();
                audioInfo.flags = ((extFlags & MediaExtractor.SAMPLE_FLAG_SYNC) != 0)
                        ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                muxer.writeSampleData(muxAudioTrack, audioBuf, audioInfo);
                audioPacketsWritten++;
                if (!audioExt.advance()) break;
            }
        }

        // Cleanup resources
        overlayBmp.recycle();
        decoder.stop();
        decoder.release();
        decSurface.release();
        surfaceTexture.release();
        stThread.quitSafely();
        vidExt.release();
        audioExt.release();
        encoder.stop();
        encoder.release();
        EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
        EGL14.eglDestroySurface(eglDisplay, eglSurface);
        EGL14.eglDestroyContext(eglDisplay, eglContext);
        EGL14.eglTerminate(eglDisplay);
        encInputSurface.release();
        if (muxStarted) muxer.stop();
        muxer.release();

        String fileName = "BabaRaminSub_" + System.currentTimeMillis() + ".mp4";
        String savedPath = saveToGallery(ctx, tmpOut, fileName);
        tmpOut.delete();
        String suffix = audioPacketsWritten > 0 ? " (با صدا ✓)" : " (بدون تراک صدا)";
        if (listener != null) listener.onProgress(100, "ذخیره شد در گالری" + suffix);
        return savedPath + suffix;
    }

    private static void drawOesQuad(int prog, int texId, FloatBuffer buf, float[] mvp, float[] st) {
        GLES20.glUseProgram(prog);
        int aPos = GLES20.glGetAttribLocation(prog, "aPosition");
        int aTex = GLES20.glGetAttribLocation(prog, "aTexCoord");
        int uMvp = GLES20.glGetUniformLocation(prog, "uMVPMatrix");
        int uSt = GLES20.glGetUniformLocation(prog, "uSTMatrix");

        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
        GLES20.glUniformMatrix4fv(uSt, 1, false, st, 0);

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId);

        buf.position(0);
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, buf);
        GLES20.glEnableVertexAttribArray(aPos);
        buf.position(2);
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 16, buf);
        GLES20.glEnableVertexAttribArray(aTex);

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    private static void draw2dQuad(int prog, int texId, FloatBuffer buf) {
        GLES20.glUseProgram(prog);
        int aPos = GLES20.glGetAttribLocation(prog, "aPosition");
        int aTex = GLES20.glGetAttribLocation(prog, "aTexCoord");

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId);

        buf.position(0);
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, buf);
        GLES20.glEnableVertexAttribArray(aPos);
        buf.position(2);
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 16, buf);
        GLES20.glEnableVertexAttribArray(aTex);

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    private static FloatBuffer makeFloatBuf(float[] arr) {
        FloatBuffer fb = ByteBuffer.allocateDirect(arr.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(arr).position(0);
        return fb;
    }

    private static int createProgram(String vs, String fs) {
        int v = compileShader(GLES20.GL_VERTEX_SHADER, vs);
        int f = compileShader(GLES20.GL_FRAGMENT_SHADER, fs);
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, v);
        GLES20.glAttachShader(p, f);
        GLES20.glLinkProgram(p);
        return p;
    }

    private static int compileShader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        return s;
    }

    private static String saveToGallery(Context ctx, File src, String fileName) throws Exception {
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.Video.Media.DISPLAY_NAME, fileName);
        cv.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        if (Build.VERSION.SDK_INT >= 29) {
            cv.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/BabaRaminSub");
        }
        Uri outUri = ctx.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv);
        if (outUri == null) throw new IllegalStateException("خطا در ذخیره ویدیو در گالری");
        try (FileInputStream fis = new FileInputStream(src);
             OutputStream os = ctx.getContentResolver().openOutputStream(outUri)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = fis.read(buf)) > 0) os.write(buf, 0, n);
        }
        return "Movies/BabaRaminSub/" + fileName;
    }
}
