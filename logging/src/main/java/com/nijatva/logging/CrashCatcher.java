package com.nijatva.logging;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Writes one text file per crash into the app's own storage and then lets the
 * platform kill the process as usual.
 *
 * <p>No network code. No identifier. The file is plain text the user can read,
 * and it is only ever shared when the user presses share.
 */
final class CrashCatcher {

    private static final SimpleDateFormat NAME =
            new SimpleDateFormat("yyyy-MM-dd'T'HH-mm-ss", Locale.US);
    private static final SimpleDateFormat WHEN =
            new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US);

    private CrashCatcher() { }

    static void install(final Context ctx) {
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();

        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                write(ctx, thread, throwable);
            } catch (Throwable ignored) {
                // Never mask the original crash.
            } finally {
                if (previous != null) previous.uncaughtException(thread, throwable);
            }
        });
    }

    private static void write(Context ctx, Thread thread, Throwable t) {
        NjLog.countCrash(ctx);

        StringBuilder sb = new StringBuilder(4096);
        sb.append("Nijatva crash report\n\n");
        sb.append("app        ").append(packageLine(ctx)).append('\n');
        sb.append("android    ").append(Build.VERSION.RELEASE)
          .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("device     ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        sb.append("abi        ").append(Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "-").append('\n');
        sb.append("when       ").append(WHEN.format(new Date())).append('\n');
        sb.append("type       java crash\n");
        sb.append("thread     ").append(thread.getName()).append('\n');
        sb.append("\n--- stack ---\n");
        sb.append(android.util.Log.getStackTraceString(t));
        sb.append("\n--- last ").append(200).append(" log lines ---\n");
        List<String> lines = NjLog.recent(200);
        for (String line : Redactor.redactLines(lines)) sb.append(line).append('\n');

        File file = new File(NjLog.logDir(ctx),
                "crash-" + NAME.format(new Date()) + ".txt");
        try {
            FileWriter w = new FileWriter(file, false);
            try {
                w.write(sb.toString());
            } finally {
                w.close();
            }
        } catch (IOException ignored) {
            // If the disk is full there is nothing useful left to do.
        }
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
