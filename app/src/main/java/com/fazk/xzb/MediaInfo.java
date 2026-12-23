package com.fazk.xzb;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.TextUtils;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Probes video/photo details: quality, frame rate, path, date, codec. */
public final class MediaInfo {
    public enum Kind { VIDEO, PHOTO, OTHER }

    public Kind kind = Kind.OTHER;
    public String displayName = "";
    public String path = "";
    public String date = "—";
    public String quality = "—";
    public String frameRate = "—";
    public String codec = "—";
    public String mime = "";

    public int width;
    public int height;
    public int rotation;
    public float fps;
    public long durationUs;

    public boolean isVideo() { return kind == Kind.VIDEO; }
    public boolean isPhoto() { return kind == Kind.PHOTO; }

    public static MediaInfo probe(Context ctx, Uri uri) {
        MediaInfo info = new MediaInfo();
        ContentResolver cr = ctx.getContentResolver();

        String[] projection = new String[] {
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.RELATIVE_PATH,
                MediaStore.MediaColumns.DATA,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.WIDTH,
                MediaStore.MediaColumns.HEIGHT,
                MediaStore.MediaColumns.DATE_TAKEN,
                MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.DURATION
        };
        Cursor c = null;
        try {
            c = cr.query(uri, projection, null, null, null);
        } catch (Exception ignored) {
        }
        if (c != null) {
            try {
                if (c.moveToFirst()) {
                    int iName = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME);
                    int iRel = c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH);
                    int iData = c.getColumnIndex(MediaStore.MediaColumns.DATA);
                    int iMime = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE);
                    int iW = c.getColumnIndex(MediaStore.MediaColumns.WIDTH);
                    int iH = c.getColumnIndex(MediaStore.MediaColumns.HEIGHT);
                    int iTaken = c.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN);
                    int iAdded = c.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED);
                    int iMod = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED);
                    int iDur = c.getColumnIndex(MediaStore.MediaColumns.DURATION);

                    if (iName >= 0) info.displayName = c.getString(iName);
                    if (iMime >= 0) info.mime = nullToEmpty(c.getString(iMime));
                    if (iW >= 0) info.width = c.getInt(iW);
                    if (iH >= 0) info.height = c.getInt(iH);
                    if (iDur >= 0 && !c.isNull(iDur)) info.durationUs = c.getLong(iDur) * 1000L;

                    String rel = iRel >= 0 ? nullToEmpty(c.getString(iRel)) : "";
                    String data = iData >= 0 ? nullToEmpty(c.getString(iData)) : "";
                    if (!rel.isEmpty()) info.path = rel + info.displayName;
                    else if (!data.isEmpty()) info.path = data;
                    else info.path = uri.toString();

                    long ts = 0;
                    if (iTaken >= 0 && !c.isNull(iTaken)) ts = c.getLong(iTaken);
                    if (ts <= 0 && iAdded >= 0 && !c.isNull(iAdded)) ts = c.getLong(iAdded) * 1000L;
                    if (ts <= 0 && iMod >= 0 && !c.isNull(iMod)) ts = c.getLong(iMod) * 1000L;
                    if (ts > 0) info.date = formatDate(ts);
                }
            } catch (Exception ignored) {
            } finally {
                c.close();
            }
        }

        if (TextUtils.isEmpty(info.displayName)) {
            Cursor nc = null;
            try {
                nc = cr.query(uri, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null);
                if (nc != null && nc.moveToFirst()) {
                    int i = nc.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (i >= 0) info.displayName = nullToEmpty(nc.getString(i));
                }
            } catch (Exception ignored) {
            } finally {
                if (nc != null) nc.close();
            }
        }
        if (TextUtils.isEmpty(info.path)) info.path = uri.toString();
        if (TextUtils.isEmpty(info.displayName)) info.displayName = "media";

        MediaMetadataRetriever mr = new MediaMetadataRetriever();
        try {
            mr.setDataSource(ctx, uri);
            String hasVideo = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO);
            String hasImage = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_IMAGE);
            if ("yes".equalsIgnoreCase(hasVideo)) info.kind = Kind.VIDEO;
            else if ("yes".equalsIgnoreCase(hasImage)) info.kind = Kind.PHOTO;

            if (info.kind == Kind.OTHER) {
                String m = info.mime.toLowerCase(Locale.US);
                if (m.startsWith("video/")) info.kind = Kind.VIDEO;
                else if (m.startsWith("image/")) info.kind = Kind.PHOTO;
            }

            String w = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String h = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            if (w != null && h != null) {
                try {
                    info.width = Integer.parseInt(w);
                    info.height = Integer.parseInt(h);
                } catch (NumberFormatException ignored) {
                }
            }
            String rot = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            if (rot != null) {
                try { info.rotation = Integer.parseInt(rot); } catch (NumberFormatException ignored) {}
            }
            String dur = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (dur != null) {
                try { info.durationUs = Long.parseLong(dur) * 1000L; } catch (NumberFormatException ignored) {}
            }
            if (info.isVideo()) {
                String codec = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_CODEC_MIME_TYPE);
                if (!TextUtils.isEmpty(codec)) info.codec = prettyCodec(codec);
                String fr = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE);
                if (fr != null) {
                    try {
                        info.fps = Float.parseFloat(fr);
                        if (info.fps > 0 && info.fps <= 300) {
                            info.frameRate = formatFps(info.fps);
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
                if (info.fps <= 0) {
                    info.fps = estimateFps(ctx, uri);
                    if (info.fps > 0) info.frameRate = formatFps(info.fps) + " (est.)";
                }
            }
        } catch (Exception ignored) {
        } finally {
            try { mr.release(); } catch (Exception ignored) {}
        }

        if (info.isPhoto() && info.width <= 0) {
            InputStream is = null;
            try {
                is = cr.openInputStream(uri);
                if (is != null) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inJustDecodeBounds = true;
                    BitmapFactory.decodeStream(is, null, opts);
                    info.width = opts.outWidth;
                    info.height = opts.outHeight;
                }
            } catch (Exception ignored) {
            } finally {
                if (is != null) try { is.close(); } catch (Exception ignored) {}
            }
        }

        if (info.isPhoto()) {
            String ext = info.mime.contains("/") ? info.mime.substring(info.mime.indexOf('/') + 1) : "";
            if (ext.isEmpty()) {
                int dot = info.displayName.lastIndexOf('.');
                if (dot > 0) ext = info.displayName.substring(dot + 1);
            }
            info.codec = ext.isEmpty() ? "IMAGE" : ext.toUpperCase(Locale.US);
        }

        if (info.codec.equals("—") && !info.mime.isEmpty()) {
            String sub = info.mime.substring(info.mime.indexOf('/') + 1).toUpperCase(Locale.US);
            info.codec = sub.toLowerCase(Locale.US).contains("avc") ? "H.264/AVC"
                    : sub.toLowerCase(Locale.US).contains("hevc") ? "H.265/HEVC" : sub;
        }
        info.quality = qualityLabel(info.width, info.height, info.rotation);
        return info;
    }

    private static String prettyCodec(String raw) {
        String s = raw.trim().toUpperCase(Locale.US);
        if (s.contains("H265") || s.contains("HEVC")) return "H.265/HEVC";
        if (s.contains("H264") || s.contains("AVC")) return "H.264/AVC";
        if (s.contains("VP9")) return "VP9";
        if (s.contains("VP8")) return "VP8";
        if (s.contains("AV1")) return "AV1";
        return s;
    }

    private static String formatFps(float fps) {
        return (Math.abs(fps - Math.round(fps)) < 0.05f)
                ? String.valueOf(Math.round(fps)) + " fps"
                : String.format(Locale.US, "%.2f fps", fps);
    }

    private static String qualityLabel(int w, int h, int rotation) {
        if (w <= 0 || h <= 0) return "—";
        boolean swap = rotation == 90 || rotation == 270;
        int dispW = swap ? h : w;
        int dispH = swap ? w : h;
        int shortEdge = Math.min(dispW, dispH);
        int[] standards = { 144, 240, 360, 480, 720, 1080, 2048, 3840, 7680 };
        String[] labels = { "144p", "240p", "360p", "480p", "720p", "1080p", "2K", "4K", "8K" };
        int best = 0;
        int diff = Integer.MAX_VALUE;
        for (int i = 0; i < standards.length; i++) {
            int d = Math.abs(standards[i] - shortEdge);
            if (d < diff) { diff = d; best = i; }
        }
        return labels[best] + " (" + dispW + "x" + dispH + ")";
    }

    private static float estimateFps(Context ctx, Uri uri) {
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(ctx, uri, null);
            int vt = -1;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                String m = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("video/")) { vt = i; break; }
            }
            if (vt < 0) return 0;
            ex.selectTrack(vt);
            long first = -1, last = -1;
            int count = 0;
            while (count < 60 && ex.advance()) {
                long pts = ex.getSampleTime();
                if (pts < 0) continue;
                if (first < 0) first = pts;
                last = pts;
                count++;
            }
            if (count > 2 && last > first) {
                return (count - 1) * 1_000_000f / (last - first);
            }
        } catch (Exception ignored) {
        } finally {
            try { ex.release(); } catch (Exception ignored) {}
        }
        return 0;
    }

    private static String formatDate(long millis) {
        try {
            return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(millis));
        } catch (Exception e) {
            return String.valueOf(millis);
        }
    }

    private static String nullToEmpty(String s) { return s == null ? "" : s; }
}
