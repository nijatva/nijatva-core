package com.nijatva.signature;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.nijatva.logging.NjLog;
import com.nijatva.logging.Redactor;
import com.nijatva.logging.ReportBuilder;

import java.io.File;
import java.io.OutputStream;
import java.util.List;

/**
 * The screen every Nijatva app gets: what the app recorded, on this device,
 * readable by anyone, sent only when the user presses share.
 *
 * <p>Framework views only, so this module keeps working without AppCompat.
 */
public class DiagnosticsActivity extends Activity {

    private static final int REQ_SAVE = 1001;
    private static final int PREVIEW_LINES = 200;

    private LinearLayout root;
    private String pendingReport;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(Color.BLACK);
        scroll.addView(root);
        setContentView(scroll);
        build();
    }

    private void build() {
        root.removeAllViews();

        title("Diagnostics");
        body("Sab kuch is device pe hai. Kuch bhi apne aap nahi jaata.");

        // ---------------------------------------------------------- app
        section("App");
        kv("package", getPackageName());
        kv("version", versionLine());
        kv("android", Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")");
        kv("device", Build.MANUFACTURER + " " + Build.MODEL);
        kv("abi", Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "-");

        // ------------------------------------------------------- metrics
        section("Metrics");
        kv("sessions", String.valueOf(NjLog.sessions(this)));
        kv("crashes", String.valueOf(NjLog.crashes(this)));
        kv("crash-free", NjLog.crashFreePercent(this) + "%");
        long startup = NjLog.startupMillis();
        kv("startup", startup < 0 ? "not measured" : startup + " ms");

        // ------------------------------------------------------ verbose
        section("Logging");
        Switch verbose = new Switch(this);
        verbose.setText("Verbose logging (this session)");
        verbose.setChecked(NjLog.isVerbose());
        verbose.setOnCheckedChangeListener((v, on) -> NjLog.setVerbose(on));
        root.addView(verbose);
        body("Verbose band karne pe purane logs bhi delete ho jaate hain.");

        // -------------------------------------------------------- crashes
        File[] crashes = ReportBuilder.crashFiles(this);
        section("Crashes on device (" + crashes.length + ")");
        if (crashes.length == 0) {
            body("Koi crash file nahi.");
        } else {
            for (File f : crashes) kv("·", f.getName());
        }

        // ---------------------------------------------------------- logs
        section("Last 50 log lines");
        List<String> lines = NjLog.recent(50);
        if (lines.isEmpty()) {
            body("Koi log nahi.");
        } else {
            TextView tv = mono(TextUtils.join("\n", lines));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            root.addView(tv);
        }

        // -------------------------------------------------------- actions
        section("Export");
        body("Report banane se pehle aap use poora padh sakte ho. Jo bhejoge wahi jaayega.");
        Button export = button("Preview report");
        export.setOnClickListener(v -> showPreview());
        root.addView(export);

        Button clear = button("Clear logs and counters");
        clear.setOnClickListener(v -> confirmClear());
        root.addView(clear);
    }

    // ------------------------------------------------------------- preview

    private void showPreview() {
        final boolean[] raw = {false};
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        box.setPadding(pad, pad, pad, pad);

        final TextView preview = mono("");
        preview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        preview.setText(ReportBuilder.preview(this, PREVIEW_LINES));

        final CheckBox rawBox = new CheckBox(this);
        rawBox.setText("Bina redaction bhejo (paths aur numbers dikhenge)");
        rawBox.setOnCheckedChangeListener((v, on) -> {
            raw[0] = on;
            preview.setText(ReportBuilder.build(this, PREVIEW_LINES, on));
        });

        ScrollView inner = new ScrollView(this);
        inner.addView(preview);
        box.addView(rawBox);
        box.addView(inner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(360)));

        new AlertDialog.Builder(this)
                .setTitle("Ye file jaayegi")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    pendingReport = ReportBuilder.build(this, PREVIEW_LINES, raw[0]);
                    save();
                })
                .setNeutralButton("Share as text", (d, w) -> {
                    String report = ReportBuilder.build(this, PREVIEW_LINES, raw[0]);
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("text/plain");
                    send.putExtra(Intent.EXTRA_SUBJECT, "Nijatva diagnostics — " + getPackageName());
                    send.putExtra(Intent.EXTRA_TEXT, report);
                    startActivity(Intent.createChooser(send, "Bhejo"));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void save() {
        Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        create.addCategory(Intent.CATEGORY_OPENABLE);
        create.setType("text/plain");
        create.putExtra(Intent.EXTRA_TITLE,
                "nijatva-diagnostics-" + System.currentTimeMillis() + ".txt");
        startActivityForResult(create, REQ_SAVE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_SAVE || resultCode != RESULT_OK || data == null) return;
        if (data.getData() == null || pendingReport == null) return;
        try {
            OutputStream out = getContentResolver().openOutputStream(data.getData());
            if (out != null) {
                try {
                    out.write(pendingReport.getBytes("UTF-8"));
                } finally {
                    out.close();
                }
                toast("Report save ho gayi");
            }
        } catch (Exception e) {
            toast("Save nahi hui: " + e.getClass().getSimpleName());
        } finally {
            pendingReport = null;
        }
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setTitle("Logs delete karein?")
                .setMessage("Sabhi log aur crash files hamesha ke liye chali jaayengi.")
                .setPositiveButton("Delete", (d, w) -> {
                    NjLog.clearAll(this);
                    build();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // --------------------------------------------------------------- views

    private String versionLine() {
        try {
            android.content.pm.PackageInfo p =
                    getPackageManager().getPackageInfo(getPackageName(), 0);
            long code = Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
            return p.versionName + " (code " + code + ")";
        } catch (Exception e) {
            return "unknown";
        }
    }

    private void title(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        tv.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        root.addView(tv);
    }

    private void section(String text) {
        TextView tv = new TextView(this);
        tv.setText(text.toUpperCase());
        tv.setTextColor(Color.parseColor("#C2664B"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setPadding(0, dp(20), 0, dp(6));
        root.addView(tv);
    }

    private void body(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#9E9E9E"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setPadding(0, dp(4), 0, dp(4));
        root.addView(tv);
    }

    private void kv(String key, String value) {
        TextView tv = new TextView(this);
        tv.setText(key + "   " + value);
        tv.setTextColor(Color.parseColor("#F2F2F2"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setPadding(0, dp(3), 0, dp(3));
        root.addView(tv);
    }

    private TextView mono(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#D8D8D8"));
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextIsSelectable(true);
        return tv;
    }

    private Button button(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        return b;
    }

    private void toast(String text) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }

    /** Convenience: open Diagnostics from any settings screen. */
    public static void open(Context ctx) {
        ctx.startActivity(new Intent(ctx, DiagnosticsActivity.class));
    }
}
