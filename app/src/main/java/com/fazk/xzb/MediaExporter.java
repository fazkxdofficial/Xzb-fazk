package com.fazk.xzb;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;

/** Real on-device export: photo scaling/compression and video transcoding (MediaCodec + MediaMuxer). */
public final class MediaExporter {
    public interface Callback {
        void onProgress(int percent, String message);
    }

    public static final class Result {
        public Uri uri;
        public File file;
        public String fileName;
        public String note = "";
    }

    private MediaExporter() {}

    public static Result export(Context ctx, Uri uri, MediaInfo info, int quality, int fps,
                                boolean hevc, String baseName, String imageFormat, Callback cb) throws Exception {
        String base = AppConfig.sanitize(baseName);
        if (info.isPhoto()) {
            return exportPhoto(ctx, uri, info, quality, base, imageFormat, cb);
        }
        if (!info.isVideo()) {
            throw new IOException("Selected file is neither video nor photo");
        }
        return exportVideo(ctx, uri, info, quality, fps, hevc, base, cb);
    }

    private static Result exportPhoto(Context ctx, Uri uri, MediaInfo info, int quality,
                                      String base, String imageFormat, Callback cb) throws Exception {
        String ext = imageFormat;
        if (!ext.equals("png") && !ext.equals("webp")) ext = "jpg";
        String mime = ext.equals("png") ? "image/png" : ext.equals("webp") ? "image/webp" : "image/jpeg";
        String fileName = base + "." + ext;
        cb.onProgress(10, "Decoding photo...");

        Bitmap bitmap;
        InputStream is = ctx.getContentResolver().openInputStream(uri);
        try {
            if (is == null) throw new IOException("Cannot open photo");
            bitmap = BitmapFactory.decodeStream(is);
        } finally {
            if (is != null) try { is.close(); } catch (Exception ignored) {}
        }
        if (bitmap == null) throw new IOException("Could not decode photo");

        if (info.rotation != 0) {
            Matrix m = new Matrix();
            m.postRotate(info.rotation);
            Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), m, true);
            if (rotated != bitmap) bitmap.recycle();
            bitmap = rotated;
        }

        if (quality >= 144 && Math.max(bitmap.getWidth(), bitmap.getHeight()) != quality) {
            float scale = (float) quality / Math.max(bitmap.getWidth(), bitmap.getHeight());
            int w = Math.max(1, Math.round(bitmap.getWidth() * scale));
            int h = Math.max(1, Math.round(bitmap.getHeight() * scale));
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, w, h, true);
            if (scaled != bitmap) bitmap.recycle();
            bitmap = scaled;
        }

        cb.onProgress(65, "Encoding " + ext.toUpperCase() + "...");
        DownloadTarget target = DownloadTarget.create(ctx, fileName, mime);
        boolean ok = false;
        try {
            OutputStream os = target.stream();
            Bitmap.CompressFormat fmt = ext.equals("png") ? Bitmap.CompressFormat.PNG
                    : ext.equals("webp") ? Bitmap.CompressFormat.WEBP : Bitmap.CompressFormat.JPEG;
            if (!bitmap.compress(fmt, ext.equals("png") ? 100 : 92, os)) {
                throw new IOException("Bitmap compression failed");
            }
            os.flush();
            ok = true;
        } finally {
            bitmap.recycle();
            target.finish(ctx, ok);
        }
        cb.onProgress(100, "Saved to Downloads");
        Result res = new Result();
        res.uri = target.uri();
        res.file = target.file();
        res.fileName = fileName;
        res.note = bitmap.getWidth() + "x" + bitmap.getHeight();
        return res;
    }

    private static Result exportVideo(Context ctx, Uri srcUri, MediaInfo info, int quality, int fps,
                                      boolean hevc, String base, Callback cb) throws Exception {
        String outMime = hevc ? "video/hevc" : "video/avc";
        String note = "";
        if (!hasSurfaceEncoder(outMime)) {
            if (hevc) {
                outMime = "video/avc";
                note = "HEVC encoder unavailable; used H.264/AVC";
            } else {
                throw new IOException("No H.264/AVC hardware encoder on this device");
            }
        }
        String fileName = base + ".mp4";

        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
        MediaCodec encoder = null;
        MediaMuxer muxer = null;
        DownloadTarget target = null;
        boolean success = false;
        int outW = 0, outH = 0;

        try {
            extractor.setDataSource(ctx, srcUri, null);
            int videoTrack = -1;
            int audioTrack = -1;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String m = f.getString(MediaFormat.KEY_MIME);
                if (m == null) continue;
                if (videoTrack < 0 && m.startsWith("video/")) videoTrack = i;
                else if (audioTrack < 0 && m.startsWith("audio/")) audioTrack = i;
            }
            if (videoTrack < 0) throw new IOException("No video track in file");

            MediaFormat srcFormat = extractor.getTrackFormat(videoTrack);
            String srcMime = srcFormat.getString(MediaFormat.KEY_MIME);
            int srcW = srcFormat.getInteger(MediaFormat.KEY_WIDTH);
            int srcH = srcFormat.getInteger(MediaFormat.KEY_HEIGHT);
            boolean swap = info.rotation == 90 || info.rotation == 270;
            int dispW = swap ? srcH : srcW;
            int dispH = swap ? srcW : srcH;

            if (quality >= 144) {
                float scale = (float) quality / Math.max(dispW, dispH);
                outW = even(Math.round(dispW * scale));
                outH = even(Math.round(dispH * scale));
            } else {
                outW = even(dispW);
                outH = even(dispH);
            }

            int bitrate = (int) (outW * (long) outH * fps * (hevc ? 0.09f : 0.14f));
            bitrate = Math.max(300_000, Math.min(25_000_000, bitrate));

            MediaFormat encFormat = MediaFormat.createVideoFormat(outMime, outW, outH);
            encFormat.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            encFormat.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
            encFormat.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
            encFormat.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);

            encoder = MediaCodec.createEncoderByType(outMime);
            encoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            android.view.Surface inputSurface = encoder.createInputSurface();
            encoder.start();

            decoder = MediaCodec.createDecoderByType(srcMime);
            decoder.configure(srcFormat, inputSurface, null, 0);
            decoder.start();

            target = DownloadTarget.create(ctx, fileName, "video/mp4");
            muxer = new MediaMuxer(target.fd(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            int audioMuxIndex = -1;
            if (audioTrack >= 0) {
                MediaFormat audioFormat = extractor.getTrackFormat(audioTrack);
                String am = audioFormat.getString(MediaFormat.KEY_MIME);
                if ("audio/mp4a-latm".equals(am) || "audio/aac".equals(am)) {
                    audioMuxIndex = muxer.addTrack(audioFormat);
                } else if (note.isEmpty()) {
                    note = "Audio track omitted (" + am + ")";
                }
            }

            extractor.selectTrack(videoTrack);
            if (audioMuxIndex >= 0) extractor.selectTrack(audioTrack);

            final long slotUs = 1_000_000L / fps;
            TranscodeState state = new TranscodeState();
            state.audioTrack = audioTrack;
            state.audioMuxIndex = audioMuxIndex;
            state.muxer = muxer;
            state.audioBuf = ByteBuffer.allocateDirect(1 << 20);

            MediaCodec.BufferInfo decInfo = new MediaCodec.BufferInfo();
            MediaCodec.BufferInfo encInfo = new MediaCodec.BufferInfo();

            cb.onProgress(5, "Transcoding " + outW + "x" + outH + " @ " + fps + " fps...");

            while (!state.encoderEos) {
                drainEncoder(encoder, muxer, state, encInfo, false);
                if (state.encoderEos) break;

                if (!state.decoderEos) {
                    while (true) {
                        int di = decoder.dequeueOutputBuffer(decInfo, 0);
                        if (di == MediaCodec.INFO_TRY_AGAIN_LATER) break;
                        if (di >= 0) {
                            boolean end = (decInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                            long pts = decInfo.presentationTimeUs;
                            boolean render = false;
                            if (state.nextEmitUs == Long.MIN_VALUE || pts + (slotUs / 2) >= state.nextEmitUs) {
                                render = true;
                                if (state.nextEmitUs == Long.MIN_VALUE) state.nextEmitUs = pts + slotUs;
                                else state.nextEmitUs += slotUs;
                                state.renderedFrames++;
                            }
                            decoder.releaseOutputBuffer(di, render);
                            if (end) {
                                state.decoderEos = true;
                                if (!state.signalSent) {
                                    encoder.signalEndOfInputStream();
                                    state.signalSent = true;
                                }
                                break;
                            }
                        }
                    }
                }

                if (!state.inputEos) {
                    int track = extractor.getSampleTrackIndex();
                    if (track < 0) {
                        int di = decoder.dequeueInputBuffer(10_000);
                        if (di >= 0) {
                            decoder.queueInputBuffer(di, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            state.inputEos = true;
                        }
                    } else if (track == videoTrack) {
                        int di = decoder.dequeueInputBuffer(10_000);
                        if (di >= 0) {
                            ByteBuffer buf = decoder.getInputBuffer(di);
                            buf.clear();
                            int size = extractor.readSampleData(buf, 0);
                            long pts = extractor.getSampleTime();
                            int flags = extractor.getSampleFlags();
                            decoder.queueInputBuffer(di, 0, Math.max(0, size), pts, flags);
                            extractor.advance();
                        }
                    } else if (track == state.audioTrack && audioMuxIndex >= 0) {
                        state.audioBuf.clear();
                        int size = extractor.readSampleData(state.audioBuf, 0);
                        long pts = extractor.getSampleTime();
                        extractor.advance();
                        if (size > 0) {
                            byte[] data = new byte[size];
                            state.audioBuf.get(data, 0, size);
                            if (state.muxerStarted) writeAudio(state, data, pts);
                            else state.audioQueue.addLast(new AudioChunk(data, pts));
                        }
                    } else {
                        extractor.advance();
                    }
                }

                if (state.inputEos && state.decoderEos) {
                    drainEncoder(encoder, muxer, state, encInfo, true);
                    if (!state.encoderEos && ++state.finalWaits > 30) {
                        throw new IOException("Encoder did not finish");
                    }
                }

                if (info.durationUs > 0) {
                    long posUs = Math.max(0, extractor.getSampleTime());
                    int pct = (int) (5 + 90 * posUs / info.durationUs);
                    cb.onProgress(Math.max(5, Math.min(95, pct)), "Transcoding " + outW + "x" + outH + " @ " + fps + " fps...");
                } else if (state.renderedFrames % 30 == 0 && state.renderedFrames > 0) {
                    cb.onProgress(Math.min(90, 5 + state.renderedFrames / 60), "Transcoding...");
                }
            }

            if (!state.muxerStarted) throw new IOException("Encoder produced no output");
            muxer.stop();
            success = true;
        } finally {
            try { if (decoder != null) decoder.release(); } catch (Exception ignored) {}
            try { if (encoder != null) encoder.release(); } catch (Exception ignored) {}
            try { if (muxer != null) muxer.release(); } catch (Exception ignored) {}
            try { extractor.release(); } catch (Exception ignored) {}
            if (target != null) target.finish(ctx, success);
        }

        cb.onProgress(100, "Saved to Downloads");
        Result res = new Result();
        res.uri = target.uri();
        res.file = target.file();
        res.fileName = fileName;
        res.note = note.isEmpty() ? (outW + "x" + outH + " · " + (hevc && outMime.equals("video/hevc") ? "H.265/HEVC" : "H.264/AVC")) : note;
        return res;
    }

    private static void drainEncoder(MediaCodec encoder, MediaMuxer muxer, TranscodeState state,
                                     MediaCodec.BufferInfo info, boolean endOfStream) {
        while (true) {
            int idx = encoder.dequeueOutputBuffer(info, endOfStream ? 10_000 : 0);
            if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                return;
            }
            if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (!state.muxerStarted) {
                    state.videoMuxIndex = muxer.addTrack(encoder.getOutputFormat());
                    muxer.start();
                    state.muxerStarted = true;
                    while (!state.audioQueue.isEmpty()) {
                        AudioChunk chunk = state.audioQueue.removeFirst();
                        writeAudio(state, chunk.data, chunk.pts);
                    }
                }
                continue;
            }
            if (idx == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED) continue;
            if (idx >= 0) {
                if (state.muxerStarted && info.size > 0
                        && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    ByteBuffer buf = encoder.getOutputBuffer(idx);
                    if (buf != null) {
                        buf.position(info.offset);
                        buf.limit(info.offset + info.size);
                        try {
                            muxer.writeSampleData(state.videoMuxIndex, buf, info);
                        } catch (Exception ignored) {
                        }
                    }
                }
                encoder.releaseOutputBuffer(idx, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    state.encoderEos = true;
                    return;
                }
            }
        }
    }

    private static void writeAudio(TranscodeState state, byte[] data, long pts) {
        if (!state.muxerStarted || state.audioMuxIndex < 0) return;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        info.set(0, data.length, pts, 0);
        try {
            state.muxer.writeSampleData(state.audioMuxIndex, ByteBuffer.wrap(data), info);
        } catch (Exception ignored) {
        }
    }

    private static boolean hasSurfaceEncoder(String mime) {
        MediaCodecList list = new MediaCodecList(MediaCodecList.ALL_CODECS);
        for (MediaCodecInfo info : list.getCodecInfos()) {
            if (!info.isEncoder()) continue;
            for (String type : info.getSupportedTypes()) {
                if (!type.equals(mime)) continue;
                try {
                    MediaCodecInfo.CodecCapabilities cap = info.getCapabilitiesForType(mime);
                    int[] formats = cap.colorFormats;
                    for (int f : formats) {
                        if (f == MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface) return true;
                    }
                } catch (Exception ignored) {
                }
            }
        }
        return false;
    }

    private static int even(int v) {
        int r = ((Math.max(2, v) + 1) / 2) * 2;
        return Math.max(2, r);
    }

    private static final class AudioChunk {
        final byte[] data;
        final long pts;
        AudioChunk(byte[] data, long pts) { this.data = data; this.pts = pts; }
    }

    private static final class TranscodeState {
        MediaMuxer muxer;
        int videoMuxIndex;
        int audioMuxIndex = -1;
        boolean muxerStarted;
        boolean decoderEos;
        boolean encoderEos;
        boolean inputEos;
        boolean signalSent;
        int audioTrack = -1;
        int finalWaits;
        int renderedFrames;
        long nextEmitUs = Long.MIN_VALUE;
        ByteBuffer audioBuf;
        final ArrayDeque<AudioChunk> audioQueue = new ArrayDeque<AudioChunk>();
    }
}
