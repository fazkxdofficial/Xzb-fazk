package com.fazk.xzb;

import android.content.Context;
import android.os.Environment;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.util.Locale;

/**
 * Config file: @zanixd0xzbfazk (example: @zanixd0xzbfazk.mp4).
 * Read from the app's external files dir first, then from public Downloads.
 */
public final class AppConfig {
    public static final String CONFIG_FILE = "@zanixd0xzbfazk";
    public static final String DEFAULT_NAME = "zanixd0xzbfazk";

    public String outputName = DEFAULT_NAME;
    public int quality = 1080;
    public int fps = 30;
    public boolean hevc = false;
    public String imageFormat = "jpg";

    public static File configFile(Context ctx) {
        File dir = ctx.getExternalFilesDir(null);
        return new File(dir == null ? ctx.getFilesDir() : dir, CONFIG_FILE);
    }

    public static AppConfig load(Context ctx) {
        AppConfig cfg = new AppConfig();
        File[] candidates = new File[] {
                configFile(ctx),
                new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), CONFIG_FILE)
        };
        for (File f : candidates) {
            if (f != null && f.isFile()) {
                cfg.parse(f);
                break;
            }
        }
        return cfg;
    }

    private void parse(File file) {
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"));
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                int sep = line.indexOf('=');
                if (sep < 0) sep = line.indexOf(':');
                if (sep < 0) sep = line.indexOf(' ');
                String key = (sep < 0 ? line : line.substring(0, sep)).trim().toLowerCase(Locale.US);
                String val = (sep < 0 ? "" : line.substring(sep + 1)).trim();
                if (key.equals("config name file") || key.equals("config") || key.equals("name")
                        || key.equals("output") || key.equals("filename") || key.equals("file")) {
                    String clean = val.replaceFirst("^@", "").trim();
                    int dot = clean.lastIndexOf('.');
                    if (dot > 0 && clean.substring(dot + 1).matches("(?i)(mp4|mov|mkv|jpg|jpeg|png|webp)")) {
                        String ext = clean.substring(dot + 1).toLowerCase(Locale.US);
                        if (ext.equals("jpeg")) ext = "jpg";
                        if (ext.equals("mp4") || ext.equals("mov") || ext.equals("mkv")) {
                            // video container is always mp4 for muxer output
                        } else {
                            imageFormat = ext;
                        }
                        clean = clean.substring(0, dot);
                    }
                    if (!clean.isEmpty()) outputName = sanitize(clean);
                } else if (key.equals("quality") || key.equals("resolution")) {
                    int q = parseQuality(val);
                    if (q > 0) quality = q;
                } else if (key.equals("frame rate") || key.equals("frame_rate") || key.equals("fps")) {
                    try {
                        int f = (int) Float.parseFloat(val);
                        if (f >= 1 && f <= 240) fps = f;
                    } catch (NumberFormatException ignored) {
                    }
                } else if (key.equals("codec")) {
                    String c = val.toLowerCase(Locale.US);
                    hevc = c.contains("265") || c.contains("hevc");
                } else if (key.equals("format") || key.equals("image format")) {
                    String fmt = val.replaceFirst("^\\.", "").toLowerCase(Locale.US);
                    if (fmt.equals("jpeg")) fmt = "jpg";
                    if (fmt.equals("jpg") || fmt.equals("png") || fmt.equals("webp")) imageFormat = fmt;
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (reader != null) try { reader.close(); } catch (Exception ignored) {}
        }
    }

    public static String sanitize(String name) {
        String s = name.replaceFirst("^@", "").replaceAll("[^A-Za-z0-9._-]", "_");
        if (s.length() > 80) s = s.substring(0, 80);
        while (s.startsWith(".") || s.startsWith("_")) s = s.substring(1);
        return s.isEmpty() ? DEFAULT_NAME : s;
    }

    public static int parseQuality(String raw) {
        if (raw == null) return -1;
        String v = raw.trim().toLowerCase(Locale.US).replace("p", "");
        if (v.equals("2k") || v.equals("1440")) return 2048;
        if (v.equals("4k") || v.equals("2160")) return 3840;
        if (v.equals("8k") || v.equals("4320")) return 7680;
        try {
            int n = (int) Float.parseFloat(v);
            return n >= 144 && n <= 7680 ? n : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public boolean save(Context ctx) {
        File file = configFile(ctx);
        BufferedWriter writer = null;
        try {
            File parent = file.getParentFile();
            if (parent != null) parent.mkdirs();
            writer = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), "UTF-8"));
            writer.write("# " + CONFIG_FILE + " | Xzb - fazk\n");
            writer.write("config name file= @" + outputName + ".mp4\n");
            writer.write("quality= " + quality + "\n");
            writer.write("frame rate= " + fps + "\n");
            writer.write("codec= " + (hevc ? "H.265/HEVC" : "H.264/AVC") + "\n");
            writer.write("image format= " + imageFormat + "\n");
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (writer != null) try { writer.close(); } catch (Exception ignored) {}
        }
    }
}
