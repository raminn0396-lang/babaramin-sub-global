package com.babaramin.sub;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.channels.FileChannel;

/**
 * High-speed, low-memory streaming audio extractor & 16kHz mono float32 resampler.
 * - Uses bulk ByteBuffer/FileChannel I/O (~10x faster than per-sample DataOutputStream).
 * - Supports optional time range [startSec, endSec] for chunked processing of long movies.
 * - Reports live percentage progress via ProgressListener.
 */
public class AudioExtractor {
    private static final int TARGET_RATE = 16000;
    private static final int OUT_CHUNK_FLOATS = 16384; // 64 KB bulk write buffer

    public interface ProgressListener {
        void onProgress(int percent, double currentSec, double totalSec);
    }

    public static float[] extract16kMonoFloat(Context ctx, Uri uri) throws Exception {
        return extractRange16kMonoFloat(ctx, uri, 0.0, Double.MAX_VALUE, null);
    }

    public static float[] extract16kMonoFloat(Context ctx, Uri uri, ProgressListener listener) throws Exception {
        return extractRange16kMonoFloat(ctx, uri, 0.0, Double.MAX_VALUE, listener);
    }

    public static float[] extractRange16kMonoFloat(Context ctx, Uri uri,
                                                   double startSec, double endSec,
                                                   ProgressListener listener) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        File tmpFile = File.createTempFile("babaramin_pcm16k_", ".f32", ctx.getCacheDir());
        int totalOutSamples = 0;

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

            ByteBuffer writeBytes = ByteBuffer.allocateDirect(OUT_CHUNK_FLOATS * 4)
                    .order(ByteOrder.nativeOrder());
            FloatBuffer writeFloats = writeBytes.asFloatBuffer();
            int lastPct = -1;

            try (FileOutputStream fos = new FileOutputStream(tmpFile);
                 FileChannel outCh = fos.getChannel()) {

                while (!sawOutputEOS) {
                    if (!sawInputEOS) {
                        int inIdx = codec.dequeueInputBuffer(10000);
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

                    int outIdx = codec.dequeueOutputBuffer(info, 10000);
                    if (outIdx >= 0) {
                        if (info.size > 0) {
                            long ptsUs = info.presentationTimeUs;
                            boolean inRange = ptsUs >= startUs - 50_000L && ptsUs <= endUs;

                            if (inRange) {
                                ByteBuffer outBuf = codec.getOutputBuffer(outIdx);
                                outBuf.position(info.offset);
                                outBuf.limit(info.offset + info.size);
                                outBuf.order(ByteOrder.LITTLE_ENDIAN);

                                int frameBytes = 2 * channels;
                                int framesInChunk = info.size / frameBytes;

                                for (int f = 0; f < framesInChunk; f++) {
                                    float sum = 0f;
                                    for (int c = 0; c < channels; c++) {
                                        sum += outBuf.getShort() / 32768.0f;
                                    }
                                    float curSample = sum / channels;

                                    if (!havePrev) {
                                        prevSample = curSample;
                                        havePrev = true;
                                    }

                                    while (pos <= inputFrameIdx) {
                                        double frac = pos - (inputFrameIdx - 1);
                                        if (frac < 0.0) frac = 0.0;
                                        if (frac > 1.0) frac = 1.0;
                                        writeFloats.put((float) (prevSample + (curSample - prevSample) * frac));
                                        totalOutSamples++;
                                        if (!writeFloats.hasRemaining()) {
                                            writeBytes.position(0);
                                            writeBytes.limit(writeFloats.position() * 4);
                                            while (writeBytes.hasRemaining()) outCh.write(writeBytes);
                                            writeFloats.clear();
                                        }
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

                // Flush remaining samples
                int rem = writeFloats.position();
                if (rem > 0) {
                    writeBytes.position(0);
                    writeBytes.limit(rem * 4);
                    while (writeBytes.hasRemaining()) outCh.write(writeBytes);
                }
            }

            if (listener != null && rangeLenSec > 0) {
                listener.onProgress(100, rangeLenSec, rangeLenSec);
            }

            // Bulk read back in 64 KB blocks
            float[] result = new float[totalOutSamples];
            ByteBuffer readBytes = ByteBuffer.allocateDirect(OUT_CHUNK_FLOATS * 4)
                    .order(ByteOrder.nativeOrder());
            int off = 0;
            try (FileInputStream fis = new FileInputStream(tmpFile);
                 FileChannel inCh = fis.getChannel()) {
                while (off < totalOutSamples) {
                    readBytes.clear();
                    int wantBytes = Math.min(readBytes.capacity(), (totalOutSamples - off) * 4);
                    readBytes.limit(wantBytes);
                    int n = inCh.read(readBytes);
                    if (n <= 0) break;
                    readBytes.flip();
                    int nFloats = n / 4;
                    readBytes.asFloatBuffer().get(result, off, nFloats);
                    off += nFloats;
                }
            }
            return result;
        } finally {
            if (codec != null) {
                try { codec.stop(); } catch (Exception ignored) {}
                try { codec.release(); } catch (Exception ignored) {}
            }
            try { extractor.release(); } catch (Exception ignored) {}
            if (tmpFile.exists()) tmpFile.delete();
        }
    }
}
