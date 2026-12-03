package com.nijatva.logging;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The only logger a Nijatva app needs.
 *
 * <p>Three properties matter more than features:
 * <ul>
 *   <li>nothing is sent anywhere — there is no network code in this module at all;</li>
 *   <li>the buffer is bounded, so a chatty app cannot fill the disk;</li>
 *   <li>every line the app writes is one the user can read on the Diagnostics screen.</li>
 * </ul>
 *
 * <p>Install once, from {@code Application.onCreate()}:
 * <pre>
 *   NjLog.install(this);
 *   NjLog.markAppStart();
 * </pre>
 */
public final class NjLog {

    public enum Level { V, D, I, W, E }

    /** Lines kept in memory for the Diagnostics screen and for a crash report. */
    public static final int RING_SIZE = 2000;
    /** One file may grow to this size before it rotates. */
    public static final long FILE_MAX_BYTES = 512 * 1024;
    /** Older files are deleted beyond this count. */
    public static final int FILE_KEEP = 5;
    /** Files older than this are deleted at install time. */
    public static final int FILE_KEEP_DAYS = 7;

    private static final String PREFS = "nj_log";
    private static final String K_SESSIONS = "sessions";
    private static final String K_CRASHES = "crashes";
    private static final String K_VERBOSE = "verbose";
    private static final String K_START = "start_ms";

    private static final SimpleDateFormat TIME =
            new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);
    private static final SimpleDateFormat DAY =
            new SimpleDateFormat("yyyy-MM-dd", Locale.US);

    private static final Object LOCK = new Object();
    private static final ArrayDeque<String> RING = new ArrayDeque<>(RING_SIZE);

    private static volatile Context appContext;
    private static volatile boolean installed;

    private NjLog() { }

    public static void install(Context context) {
        if (installed) return;
        Context app = context.getApplicationContext();
        appContext = app;
        synchronized (LOCK) {
            if (installed) return;
            installed = true;
        }
        prefs(app).edit().putInt(K_SESSIONS, sessions(app) + 1).apply();
        expireOldFiles(app);
        CrashCatcher.install(app);
        ExitInfoReader.record(app);
        i("njlog", "session " + sessions(app) + " started");
    }

    /** Call as the first statement of {@code Application.onCreate()}. */
    public static void markAppStart() {
        long at = SystemClock.elapsedRealtime();
        if (appContext != null) prefs(appContext).edit().putLong(K_START, at).apply();
    }

    /** Milliseconds since {@link #markAppStart()}, or -1 if it was never called. */
    public static long startupMillis() {
        if (appContext == null) return -1;
        long at = prefs(appContext).getLong(K_START, 0);
        if (at == 0) return -1;
        return SystemClock.elapsedRealtime() - at;
    }

    // ---------------------------------------------------------------- logging

    public static void v(String tag, String msg) { write(Level.V, tag, msg, null); }
    public static void d(String tag, String msg) { write(Level.D, tag, msg, null); }
    public static void i(String tag, String msg) { write(Level.I, tag, msg, null); }
    public static void w(String tag, String msg) { write(Level.W, tag, msg, null); }
    public static void e(String tag, String msg) { write(Level.E, tag, msg, null); }
    public static void e(String tag, String msg, Throwable t) { write(Level.E, tag, msg, t); }

    private static void write(Level level, String tag, String msg, Throwable t) {
        if (level == Level.V && !isVerbose()) return;
        String line = TIME.format(new Date()) + " " + level.name() + " " + tag + ": " + msg;
        synchronized (LOCK) {
            RING.addLast(line);
            while (RING.size() > RING_SIZE) RING.removeFirst();
        }
        if (t != null) {
            for (StackTraceElement el : t.getStackTrace()) {
                String s = "    at " + el;
                synchronized (LOCK) {
                    RING.addLast(s);
                    while (RING.size() > RING_SIZE) RING.removeFirst();
                }
            }
        }
        appendToFile(line);
    }

    private static void appendToFile(String line) {
        Context ctx = appContext;
        if (ctx == null) return;
        synchronized (LOCK) {
            File dir = logDir(ctx);
            File file = new File(dir, "app-" + DAY.format(new Date()) + ".log");
            try {
                if (file.length() > FILE_MAX_BYTES) rotate(ctx, dir);
                FileWriter w = new FileWriter(file, true);
                try {
                    w.write(line);
                    w.write('\n');
                } finally {
                    w.close();
                }
            } catch (IOException ignored) {
                // Logging must never crash the app.
            }
        }
    }

    private static void rotate(Context ctx, File dir) {
        File[] files = dir.listFiles();
        if (files == null) return;
        java.util.Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        int keep = FILE_KEEP - 1;
        for (int i = 0; i < files.length - keep; i++) {
            //noinspection ResultOfMethodCallIgnored
            files[i].delete();
        }
        File current = new File(dir, "app-" + DAY.format(new Date()) + ".log");
        File next = new File(dir, "app-" + DAY.format(new Date()) + "-" + System.currentTimeMillis() + ".log");
        //noinspection ResultOfMethodCallIgnored
        current.renameTo(next);
    }

    // ------------------------------------------------------------------ reads

    /** Snapshot of the ring buffer, oldest first. */
    public static List<String> recent(int max) {
        synchronized (LOCK) {
            int size = RING.size();
            int skip = Math.max(0, size - max);
            List<String> out = new ArrayList<>(Math.min(size, max));
            int i = 0;
            for (String line : RING) {
                if (i++ < skip) continue;
                out.add(line);
            }
            return out;
        }
    }

    public static int sessions(Context ctx) {
        return prefs(ctx).getInt(K_SESSIONS, 0);
    }

    public static int crashes(Context ctx) {
        return prefs(ctx).getInt(K_CRASHES, 0);
    }

    static void countCrash(Context ctx) {
        prefs(ctx).edit().putInt(K_CRASHES, crashes(ctx) + 1).apply();
    }

    /** Crash-free sessions as a percentage, or 100 when there have been no crashes. */
    public static int crashFreePercent(Context ctx) {
        int s = sessions(ctx);
        int c = crashes(ctx);
        if (s <= 0) return 100;
        int ok = Math.max(0, s - c);
        return Math.round(100f * ok / s);
    }

    public static boolean isVerbose() {
        Context ctx = appContext;
        return ctx != null && prefs(ctx).getBoolean(K_VERBOSE, false);
    }

    public static void setVerbose(boolean on) {
        Context ctx = appContext;
        if (ctx == null) return;
        prefs(ctx).edit().putBoolean(K_VERBOSE, on).apply();
        i("njlog", "verbose logging " + (on ? "on" : "off"));
    }

    public static File logDir(Context ctx) {
        File dir = new File(ctx.getFilesDir(), "logs");
        //noinspection ResultOfMethodCallIgnored
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    /** Deletes every log and every crash file. The toggle going off calls this. */
    public static void clearAll(Context ctx) {
        synchronized (LOCK) {
            RING.clear();
        }
        File[] files = logDir(ctx).listFiles();
        if (files != null) {
            for (File f : files) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        i("njlog", "logs cleared by the user");
    }

    private static void expireOldFiles(Context ctx) {
        File[] files = logDir(ctx).listFiles();
        if (files == null) return;
        long cutoff = System.currentTimeMillis() - FILE_KEEP_DAYS * 24L * 60L * 60L * 1000L;
        for (File f : files) {
            if (f.lastModified() < cutoff) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
