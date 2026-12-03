package com.nijatva.logging;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Builds the exact text the user is about to share, so the Diagnostics screen
 * can show it before anything leaves the device.
 */
public final class ReportBuilder {

    private static final SimpleDateFormat WHEN =
            new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US);

    private ReportBuilder() { }

    /** Text the user will see in the preview. Redacted. */
    public static String preview(Context ctx, int logLines) {
        return build(ctx, logLines, false);
    }

    /**
     * @param raw when true, paths and numbers are kept. Only reachable from a
     *            checkbox the user has to tick themselves.
     */
    public static String build(Context ctx, int logLines, boolean raw) {
        StringBuilder sb = new StringBuilder(8192);
        sb.append("Nijatva diagnostics\n\n");
        sb.append("app        ").append(packageLine(ctx)).append('\n');
        sb.append("android    ").append(Build.VERSION.RELEASE)
          .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("device     ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        sb.append("when       ").append(WHEN.format(new Date())).append('\n');
        sb.append("sessions   ").append(NjLog.sessions(ctx))
          .append(" · crashes ").append(NjLog.crashes(ctx))
          .append(" · crash-free ").append(NjLog.crashFreePercent(ctx)).append("%\n");
        long startup = NjLog.startupMillis();
        sb.append("startup    ").append(startup < 0 ? "not measured" : startup + " ms").append('\n');
        sb.append("redacted   ").append(raw ? "NO — user chose to send raw" : "yes").append('\n');

        File[] crashes = crashFiles(ctx);
        sb.append("\ncrashes on device: ").append(crashes.length).append('\n');
        for (File f : crashes) sb.append("  ").append(f.getName()).append('\n');

        sb.append("\n--- last ").append(logLines).append(" log lines ---\n");
        List<String> lines = NjLog.recent(logLines);
        if (!raw) lines = Redactor.redactLines(lines);
        for (String line : lines) sb.append(line).append('\n');
        return sb.toString();
    }

    /** Crash files, newest first. */
    public static File[] crashFiles(Context ctx) {
        File[] files = NjLog.logDir(ctx).listFiles((dir, name) -> name.startsWith("crash-"));
        if (files == null) return new File[0];
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return files;
    }

    private static String packageLine(Context ctx) {
        try {
            PackageInfo p = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            long code = Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
            return ctx.getPackageName() + " " + p.versionName + " (code " + code + ")";
        } catch (Exception e) {
            return ctx.getPackageName() + " (version unknown)";
        }
    }
}
