package com.fazk.xzb;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

public class MainActivity extends Activity {
    private static final int REQ_PICK = 1001;
    private static final int REQ_PERM = 1002;

    private static final int[] QUALITIES = { 144, 240, 360, 480, 720, 1080, 2048, 3840, 7680 };
    private static final String[] QUALITY_LABELS = { "144", "240", "360", "480", "720", "1080", "2k", "4k", "8k" };
    private static final int[] FPS_LIST = { 30, 40, 50, 60, 70, 80, 90, 120, 144, 165, 185, 240 };
    private static final String[] IMAGE_FORMATS = { "jpg", "png", "webp" };

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private AppConfig config;
    private Uri sourceUri;
    private MediaInfo mediaInfo;
    private Uri exportUri;
    private File exportFile;
    private String exportFileName;

    private TextView tvQuality;
    private TextView tvFrameRate;
    private TextView tvPath;
    private TextView tvDate;
    private TextView tvCodec;
    private TextView tvStatus;
    private LinearLayout qualityRow;
    private LinearLayout fpsRow;
    private LinearLayout codecRow;
    private LinearLayout formatRow;
    private EditText etName;
    private ProgressBar progressBar;
    private Button btnExport;
    private Button btnDownload;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        config = AppConfig.load(this);
        buildUi();
        requestStoragePermissions();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    private void requestStoragePermissions() {
        List<String> needed = new ArrayList<String>();
        if (Build.VERSION.SDK_INT >= 33) {
            needed.add(android.Manifest.permission.READ_MEDIA_VIDEO);
            needed.add(android.Manifest.permission.READ_MEDIA_IMAGES);
        } else {
            needed.add(android.Manifest.permission.READ_EXTERNAL_STORAGE);
            if (Build.VERSION.SDK_INT <= 28) {
                needed.add(android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
            }
        }
        String[] perms = needed.toArray(new String[0]);
        boolean allGranted = true;
        for (String p : perms) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) allGranted = false;
        }
        if (!allGranted) requestPermissions(perms, REQ_PERM);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(req, permissions, grants);
        if (req == REQ_PERM) {
            boolean ok = true;
            for (int g : grants) if (g != PackageManager.PERMISSION_GRANTED) ok = false;
            setStatus(ok ? "Ready — choose file" : "Storage permission denied; document picker still works");
        }
    }

    private void buildUi() {
        int pad = dp(16);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.bg));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad * 2);
        scroll.addView(root, new ViewGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        setContentView(scroll);

        addHeader(root, "Xzb - fazk", 26, getColor(R.color.accent), true);
        addHeader(root, "Fazk XD0", 14, getColor(R.color.muted), false);
        addHeader(root, "@copyrigth by bro seyha", 13, getColor(R.color.muted), true);

        addSpace(root, 10);
        Button btnChoose = primaryButton(">>> choose file<<<<");
        btnChoose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openPicker(); }
        });
        root.addView(btnChoose);

        addSpace(root, 14);
        addHeader(root, ">>> info [ video/photo ]", 16, getColor(R.color.accent), true);
        addHeader(root, "==========", 14, getColor(R.color.muted), true);

        LinearLayout infoPanel = panel();
        tvQuality = addInfoLine(infoPanel, "> quality: ", "—");
        tvFrameRate = addInfoLine(infoPanel, "> frame rate: (video only) ", "—");
        tvPath = addInfoLine(infoPanel, "> Path: ", "—");
        tvDate = addInfoLine(infoPanel, "> date : ", "—");
        tvCodec = addInfoLine(infoPanel, "> Codec : ", "—");
        root.addView(infoPanel);

        addSpace(root, 14);
        addHeader(root, "[] option", 16, getColor(R.color.accent), true);

        addHeader(root, "= 144,240,360,480,720,1080,2k,4k,8k", 13, getColor(R.color.muted), true);
        qualityRow = chipRow();
        root.addView(qualityRow);
        rebuildQualityChips();

        addSpace(root, 10);
        addHeader(root, "= frame rate:  30,40,50,60,70,80,90,120,144,165,185,240", 12, getColor(R.color.muted), true);
        fpsRow = chipRow();
        root.addView(fpsRow);
        rebuildFpsChips();

        addSpace(root, 10);
        addHeader(root, "> Codec : [ H.265/HEVC or H.264/AVC ]", 13, getColor(R.color.muted), true);
        codecRow = chipRow();
        root.addView(codecRow);
        rebuildCodecChips();

        addSpace(root, 10);
        formatRow = chipRow();
        root.addView(formatRow);
        rebuildFormatChips();

        addSpace(root, 14);
        addHeader(root, "#cofing file", 15, getColor(R.color.accent), true);
        addHeader(root, "config name file= @zanixd0xzbfazk ( example: @zanixd0xzbfazk.mp4 )", 12, getColor(R.color.muted), true);

        etName = new EditText(this);
        etName.setText(config.outputName);
        etName.setSingleLine(true);
        etName.setHint("@zanixd0xzbfazk.mp4");
        etName.setTextColor(getColor(R.color.text));
        etName.setHintTextColor(getColor(R.color.muted));
        etName.setBackgroundColor(getColor(R.color.panel));
        etName.setPadding(dp(12), dp(10), dp(12), dp(10));
        root.addView(etName, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        addSpace(root, 8);
        Button btnSaveConfig = primaryButton("save config");
        btnSaveConfig.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                config.outputName = AppConfig.sanitize(etName.getText().toString());
                boolean ok = config.save(MainActivity.this);
                Toast.makeText(MainActivity.this,
                        ok ? "Saved " + AppConfig.CONFIG_FILE : "Could not write config",
                        Toast.LENGTH_SHORT).show();
            }
        });
        root.addView(btnSaveConfig);

        addSpace(root, 14);
        btnExport = primaryButton(">>>>>> export <<<<<");
        btnExport.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startExport(); }
        });
        root.addView(btnExport);

        addSpace(root, 8);
        btnDownload = primaryButton(">>>>>> download <<<<");
        btnDownload.setEnabled(false);
        btnDownload.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { shareExport(); }
        });
        root.addView(btnDownload);

        addSpace(root, 12);
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setVisibility(View.GONE);
        root.addView(progressBar, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        tvStatus = new TextView(this);
        tvStatus.setTextColor(getColor(R.color.muted));
        tvStatus.setTextSize(13);
        tvStatus.setTypeface(Typeface.MONOSPACE);
        tvStatus.setPadding(0, dp(8), 0, 0);
        root.addView(tvStatus);
        setStatus("Ready — choose file");
    }

    private LinearLayout panel() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackgroundColor(getColor(R.color.panel));
        p.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        lp.topMargin = dp(8);
        p.setLayoutParams(lp);
        return p;
    }

    private void addHeader(LinearLayout parent, String text, float size, int color, boolean mono) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(size);
        tv.setTextColor(color);
        if (mono) tv.setTypeface(Typeface.MONOSPACE);
        parent.addView(tv);
    }

    private TextView addInfoLine(LinearLayout parent, String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(getColor(R.color.muted));
        l.setTextSize(13);
        l.setTypeface(Typeface.MONOSPACE);
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextColor(getColor(R.color.text));
        v.setTextSize(13);
        v.setTypeface(Typeface.MONOSPACE);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(l);
        row.addView(v, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));
        parent.addView(row);
        return v;
    }

    private void addSpace(LinearLayout parent, int dip) {
        View v = new View(this);
        parent.addView(v, new LinearLayout.LayoutParams(MATCH_PARENT, dp(dip)));
    }

    private LinearLayout chipRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private Button primaryButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(getColor(R.color.bg));
        b.setAllCaps(false);
        b.setBackgroundColor(getColor(R.color.accent));
        b.setTypeface(Typeface.MONOSPACE);
        b.setTextSize(14);
        return b;
    }

    private TextView chip(String label, boolean selected, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(13);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextColor(getColor(selected ? R.color.bg : R.color.text));
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(8));
        bg.setColor(getColor(selected ? R.color.accent : R.color.chip));
        tv.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
        lp.rightMargin = dp(6);
        lp.bottomMargin = dp(6);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(click);
        return tv;
    }

    private void rebuildQualityChips() {
        qualityRow.removeAllViews();
        for (int i = 0; i < QUALITIES.length; i++) {
            final int q = QUALITIES[i];
            qualityRow.addView(chip(QUALITY_LABELS[i], config.quality == q, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    config.quality = q;
                    rebuildQualityChips();
                }
            }));
        }
    }

    private void rebuildFpsChips() {
        fpsRow.removeAllViews();
        for (final int f : FPS_LIST) {
            fpsRow.addView(chip(String.valueOf(f), config.fps == f, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    config.fps = f;
                    rebuildFpsChips();
                }
            }));
        }
        fpsRow.setEnabled(mediaInfo == null || mediaInfo.isVideo());
        for (int i = 0; i < fpsRow.getChildCount(); i++) {
            fpsRow.getChildAt(i).setEnabled(mediaInfo == null || mediaInfo.isVideo());
        }
    }

    private void rebuildCodecChips() {
        codecRow.removeAllViews();
        codecRow.addView(chip("H.264/AVC", !config.hevc, new View.OnClickListener() {
            @Override public void onClick(View v) { config.hevc = false; rebuildCodecChips(); }
        }));
        codecRow.addView(chip("H.265/HEVC", config.hevc, new View.OnClickListener() {
            @Override public void onClick(View v) { config.hevc = true; rebuildCodecChips(); }
        }));
    }

    private void rebuildFormatChips() {
        formatRow.removeAllViews();
        for (final String fmt : IMAGE_FORMATS) {
            formatRow.addView(chip(fmt.toUpperCase(Locale.US), config.imageFormat.equals(fmt), new View.OnClickListener() {
                @Override public void onClick(View v) {
                    config.imageFormat = fmt;
                    rebuildFormatChips();
                }
            }));
        }
        formatRow.setVisibility(mediaInfo != null && mediaInfo.isPhoto() ? View.VISIBLE : View.GONE);
    }

    private void openPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "video/*", "image/*" });
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_PICK);
        } catch (Exception e) {
            setStatus("No file picker available: " + e.getMessage());
        }
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req != REQ_PICK || result != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        try {
            ContentResolver cr = getContentResolver();
            cr.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {
        }
        exportUri = null;
        exportFile = null;
        exportFileName = null;
        btnDownload.setEnabled(false);
        setStatus("Reading file info...");

        executor.execute(new Runnable() {
            @Override public void run() {
                final MediaInfo probed = MediaInfo.probe(MainActivity.this, uri);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        sourceUri = uri;
                        mediaInfo = probed;
                        applyMediaInfo();
                    }
                });
            }
        });
    }

    private void applyMediaInfo() {
        tvQuality.setText(mediaInfo.quality);
        tvFrameRate.setText(mediaInfo.isVideo() ? mediaInfo.frameRate : "— (photo)");
        tvPath.setText(mediaInfo.path);
        tvDate.setText(mediaInfo.date);
        tvCodec.setText(mediaInfo.codec);

        if (mediaInfo.isVideo()) {
            int shortEdge = Math.min(mediaInfo.width, mediaInfo.height);
            config.quality = nearest(QUALITIES, shortEdge > 0 ? shortEdge : 1080);
            if (mediaInfo.fps > 0) config.fps = nearest(FPS_LIST, (int) Math.round(mediaInfo.fps));
        } else if (mediaInfo.isPhoto()) {
            int longEdge = Math.max(mediaInfo.width, mediaInfo.height);
            config.quality = nearest(QUALITIES, longEdge > 0 ? longEdge : 1080);
        }
        rebuildQualityChips();
        rebuildFpsChips();
        rebuildCodecChips();
        rebuildFormatChips();
        setStatus("Loaded: " + mediaInfo.displayName
                + (mediaInfo.isVideo() ? " (video)" : mediaInfo.isPhoto() ? " (photo)" : ""));
    }

    private static int nearest(int[] values, int target) {
        int best = values[0];
        for (int v : values) if (Math.abs(v - target) < Math.abs(best - target)) best = v;
        return best;
    }

    private void startExport() {
        if (sourceUri == null || mediaInfo == null) {
            Toast.makeText(this, ">>> choose file <<<< first", Toast.LENGTH_SHORT).show();
            return;
        }
        final Uri src = sourceUri;
        final MediaInfo info = mediaInfo;
        final int quality = config.quality;
        final int fps = config.fps;
        final boolean hevc = config.hevc;
        final String base = AppConfig.sanitize(etName.getText().toString());
        final String imgFmt = config.imageFormat;

        btnExport.setEnabled(false);
        btnDownload.setEnabled(false);
        progressBar.setVisibility(View.VISIBLE);
        progressBar.setProgress(0);
        setStatus("Exporting...");

        executor.execute(new Runnable() {
            @Override public void run() {
                try {
                    final MediaExporter.Result result = MediaExporter.export(
                            MainActivity.this, src, info, quality, fps, hevc, base, imgFmt,
                            new MediaExporter.Callback() {
                                @Override public void onProgress(final int pct, final String message) {
                                    runOnUiThread(new Runnable() {
                                        @Override public void run() {
                                            progressBar.setProgress(pct);
                                            setStatus(message);
                                        }
                                    });
                                }
                            });
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            exportUri = result.uri;
                            exportFile = result.file;
                            exportFileName = result.fileName;
                            btnExport.setEnabled(true);
                            btnDownload.setEnabled(true);
                            progressBar.setVisibility(View.GONE);
                            setStatus("Exported " + result.fileName + " — " + result.note);
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            btnExport.setEnabled(true);
                            progressBar.setVisibility(View.GONE);
                            setStatus("Export failed: " + e.getMessage());
                        }
                    });
                }
            }
        });
    }

    private void shareExport() {
        if (exportFileName == null) {
            Toast.makeText(this, ">>>>>> export <<<<< first", Toast.LENGTH_SHORT).show();
            return;
        }
        Uri uri = exportUri;
        if (uri == null) {
            uri = new Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT)
                    .authority(ExportFileProvider.AUTHORITY).appendPath(exportFileName).build();
        }
        String lower = exportFileName.toLowerCase(Locale.US);
        String mime = lower.endsWith(".png") ? "image/png"
                : lower.endsWith(".webp") ? "image/webp"
                : lower.endsWith(".jpg") || lower.endsWith(".jpeg") ? "image/jpeg" : "video/mp4";

        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType(mime);
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(send, ">>>>>> download <<<<"));
        } catch (Exception e) {
            Toast.makeText(this, "Cannot share: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void setStatus(String msg) {
        tvStatus.setText(msg);
    }

    private int dp(int dip) {
        return Math.round(dip * getResources().getDisplayMetrics().density);
    }
}
