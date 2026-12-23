package com.fazk.xzb;

import android.content.ContentValues;
import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/** Output destination in Downloads, usable by both MediaMuxer and plain streams. */
final class DownloadTarget {
    private final Uri uri;
    private final File file;
    private final ParcelFileDescriptor pfd;
    private final OutputStream stream;
    private final boolean pending;

    private DownloadTarget(Uri uri, File file, ParcelFileDescriptor pfd, OutputStream stream, boolean pending) {
        this.uri = uri;
        this.file = file;
        this.pfd = pfd;
        this.stream = stream;
        this.pending = pending;
    }

    static DownloadTarget create(Context ctx, String fileName, String mime) throws IOException {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            cv.put(MediaStore.Downloads.MIME_TYPE, mime);
            cv.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri item = ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (item == null) throw new IOException("Could not create Downloads entry");
            ParcelFileDescriptor pfd = ctx.getContentResolver().openFileDescriptor(item, "w");
            if (pfd == null) throw new IOException("Could not open Downloads entry");
            return new DownloadTarget(item, null, pfd, null, true);
        }

        File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (!dir.exists() && !dir.mkdirs()) {
            dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        }
        File out = new File(dir, fileName);
        if (out.exists() && !out.delete()) throw new IOException("Cannot replace " + fileName);
        return new DownloadTarget(null, out, null, new FileOutputStream(out), false);
    }

    FileDescriptor fd() throws IOException {
        if (pfd != null) return pfd.getFileDescriptor();
        return ((FileOutputStream) stream).getFD();
    }

    OutputStream stream() {
        if (stream != null) return stream;
        return new FileOutputStream(pfd.getFileDescriptor());
    }

    Uri uri() { return uri; }
    File file() { return file; }

    void finish(Context ctx, boolean success) throws IOException {
        if (pfd != null) {
            try { pfd.close(); } catch (IOException ignored) {}
            if (pending) {
                ContentValues cv = new ContentValues();
                if (success) {
                    cv.put(MediaStore.Downloads.IS_PENDING, 0);
                    ctx.getContentResolver().update(uri, cv, null, null);
                } else {
                    ctx.getContentResolver().delete(uri, null, null);
                }
            }
        } else if (stream != null) {
            try { stream.close(); } catch (IOException ignored) {}
            if (success && file != null) {
                MediaScannerConnection.scanFile(ctx, new String[] { file.getAbsolutePath() }, null, null);
            }
        }
    }
}
