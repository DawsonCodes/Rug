package com.dawsoncodes.rug.skin;

import java.util.Locale;

/** Parses the skinLayers rule ("all", "none", or a comma list) into the vanilla byte mask. */
public final class SkinLayers {

    private static final int ALL = 0x7F;

    private SkinLayers() {
    }

    /** The mask for a stored rule value; anything unreadable shows every layer. */
    public static byte mask(String value) {
        int mask = parse(value);
        return (byte) (mask < 0 ? ALL : mask);
    }

    /** Returns the mask, or -1 if the text contains an unknown layer name. */
    public static int parse(String value) {
        int mask = 0;
        for (String part : value.toLowerCase(Locale.ROOT).split("[,\\s]+")) {
            int layer = switch (part) {
                case "all", "true", "on" -> ALL;
                case "none", "false", "off" -> 0;
                case "cape" -> 0x01;
                case "jacket", "body", "coat" -> 0x02;
                case "left_sleeve" -> 0x04;
                case "right_sleeve" -> 0x08;
                case "sleeves", "arms" -> 0x0C;
                case "left_pants" -> 0x10;
                case "right_pants" -> 0x20;
                case "pants", "legs" -> 0x30;
                case "hat", "head", "helmet" -> 0x40;
                default -> -1;
            };
            if (layer < 0) return -1;
            mask |= layer;
        }
        return mask;
    }
}
