package com.nijatva.logging;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Removes the things that would identify a user before a report leaves the
 * device: home paths, phone numbers, e-mail addresses and full URLs.
 *
 * <p>Redaction happens on export only. The raw lines stay on the device, where
 * the user can read them.
 */
public final class Redactor {

    private static final Pattern PATH =
            Pattern.compile("(/(?:data|storage|sdcard|mnt|home)/[^\\s\"']*)");
    private static final Pattern PHONE =
            Pattern.compile("\\b(\\d{2})\\d{6,8}(\\d{2})\\b");
    private static final Pattern MAIL =
            Pattern.compile("\\b[\\w.+-]+@[\\w-]+\\.[\\w.]+\\b");
    private static final Pattern URL =
            Pattern.compile("\\bhttps?://([^/\\s\"']+)([^\\s\"']*)");

    private Redactor() { }

    public static String redact(String line) {
        if (line == null) return "";
        String out = PATH.matcher(line).replaceAll("…/<path>");
        out = PHONE.matcher(out).replaceAll("$1••••••$2");
        out = MAIL.matcher(out).replaceAll("…@…");
        out = URL.matcher(out).replaceAll("$1/…");
        return out;
    }

    public static List<String> redactLines(List<String> lines) {
        List<String> out = new ArrayList<>(lines.size());
        for (String l : lines) out.add(redact(l));
        return out;
    }
}
