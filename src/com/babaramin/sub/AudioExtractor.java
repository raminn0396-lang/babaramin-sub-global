package com.babaramin.sub;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * High-speed, zero-disk-I/O streaming audio extractor & 16kHz mono float32 resampler.
 * - Single-pass MediaExtractor + MediaCodec (never reopens decoder per chunk).
 * - Bulk ShortBuffer -> short[] copy (5x-10x faster than per-sample DirectByteBuffer.getShort).
 * - Emits fixed-size RAM chunks (e.g. 60s = ~3.8 MB) with smooth live progress callbacks.
 */
public class AudioExtractor {
    private static final int TARGET_RATE = 16000;

    public interface ProgressListener {
        void onProgress(int percent, double currentSec, double totalSec);
    }

    public interface ChunkListener {
        void onExtractProgress(int percent, double currentSec, double totalSec);
        void onChunkReady(float[] pcm16k, double chunkStartSec, double chunkEndSec, double totalDurSec) throws Exception;
    }

    public static float[] extract16kMonoFloat(Context ctx, Uri uri) throws Exception {
        return extractRange16kMonoFloat(ctx, uri, 0.0, Double.MAX_VALUE, null);
    }

    public static float[] extract16kMonoFloat(Context ctx, Uri uri, ProgressListener listener) throws Exception {
        return extractRange16kMonoFloat(ctx, uri, 0.0, Double.MAX_VALUE, listener);
    }

    /**
     * Single-pass streaming extraction: decodes the audio track once from start to end,
     * downmixing & resampling in RAM using bulk short[] reads, and emits chunks of `chunkSec`
     * seconds directly to the listener so transcription starts within seconds and RAM stays low.
     */
    public static double stream16kMonoChunks(Context ctx, Uri uri, double chunkSec,
                                             AtomicBoolean cancelFlag, ChunkListener listener) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;

