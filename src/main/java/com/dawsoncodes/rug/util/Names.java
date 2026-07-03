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
        if (cleaned.length() > 16) {
            cleaned = cleaned.substring(0, 16);
        }
        return cleaned;
    }

    public static String key(String rawName) {
        return sanitize(rawName).toLowerCase(Locale.ROOT);
    }

    /** Deterministic UUID a fake player spawns under (matches the NMS spawn path). */
    public static UUID fakeUuid(String name) {
        return UUID.nameUUIDFromBytes(("Rug:" + sanitize(name)).getBytes(StandardCharsets.UTF_8));
    }

    public static Player findOnlineIgnoreCase(String rawName) {
        String name = sanitize(rawName);
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                if (player.getName().equalsIgnoreCase(name)) return player;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }
}
