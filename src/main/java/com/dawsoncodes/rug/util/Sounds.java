package com.dawsoncodes.rug.util;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;

import java.util.List;

/** Death-sound catalog and the small sound effects Rug plays. */
public final class Sounds {

    /** One pick-and-choose sound catalog entry; "none" has no sound. */
    public record SoundOption(String key, String label, Material icon, String sound) {
    }

    /** Pick-and-choose death sound catalog. Wither stays the default. */
    public static final List<SoundOption> DEATH_SOUNDS = List.of(
            new SoundOption("none", "No sound", Material.BARRIER, null),
            new SoundOption("wither", "Wither spawn (default)", Material.WITHER_SKELETON_SKULL, "entity.wither.spawn"),
            new SoundOption("wither_death", "Wither death", Material.WITHER_ROSE, "entity.wither.death"),
            new SoundOption("guardian", "Elder guardian", Material.PRISMARINE_SHARD, "entity.elder_guardian.curse"),
            new SoundOption("dragon", "Dragon growl", Material.DRAGON_HEAD, "entity.ender_dragon.growl"),
            new SoundOption("dragon_death", "Dragon death", Material.DRAGON_EGG, "entity.ender_dragon.death"),
            new SoundOption("hurt", "Player hurt", Material.REDSTONE, "entity.player.hurt"),
            new SoundOption("death", "Player death", Material.SKELETON_SKULL, "entity.player.death"),
            new SoundOption("totem", "Totem use", Material.TOTEM_OF_UNDYING, "item.totem.use"),
            new SoundOption("levelup", "Level up", Material.EXPERIENCE_BOTTLE, "entity.player.levelup"),
            new SoundOption("anvil", "Anvil land", Material.ANVIL, "block.anvil.land"),
            new SoundOption("bell", "Bell", Material.BELL, "block.bell.use"),
            new SoundOption("explode", "Explosion", Material.TNT, "entity.generic.explode"),
            new SoundOption("creeper", "Creeper hiss", Material.CREEPER_HEAD, "entity.creeper.primed"),
            new SoundOption("thunder", "Thunder", Material.LIGHTNING_ROD, "entity.lightning_bolt.thunder"),
            new SoundOption("ghast", "Ghast scream", Material.GHAST_TEAR, "entity.ghast.scream"),
            new SoundOption("villager_no", "Villager no", Material.EMERALD, "entity.villager.no"),
            new SoundOption("raid_horn", "Raid horn", Material.GOAT_HORN, "event.raid.horn"),
            new SoundOption("pling", "Note pling", Material.NOTE_BLOCK, "block.note_block.pling"),
            new SoundOption("bass", "Note bass", Material.JUKEBOX, "block.note_block.bass"),
            new SoundOption("exp", "Experience pickup", Material.LAPIS_LAZULI, "entity.experience_orb.pickup"));

    private Sounds() {
    }

    /** Plays a catalog sound to every online player, wherever they are. */
    public static void playToAll(String key) {
        for (Player player : Bukkit.getOnlinePlayers()) playTo(player, key);
    }

    public static void playTo(Player player, String key) {
        for (SoundOption option : DEATH_SOUNDS) {
            if (option.key.equals(key) && option.sound != null) {
                player.playSound(player.getLocation(), option.sound, SoundCategory.MASTER, 1.0f, 1.0f);
            }
        }
    }

    /** Short teleport "woosh" at a location. */
    public static void playWoosh(Location at) {
        at.getWorld().playSound(at, "entity.enderman.teleport", SoundCategory.PLAYERS, 0.8f, 1.0f);
        at.getWorld().spawnParticle(Particle.PORTAL, at.clone().add(0.0, 1.0, 0.0), 30, 0.3, 0.6, 0.3, 0.05);
    }
}
