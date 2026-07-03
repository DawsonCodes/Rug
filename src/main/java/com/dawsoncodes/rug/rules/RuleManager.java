package com.dawsoncodes.rug.rules;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Rule definitions, descriptions, parsing, and config.yml persistence. */
public final class RuleManager {

    public static final List<String> RULES = Arrays.asList(
            "playerBackend", "verboseMessages", "skinLayers", "punchKnockback", "allowDuplicateOnlineNames",
            "broadcastDeaths", "sendQuitMessage", "keepInventory", "deathAlertSound", "summonAlertSound",
            "playerVisualEnabled", "playerHeadEnabled", "hitboxEnabled", "hitboxInvisible", "hitboxFireProof"
    );

    /** Short, human-readable descriptions shown by /rug rules. */
    public static final Map<String, String> DESCRIPTIONS = buildDescriptions();

    private static Map<String, String> buildDescriptions() {
        Map<String, String> map = new LinkedHashMap<String, String>();
        map.put("playerBackend", "auto / nms / visual fake-player backend");
        map.put("verboseMessages", "extra spawn/backend detail in chat + console");
        map.put("skinLayers", "all / none / comma list (cape,jacket,sleeves,pants,hat)");
        map.put("punchKnockback", "how far a punched fake player slides (0 = off)");
        map.put("allowDuplicateOnlineNames", "allow risky duplicate names of real players");
        map.put("broadcastDeaths", "broadcast a fake-player death line");
        map.put("sendQuitMessage", "broadcast a fake-player leave line after death/removal");
        map.put("keepInventory", "true = fake players keep items on death (no drops)");
        map.put("deathAlertSound", "sound on fake death: none/wither/guardian/dragon/hurt");
        map.put("summonAlertSound", "sound on visual-backend spawn (none by default)");
        map.put("playerVisualEnabled", "visual backend spawns a player-look armor stand");
        map.put("playerHeadEnabled", "visual backend uses a player head for the skin");
        map.put("hitboxEnabled", "visual backend spawns a hittable hidden hitbox");
        map.put("hitboxInvisible", "keep the visual-backend hitbox invisible");
        map.put("hitboxFireProof", "stop the visual-backend hitbox burning in daylight");
        return map;
    }

    private final JavaPlugin plugin;

    public RuleManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public String text(String rule, String fallback) {
        try {
            Object value = plugin.getConfig().get("rules." + rule);
            return value == null ? fallback : String.valueOf(value);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    public boolean bool(String rule, boolean fallback) {
        try {
            return plugin.getConfig().getBoolean("rules." + rule, fallback);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    public double dbl(String rule, double fallback) {
        try {
            Object value = plugin.getConfig().get("rules." + rule);
            if (value instanceof Number) return ((Number) value).doubleValue();
            if (value != null) return Double.parseDouble(String.valueOf(value));
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    public boolean verbose() {
        return bool("verboseMessages", false);
    }

    public String canonical(String input) {
        for (String rule : RULES) {
            if (rule.equalsIgnoreCase(input)) {
                return rule;
            }
        }
        return null;
    }

    public Object raw(String rule) {
        return plugin.getConfig().get("rules." + rule);
    }

    public void set(String rule, String rawValue) {
        FileConfiguration cfg = plugin.getConfig();
        String path = "rules." + rule;
        if (rawValue.equalsIgnoreCase("true") || rawValue.equalsIgnoreCase("false")) {
            cfg.set(path, Boolean.parseBoolean(rawValue));
        } else {
            cfg.set(path, rawValue);
        }
        plugin.saveConfig();
    }

    public void setRaw(String rule, Object value) {
        plugin.getConfig().set("rules." + rule, value);
        plugin.saveConfig();
    }

    /** GUI click-to-cycle behaviour for each rule type. */
    public void cycle(String rule) {
        FileConfiguration cfg = plugin.getConfig();
        String path = "rules." + rule;
        if ("playerBackend".equals(rule)) {
            String now = text(rule, "auto").toLowerCase(Locale.ROOT);
            cfg.set(path, now.equals("auto") ? "nms" : now.equals("nms") ? "visual" : "auto");
        } else if ("skinLayers".equals(rule)) {
            String now = text(rule, "all").toLowerCase(Locale.ROOT);
            cfg.set(path, now.equals("all") ? "none" : "all");
        } else if ("deathAlertSound".equals(rule)) {
            String now = text(rule, "wither").toLowerCase(Locale.ROOT);
            cfg.set(path, now.equals("wither") ? "none" : now.equals("none") ? "guardian" : now.equals("guardian") ? "hurt" : "wither");
        } else if ("punchKnockback".equals(rule)) {
            double now = dbl(rule, 0.55d);
            double next = now <= 0.0d ? 0.55d : now < 1.0d ? 1.25d : 0.0d;
            cfg.set(path, Double.valueOf(next));
        } else {
            cfg.set(path, !bool(rule, false));
        }
        plugin.saveConfig();
    }
}
