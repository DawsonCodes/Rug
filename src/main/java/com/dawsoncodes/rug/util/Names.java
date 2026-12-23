package com.dawsoncodes.rug.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Fake-player name rules: sanitizing, keys, and the generic default names. */
public final class Names {

    // Generic, neutral default fake-player names only. No real or personal names.
    public static final String DEFAULT_NAME = "RugBot";
    public static final List<String> DEFAULT_NAME_SUGGESTIONS = Arrays.asList(
            "RugBot", "TestBot", "BuilderBot", "MinerBot", "RedstoneBot",
            "UtilityBot", "SpawnBot", "DebugBot", "AlphaBot", "BetaBot"
    );

    private static final int MAX_LENGTH = 16;

    private Names() {
    }

    public static String sanitize(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return DEFAULT_NAME;
        }
        String cleaned = raw.replaceAll("[^A-Za-z0-9_]", "");
        if (cleaned.isEmpty()) {
            cleaned = DEFAULT_NAME;
        }
        if (cleaned.length() > MAX_LENGTH) {
            cleaned = cleaned.substring(0, MAX_LENGTH);
        }
        return cleaned;
    }

    /** True if sanitizing had to cut the name down to Minecraft's 16 characters. */
    public static boolean isTooLong(String raw) {
        return raw != null && raw.replaceAll("[^A-Za-z0-9_]", "").length() > MAX_LENGTH;
    }

    /** Adds a suffix, shortening the name first if the result would be too long. */
    public static String withSuffix(String name, String suffix) {
        return name.substring(0, Math.min(name.length(), MAX_LENGTH - suffix.length())) + suffix;
    }

    public static String key(String rawName) {
        return sanitize(rawName).toLowerCase(Locale.ROOT);
    }

    /** Deterministic UUID a fake player spawns under. */
    public static UUID fakeUuid(String name) {
        return UUID.nameUUIDFromBytes(("Rug:" + sanitize(name)).getBytes(StandardCharsets.UTF_8));
    }

    public static Player findOnlineIgnoreCase(String rawName) {
        String name = sanitize(rawName);
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getName().equalsIgnoreCase(name)) return player;
        }
        return null;
    }
}
