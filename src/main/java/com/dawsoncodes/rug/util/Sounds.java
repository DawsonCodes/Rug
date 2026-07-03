package com.dawsoncodes.rug.util;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Death-sound catalog and reflective, version-safe Sound resolution. */
public final class Sounds {

    /** One pick-and-choose sound catalog entry. */
    public static final class SoundOption {
        public final String key;
        public final String label;
        public final Material icon;
        public final String[] fieldNames;

        SoundOption(String key, String label, Material icon, String[] fieldNames) {
            this.key = key;
            this.label = label;
            this.icon = icon;
            this.fieldNames = fieldNames;
        }
    }

    /** Pick-and-choose death sound catalog. Wither stays the default. */
    public static final List<SoundOption> DEATH_SOUNDS = buildDeathSounds();

    private Sounds() {
    }

    private static List<SoundOption> buildDeathSounds() {
        List<SoundOption> list = new ArrayList<SoundOption>();
        list.add(new SoundOption("none", "No sound", Material.BARRIER, new String[]{}));
        list.add(new SoundOption("wither", "Wither spawn (default)", Material.WITHER_SKELETON_SKULL, new String[]{"ENTITY_WITHER_SPAWN", "WITHER_SPAWN"}));
        list.add(new SoundOption("wither_death", "Wither death", Material.WITHER_ROSE, new String[]{"ENTITY_WITHER_DEATH"}));
        list.add(new SoundOption("guardian", "Elder guardian", Material.PRISMARINE_SHARD, new String[]{"ENTITY_ELDER_GUARDIAN_CURSE"}));
        list.add(new SoundOption("dragon", "Dragon growl", Material.DRAGON_HEAD, new String[]{"ENTITY_ENDER_DRAGON_GROWL"}));
        list.add(new SoundOption("dragon_death", "Dragon death", Material.DRAGON_EGG, new String[]{"ENTITY_ENDER_DRAGON_DEATH"}));
        list.add(new SoundOption("hurt", "Player hurt", Material.REDSTONE, new String[]{"ENTITY_PLAYER_HURT"}));
        list.add(new SoundOption("death", "Player death", Material.SKELETON_SKULL, new String[]{"ENTITY_PLAYER_DEATH"}));
        list.add(new SoundOption("totem", "Totem use", Material.TOTEM_OF_UNDYING, new String[]{"ITEM_TOTEM_USE"}));
        list.add(new SoundOption("levelup", "Level up", Material.EXPERIENCE_BOTTLE, new String[]{"ENTITY_PLAYER_LEVELUP"}));
        list.add(new SoundOption("anvil", "Anvil land", Material.ANVIL, new String[]{"BLOCK_ANVIL_LAND"}));
        list.add(new SoundOption("bell", "Bell", Material.BELL, new String[]{"BLOCK_BELL_USE"}));
        list.add(new SoundOption("explode", "Explosion", Material.TNT, new String[]{"ENTITY_GENERIC_EXPLODE"}));
        list.add(new SoundOption("creeper", "Creeper hiss", Material.CREEPER_HEAD, new String[]{"ENTITY_CREEPER_PRIMED"}));
        list.add(new SoundOption("thunder", "Thunder", Material.LIGHTNING_ROD, new String[]{"ENTITY_LIGHTNING_BOLT_THUNDER"}));
        list.add(new SoundOption("ghast", "Ghast scream", Material.GHAST_TEAR, new String[]{"ENTITY_GHAST_SCREAM"}));
        list.add(new SoundOption("villager_no", "Villager no", Material.EMERALD, new String[]{"ENTITY_VILLAGER_NO"}));
        list.add(new SoundOption("raid_horn", "Raid horn", Material.GOAT_HORN, new String[]{"EVENT_RAID_HORN"}));
        list.add(new SoundOption("pling", "Note pling", Material.NOTE_BLOCK, new String[]{"BLOCK_NOTE_BLOCK_PLING"}));
        list.add(new SoundOption("bass", "Note bass", Material.NOTE_BLOCK, new String[]{"BLOCK_NOTE_BLOCK_BASS"}));
        list.add(new SoundOption("exp", "Experience pickup", Material.EXPERIENCE_BOTTLE, new String[]{"ENTITY_EXPERIENCE_ORB_PICKUP"}));
        return list;
    }

    /**
     * Resolves a friendly sound key to a Bukkit {@link Sound} via reflection on
     * the catalog's candidate field names. Reflection keeps it compile-safe across
     * Paper versions even if a particular constant is renamed or missing.
     */
    public static Sound fromConfig(String wanted) {
        if (wanted == null) return defaultDeathSound();
        String key = wanted.toLowerCase(Locale.ROOT).trim();
        if (key.equals("none") || key.equals("off") || key.equals("false")) return null;
        for (SoundOption option : DEATH_SOUNDS) {
            if (option.key.equals(key)) {
                Sound resolved = resolve(option.fieldNames);
                return resolved != null ? resolved : defaultDeathSound();
            }
        }
        Sound direct = resolve(new String[]{key.toUpperCase(Locale.ROOT)});
        return direct != null ? direct : defaultDeathSound();
    }

    public static Sound defaultDeathSound() {
        return resolve(new String[]{"ENTITY_WITHER_SPAWN", "WITHER_SPAWN"});
    }

    public static Sound resolve(String[] fieldNames) {
        for (String fieldName : fieldNames) {
            try {
                Field field = Sound.class.getField(fieldName);
                Object value = field.get(null);
                if (value instanceof Sound) return (Sound) value;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    /** Plays a configured sound value ("none" is silent) to every online player. */
    public static void playConfigured(String configuredValue, float volume, float pitch) {
        if (configuredValue == null || configuredValue.equalsIgnoreCase("none")
                || configuredValue.equalsIgnoreCase("off") || configuredValue.equalsIgnoreCase("false")) {
            return;
        }
        Sound sound = fromConfig(configuredValue);
        if (sound == null) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                Location location = player.getLocation();
                player.playSound(location, sound, SoundCategory.MASTER, volume, pitch);
            } catch (Throwable ignored) {
            }
        }
    }

    public static void previewTo(Player player, String key) {
        Sound sound = fromConfig(key);
        if (sound == null) return;
        try {
            player.playSound(player.getLocation(), sound, SoundCategory.MASTER, 1.0f, 1.0f);
        } catch (Throwable ignored) {
        }
    }

    /** Short teleport "woosh" at a location, for the duplicate-spawn/tp effect. */
    public static void playWoosh(Location location) {
        if (location == null || location.getWorld() == null) return;
        Sound sound = resolve(new String[]{"ENTITY_ENDERMAN_TELEPORT"});
        if (sound != null) {
            try {
                location.getWorld().playSound(location, sound, SoundCategory.PLAYERS, 0.8f, 1.0f);
            } catch (Throwable ignored) {
            }
        }
        try {
            org.bukkit.Particle particle = org.bukkit.Particle.valueOf("PORTAL");
            location.getWorld().spawnParticle(particle, location.clone().add(0.0, 1.0, 0.0), 30, 0.3, 0.6, 0.3, 0.05);
        } catch (Throwable ignored) {
        }
    }
}
