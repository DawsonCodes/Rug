package com.dawsoncodes.rug.util;

import org.bukkit.Location;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Small chat/text helpers shared across Rug. */
public final class Text {

    public static final char COLOR = '§';
    public static final String DISPLAY_NAME = COLOR + "6Rug Engine";
    public static final String PREFIX = COLOR + "8[" + DISPLAY_NAME + COLOR + "8] " + COLOR + "7";

    private Text() {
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

    /** A location as "world x, y, z" in whole blocks. */
    public static String describe(Location at) {
        return at == null ? "an unloaded chunk"
                : at.getWorld().getName() + " " + at.getBlockX() + ", " + at.getBlockY() + ", " + at.getBlockZ();
    }
}
