package com.nijatva.logging;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;

import java.util.List;

/**
 * Reads the crashes and ANRs the system already recorded for this app.
 *
 * <p>This is the part people usually install a crash SDK for, and Android has
 * shipped it since API 30: no SDK, no permission, no network.
 */
final class ExitInfoReader {

    private ExitInfoReader() { }

    static void record(Context ctx) {
        if (Build.VERSION.SDK_INT < 30) return;
        try {
            ActivityManager am = ctx.getSystemService(ActivityManager.class);
            if (am == null) return;
            List<ApplicationExitInfo> list = am.getHistoricalProcessExitReasons(null, 0, 5);
            for (ApplicationExitInfo info : list) {
                int reason = info.getReason();
                String why;
                switch (reason) {
                    case ApplicationExitInfo.REASON_CRASH: why = "java crash"; break;
                    case ApplicationExitInfo.REASON_CRASH_NATIVE: why = "native crash"; break;
                    case ApplicationExitInfo.REASON_ANR: why = "ANR"; break;
                    case ApplicationExitInfo.REASON_LOW_MEMORY: why = "low memory"; break;
                    case ApplicationExitInfo.REASON_USER_REQUESTED: continue;
                    default: why = "exit " + reason; break;
                }
                NjLog.w("exitinfo", why
                        + " at " + new java.util.Date(info.getTimestamp())
                        + " (importance " + info.getImportance() + ")");
            }
        } catch (Throwable ignored) {
            // Some OEM builds throw here; logging must not crash the app.
        }
    }
}