        try {
            extractor.setDataSource(ctx, uri, null);

            int audioTrack = -1;
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    audioTrack = i;
                    format = f;
                    break;
                }
            }
            if (audioTrack < 0 || format == null) {
                throw new IllegalStateException("No audio track found in this video");
            }

            long durationUs = format.containsKey(MediaFormat.KEY_DURATION)
                    ? format.getLong(MediaFormat.KEY_DURATION) : 0L;
            double totalDurSec = durationUs > 0 ? (durationUs / 1_000_000.0) : 0.0;

            extractor.selectTrack(audioTrack);

            String mime = format.getString(MediaFormat.KEY_MIME);
            int srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = Math.max(1, format.getInteger(MediaFormat.KEY_CHANNEL_COUNT));

            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(format, null, null, 0);
            codec.start();

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean sawInputEOS = false;
            boolean sawOutputEOS = false;

            double step = (double) srcRate / TARGET_RATE;
            double pos = 0.0;
            boolean havePrev = false;
            float prevSample = 0f;
            long inputFrameIdx = 0;

            int targetChunkSamples = Math.max(TARGET_RATE * 10, (int) Math.round(chunkSec * TARGET_RATE));
            float[] chunkBuf = new float[targetChunkSamples];
            int chunkPos = 0;
            long emittedSamples = 0;

            short[] pcmShorts = new short[16384];
            int lastPct = -1;
            long lastNotifyMs = 0L;
            final float inv32768 = 1.0f / 32768.0f;

            while (!sawOutputEOS) {
                if (cancelFlag != null && cancelFlag.get()) {
                    throw new InterruptedException("Cancelled");
                }

                if (!sawInputEOS) {
                    int inIdx = codec.dequeueInputBuffer(2000);
                    if (inIdx >= 0) {
                        ByteBuffer inBuf = codec.getInputBuffer(inIdx);
                        int sampleSize = extractor.readSampleData(inBuf, 0);
                        long sampleTime = extractor.getSampleTime();
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            sawInputEOS = true;
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, sampleTime, 0);
                            extractor.advance();
                        }
                    }
                }

                int outIdx = codec.dequeueOutputBuffer(info, 2000);
                if (outIdx >= 0) {
                    if (info.size > 0) {
                        ByteBuffer outBuf = codec.getOutputBuffer(outIdx);
                        outBuf.position(info.offset);
                        outBuf.limit(info.offset + info.size);
                        outBuf.order(ByteOrder.LITTLE_ENDIAN);

                        int totalShorts = info.size >> 1;
                        if (pcmShorts.length < totalShorts) {
                            pcmShorts = new short[totalShorts];
                        }
                        outBuf.asShortBuffer().get(pcmShorts, 0, totalShorts);

                        int framesInChunk = totalShorts / channels;
                        if (channels == 1) {
                            for (int f = 0; f < framesInChunk; f++) {
                                float curSample = pcmShorts[f] * inv32768;
                                if (!havePrev) {
                                    prevSample = curSample;
                                    havePrev = true;
                                }
                                while (pos <= inputFrameIdx) {
                                    double frac = pos - (inputFrameIdx - 1);
                                    if (frac < 0.0) frac = 0.0;
                                    else if (frac > 1.0) frac = 1.0;
                                    chunkBuf[chunkPos++] = (float) (prevSample + (curSample - prevSample) * frac);
                                    if (chunkPos == targetChunkSamples) {
                                        double cStart = emittedSamples / (double) TARGET_RATE;
                                        emittedSamples += chunkPos;
                                        double cEnd = emittedSamples / (double) TARGET_RATE;
                                        if (listener != null) {
                                            listener.onChunkReady(Arrays.copyOf(chunkBuf, chunkPos), cStart, cEnd, Math.max(totalDurSec, cEnd));
                                        }
                                        chunkPos = 0;
                                    }
                                    pos += step;
                                }
                                prevSample = curSample;
                                inputFrameIdx++;
                            }
                        } else if (channels == 2) {
                            final float inv65536 = 0.5f * inv32768;
                            int idx = 0;
                            for (int f = 0; f < framesInChunk; f++) {
                                float curSample = (pcmShorts[idx] + pcmShorts[idx + 1]) * inv65536;
                                idx += 2;
                                if (!havePrev) {
                                    prevSample = curSample;
                                    havePrev = true;
                                }
                                while (pos <= inputFrameIdx) {
                                    double frac = pos - (inputFrameIdx - 1);
                                    if (frac < 0.0) frac = 0.0;
                                    else if (frac > 1.0) frac = 1.0;
                                    chunkBuf[chunkPos++] = (float) (prevSample + (curSample - prevSample) * frac);
                                    if (chunkPos == targetChunkSamples) {
                                        double cStart = emittedSamples / (double) TARGET_RATE;
                                        emittedSamples += chunkPos;
                                        double cEnd = emittedSamples / (double) TARGET_RATE;
                                        if (listener != null) {
                                            listener.onChunkReady(Arrays.copyOf(chunkBuf, chunkPos), cStart, cEnd, Math.max(totalDurSec, cEnd));
                                        }
                                        chunkPos = 0;
                                    }
                                    pos += step;
                                }
                                prevSample = curSample;
                                inputFrameIdx++;
                            }
                        } else {
                            final float invCh = inv32768 / channels;
                            int idx = 0;
                            for (int f = 0; f < framesInChunk; f++) {
                                float sum = 0f;
                                for (int c = 0; c < channels; c++) {
                                    sum += pcmShorts[idx++];
                                }
                                float curSample = sum * invCh;
                                if (!havePrev) {
                                    prevSample = curSample;
                                    havePrev = true;
                                }
                                while (pos <= inputFrameIdx) {
                                    double frac = pos - (inputFrameIdx - 1);
                                    if (frac < 0.0) frac = 0.0;
                                    else if (frac > 1.0) frac = 1.0;
                                    chunkBuf[chunkPos++] = (float) (prevSample + (curSample - prevSample) * frac);
                                    if (chunkPos == targetChunkSamples) {
                                        double cStart = emittedSamples / (double) TARGET_RATE;
                                        emittedSamples += chunkPos;
                                        double cEnd = emittedSamples / (double) TARGET_RATE;
                                        if (listener != null) {
                                            listener.onChunkReady(Arrays.copyOf(chunkBuf, chunkPos), cStart, cEnd, Math.max(totalDurSec, cEnd));
                                        }
                                        chunkPos = 0;
                                    }
                                    pos += step;
                                }
                                prevSample = curSample;
                                inputFrameIdx++;
                            }
                        }

                        if (listener != null && totalDurSec > 0.1) {
                            double curSec = info.presentationTimeUs / 1_000_000.0;
                            int pct = (int) Math.min(99, Math.max(1, (curSec * 100.0) / totalDurSec));
                            long now = System.currentTimeMillis();
                            if (pct != lastPct && (now - lastNotifyMs >= 80 || pct - lastPct >= 2)) {
                                lastPct = pct;
                                lastNotifyMs = now;
                                listener.onExtractProgress(pct, curSec, totalDurSec);
                            }
                        }
                    }

                    codec.releaseOutputBuffer(outIdx, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        sawOutputEOS = true;
                    }
                } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = codec.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        srcRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        step = (double) srcRate / TARGET_RATE;
                    }
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channels = Math.max(1, of.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                    }
                }
            }

            if (chunkPos > 0) {
                double cStart = emittedSamples / (double) TARGET_RATE;
                emittedSamples += chunkPos;
                double cEnd = emittedSamples / (double) TARGET_RATE;
                if (listener != null) {
                    listener.onChunkReady(Arrays.copyOf(chunkBuf, chunkPos), cStart, cEnd, Math.max(totalDurSec, cEnd));
                }
            }

            return Math.max(totalDurSec, emittedSamples / (double) TARGET_RATE);
        } finally {
            if (codec != null) {
                try { codec.stop(); } catch (Exception ignored) {}
                try { codec.release(); } catch (Exception ignored) {}
            }
            try { extractor.release(); } catch (Exception ignored) {}
        }
    }

    /**
     * Backward-compatible range extractor upgraded to bulk short[] reads and in-memory buffer.
     */
    public static float[] extractRange16kMonoFloat(Context ctx, Uri uri,
                                                   double startSec, double endSec,
                                                   ProgressListener listener) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;

        try {
            extractor.setDataSource(ctx, uri, null);

            int audioTrack = -1;
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    audioTrack = i;
                    format = f;
                    break;
                }
            }
            if (audioTrack < 0 || format == null) {
                throw new IllegalStateException("No audio track found in this video");
            }

            long durationUs = format.containsKey(MediaFormat.KEY_DURATION)
                    ? format.getLong(MediaFormat.KEY_DURATION) : 0L;
            double fileDurSec = durationUs / 1_000_000.0;
            double rangeStartSec = Math.max(0.0, startSec);
            double rangeEndSec = (endSec == Double.MAX_VALUE || (fileDurSec > 0 && endSec > fileDurSec))
                    ? (fileDurSec > 0 ? fileDurSec : Double.MAX_VALUE)
                    : endSec;
            double rangeLenSec = (rangeEndSec < Double.MAX_VALUE)
                    ? Math.max(0.1, rangeEndSec - rangeStartSec) : 0.0;

            long startUs = (long) (rangeStartSec * 1_000_000.0);
            long endUs = (rangeEndSec < Double.MAX_VALUE)
                    ? (long) (rangeEndSec * 1_000_000.0) : Long.MAX_VALUE;

            extractor.selectTrack(audioTrack);
            if (startUs > 0) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }

            String mime = format.getString(MediaFormat.KEY_MIME);
            int srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = Math.max(1, format.getInteger(MediaFormat.KEY_CHANNEL_COUNT));

            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(format, null, null, 0);
            codec.start();

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean sawInputEOS = false;
            boolean sawOutputEOS = false;

            double step = (double) srcRate / TARGET_RATE;
            double pos = 0.0;
            boolean havePrev = false;
            float prevSample = 0f;
            long inputFrameIdx = 0;

            int initCap = rangeLenSec > 0 ? Math.min(TARGET_RATE * 600, (int) (rangeLenSec * TARGET_RATE) + 16000) : (TARGET_RATE * 60);
            float[] out = new float[Math.max(16000, initCap)];
            int outLen = 0;
            short[] pcmShorts = new short[16384];
            int lastPct = -1;
            final float inv32768 = 1.0f / 32768.0f;

            while (!sawOutputEOS) {
                if (!sawInputEOS) {
                    int inIdx = codec.dequeueInputBuffer(2000);
                    if (inIdx >= 0) {
                        ByteBuffer inBuf = codec.getInputBuffer(inIdx);
                        int sampleSize = extractor.readSampleData(inBuf, 0);
                        long sampleTime = extractor.getSampleTime();
                        if (sampleSize < 0 || (endUs < Long.MAX_VALUE && sampleTime > endUs + 500_000L)) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            sawInputEOS = true;
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, sampleTime, 0);
                            extractor.advance();
                        }
                    }
                }

                int outIdx = codec.dequeueOutputBuffer(info, 2000);
                if (outIdx >= 0) {
                    if (info.size > 0) {
                        long ptsUs = info.presentationTimeUs;
                        boolean inRange = ptsUs >= startUs - 50_000L && ptsUs <= endUs;

                        if (inRange) {
                            ByteBuffer outBuf = codec.getOutputBuffer(outIdx);
                            outBuf.position(info.offset);
                            outBuf.limit(info.offset + info.size);
                            outBuf.order(ByteOrder.LITTLE_ENDIAN);

                            int totalShorts = info.size >> 1;
                            if (pcmShorts.length < totalShorts) {
                                pcmShorts = new short[totalShorts];
                            }
                            outBuf.asShortBuffer().get(pcmShorts, 0, totalShorts);

                            int framesInChunk = totalShorts / channels;
                            final float invCh = inv32768 / channels;
                            int idx = 0;
                            for (int f = 0; f < framesInChunk; f++) {
                                float sum = 0f;
                                for (int c = 0; c < channels; c++) {
                                    sum += pcmShorts[idx++];
                                }
                                float curSample = sum * invCh;
                                if (!havePrev) {
                                    prevSample = curSample;
                                    havePrev = true;
                                }
                                while (pos <= inputFrameIdx) {
                                    double frac = pos - (inputFrameIdx - 1);
                                    if (frac < 0.0) frac = 0.0;
                                    else if (frac > 1.0) frac = 1.0;
                                    if (outLen >= out.length) {
                                        out = Arrays.copyOf(out, out.length + (TARGET_RATE * 30));
                                    }
                                    out[outLen++] = (float) (prevSample + (curSample - prevSample) * frac);
                                    pos += step;
                                }
                                prevSample = curSample;
                                inputFrameIdx++;
                            }
                        }

                        if (listener != null && rangeLenSec > 0) {
                            double curSec = Math.max(0.0, (ptsUs / 1_000_000.0) - rangeStartSec);
                            int pct = (int) Math.min(100, (curSec * 100.0) / rangeLenSec);
                            if (pct != lastPct) {
                                lastPct = pct;
                                listener.onProgress(pct, curSec, rangeLenSec);
                            }
                        }
                        if (endUs < Long.MAX_VALUE && ptsUs > endUs) {
                            sawOutputEOS = true;
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        sawOutputEOS = true;
                    }
                } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = codec.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        srcRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        step = (double) srcRate / TARGET_RATE;
                    }
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channels = Math.max(1, of.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                    }
                }
            }

            if (listener != null && rangeLenSec > 0) {
                listener.onProgress(100, rangeLenSec, rangeLenSec);
            }
            return Arrays.copyOf(out, outLen);
        } finally {
            if (codec != null) {
                try { codec.stop(); } catch (Exception ignored) {}
                try { codec.release(); } catch (Exception ignored) {}
            }
            try { extractor.release(); } catch (Exception ignored) {}
        }
    }
}
