package com.dawsoncodes.rug.rules;

import com.dawsoncodes.rug.skin.SkinLayers;
import com.dawsoncodes.rug.util.Sounds;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Rule definitions, validation, and config.yml persistence. */
public final class RuleManager {

    /** The punchKnockback value that feels exactly like hitting a normal player. */
    public static final double VANILLA_KNOCKBACK = 0.55;
    private static final double MAX_KNOCKBACK = 10.0;

    /** One rule: its default, what it does, and which values to offer. */
    public record Rule(String name, Object fallback, String description, List<String> suggestions) {

        /** Turns user input into the value to store, or explains what is allowed. */
        Object parse(String input) {
            String value = input.trim().toLowerCase(Locale.ROOT);
            if (fallback instanceof Boolean) {
                return switch (value) {
                    case "true", "on", "yes" -> true;
                    case "false", "off", "no" -> false;
                    default -> throw new IllegalArgumentException("use true or false");
                };
            }
            if (fallback instanceof Double) {
                try {
                    double number = Double.parseDouble(value);
                    if (number >= 0.0 && number <= MAX_KNOCKBACK) return number;
                } catch (NumberFormatException ignored) {
                    // Reported below, together with out-of-range numbers.
                }
                throw new IllegalArgumentException("use a number from 0 to " + (int) MAX_KNOCKBACK);
            }
            if (name.equals("skinLayers")) {
                if (SkinLayers.parse(value) >= 0) return value;
                throw new IllegalArgumentException("use all, none, or a list of cape, jacket, sleeves, pants, hat");
            }
            if (suggestions.contains(value)) return value;
            throw new IllegalArgumentException("use one of " + String.join(", ", suggestions));
        }
    }

    private static final Map<String, Rule> RULES = new LinkedHashMap<>();

    static {
        List<String> sounds = Sounds.DEATH_SOUNDS.stream().map(Sounds.SoundOption::key).toList();
        text("playerBackend", "auto", "auto / nms / visual fake-player backend", List.of("auto", "nms", "visual"));
        flag("verboseMessages", false, "extra spawn/backend detail in chat");
        text("skinLayers", "all", "all / none / comma list (cape,jacket,sleeves,pants,hat)",
                List.of("all", "none", "cape,jacket,sleeves,pants,hat"));
        add(new Rule("punchKnockback", VANILLA_KNOCKBACK, "how hard hits push a fake player (0.55 = vanilla, 0 = off)",
                List.of("0", "0.55", "1.25")));
        flag("allowDuplicateOnlineNames", false, "allow risky duplicate names of real players");
        flag("broadcastDeaths", true, "show fake-player death messages");
        flag("sendQuitMessage", true, "show a leave message after death/removal");
        flag("keepInventory", false, "a dead fake player gets its items back on its next spawn");
        text("deathAlertSound", "wither", "sound everyone hears when a fake player dies", sounds);
        text("summonAlertSound", "none", "sound on visual-backend spawn", sounds);
        flag("playerVisualEnabled", true, "visual backend spawns a player-look armor stand");
        flag("playerHeadEnabled", true, "visual backend wears the requested skin's head");
        flag("hitboxEnabled", true, "visual backend spawns a hittable hidden hitbox");
        flag("hitboxInvisible", true, "keep the visual-backend hitbox invisible");
        flag("hitboxFireProof", true, "stop the visual-backend hitbox from burning");
    }

    private static void flag(String name, boolean fallback, String description) {
        add(new Rule(name, fallback, description, List.of("true", "false")));
    }

    private static void text(String name, String fallback, String description, List<String> suggestions) {
        add(new Rule(name, fallback, description, suggestions));
    }

    private static void add(Rule rule) {
        RULES.put(rule.name, rule);
    }

    private final JavaPlugin plugin;

    public RuleManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public static List<Rule> all() {
        return new ArrayList<>(RULES.values());
    }

    public static List<String> names() {
        return new ArrayList<>(RULES.keySet());
    }

    /** Finds a rule by name, ignoring case; null if there is no such rule. */
    public static Rule find(String input) {
        for (Rule rule : RULES.values()) {
            if (rule.name.equalsIgnoreCase(input)) return rule;
        }
        return null;
    }

    /** The current value; hand-edited nonsense in config.yml counts as the default. */
    private Object value(String name) {
        Rule rule = RULES.get(name);
        Object stored = plugin.getConfig().get("rules." + name);
        if (stored == null) return rule.fallback;
        try {
            return rule.parse(String.valueOf(stored));
        } catch (IllegalArgumentException invalid) {
            return rule.fallback;
        }
    }

    public String text(String name) {
        return String.valueOf(value(name));
    }

    public boolean bool(String name) {
        return (boolean) value(name);
    }

    public double number(String name) {
        return (double) value(name);
    }

    /** Validates and saves a value. The exception message says what is allowed. */
    public void set(String name, String input) {
        plugin.getConfig().set("rules." + name, RULES.get(name).parse(input));
        plugin.saveConfig();
    }

    /** GUI click-to-cycle: moves on to the next suggested value. */
    public void cycle(String name) {
        Rule rule = RULES.get(name);
        Object current = value(name);
        List<String> options = rule.suggestions;
        int next = 0;
        for (int i = 0; i < options.size(); i++) {
            if (rule.parse(options.get(i)).equals(current)) next = (i + 1) % options.size();
        }
        set(name, options.get(next));
    }
}
