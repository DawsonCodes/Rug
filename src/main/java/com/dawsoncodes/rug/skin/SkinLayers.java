package com.dawsoncodes.rug.skin;

import java.util.Locale;

/** Parses the skinLayers rule ("all", "none", or a comma list) into the vanilla byte mask. */
public final class SkinLayers {

    private SkinLayers() {
    }

    public static byte mask(String rawValue) {
        String raw = (rawValue == null ? "all" : rawValue).toLowerCase(Locale.ROOT).replace(' ', '_');
        if (raw.equals("all") || raw.equals("true") || raw.equals("on")) return (byte) 0x7F;
        if (raw.equals("none") || raw.equals("false") || raw.equals("off")) return (byte) 0x00;
        int mask = 0;
        if (raw.contains("cape")) mask |= 0x01;
        if (raw.contains("jacket") || raw.contains("body") || raw.contains("coat")) mask |= 0x02;
        if (raw.contains("left_sleeve") || raw.contains("leftsleeve") || raw.contains("sleeves") || raw.contains("arms")) mask |= 0x04;
        if (raw.contains("right_sleeve") || raw.contains("rightsleeve") || raw.contains("sleeves") || raw.contains("arms")) mask |= 0x08;
        if (raw.contains("left_pants") || raw.contains("leftpants") || raw.contains("pants") || raw.contains("legs")) mask |= 0x10;
        if (raw.contains("right_pants") || raw.contains("rightpants") || raw.contains("pants") || raw.contains("legs")) mask |= 0x20;
        if (raw.contains("hat") || raw.contains("head") || raw.contains("helmet")) mask |= 0x40;
        return (byte) mask;
    }
}
