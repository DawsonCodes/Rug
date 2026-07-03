package com.dawsoncodes.rug.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/** Small chat/text helpers shared across Rug. */
public final class Text {

    public static final char COLOR = '§';
    public static final String DISPLAY_NAME = COLOR + "6Rug Engine";
    public static final String PREFIX = COLOR + "8[" + DISPLAY_NAME + COLOR + "8] " + COLOR + "7";

    private Text() {
    }

    public static String safeText(String raw) {
        return raw == null ? "no message" : raw.replace('\n', ' ').replace('\r', ' ');
    }

    public static String rootMessage(Throwable throwable) {
        Throwable t = throwable;
        while (t.getCause() != null) {
            t = t.getCause();
        }
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }

    public static boolean is(String actual, String expected) {
        return actual != null && actual.equalsIgnoreCase(expected);
    }

    public static List<String> filter(List<String> values, String prefix) {
        if (prefix == null || prefix.isEmpty()) {
            return new ArrayList<String>(values);
        }
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<String>();
        for (String value : values) {
            if (value.toLowerCase(Locale.ROOT).startsWith(lower)) {
                out.add(value);
            }
        }
        return out;
    }

    public static String join(String[] values, int start) {
        StringBuilder out = new StringBuilder();
        for (int i = start; i < values.length; i++) {
            if (i > start) out.append(' ');
            out.append(values[i]);
        }
        return out.toString();
    }

    public static List<String> unique(Collection<String> values) {
        return new ArrayList<String>(new LinkedHashSet<String>(values));
    }

    public static String stripColor(String text) {
        if (text == null) return null;
        return text.replaceAll("(?i)" + COLOR + "[0-9A-FK-OR]", "");
    }

    public static String shortId(java.util.UUID uuid) {
        return uuid == null ? "none" : uuid.toString().substring(0, 8);
    }
}
