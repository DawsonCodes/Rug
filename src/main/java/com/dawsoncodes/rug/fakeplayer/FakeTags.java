package com.dawsoncodes.rug.fakeplayer;

import com.dawsoncodes.rug.util.Names;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** Scoreboard-tag identity for every entity Rug spawns, plus tag-based lookups. */
public final class FakeTags {

    public static final String HITBOX_TAG = "rug_hitbox";
    public static final String VISUAL_TAG = "rug_visual";
    public static final String NMS_TAG = "rug_nms_player";
    private static final String NAME_TAG_PREFIX = "rug_name_";

    private FakeTags() {
    }

    public static void tag(Entity entity, String mainTag, String name) {
        entity.addScoreboardTag(mainTag);
        entity.addScoreboardTag(NAME_TAG_PREFIX + Names.key(name));
    }

    /**
     * True for Rug's own clientless players. The UUID must match too, so a real
     * player who was given the tag by hand is never treated as a bot.
     */
    public static boolean isFakePlayer(Entity entity) {
        return entity instanceof Player player
                && player.getScoreboardTags().contains(NMS_TAG)
                && player.getUniqueId().equals(Names.fakeUuid(player.getName()));
    }

    /** True for the armor stand or hitbox of the visual backend. */
    public static boolean isVisualPart(Entity entity) {
        return entity.getScoreboardTags().contains(HITBOX_TAG) || entity.getScoreboardTags().contains(VISUAL_TAG);
    }

    /** Loaded visual-backend entities, optionally only those of one fake. */
    public static List<Entity> findVisualParts(String nameOrNull) {
        String nameTag = nameOrNull == null ? null : NAME_TAG_PREFIX + Names.key(nameOrNull);
        List<Entity> matches = new ArrayList<>();
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (isVisualPart(entity) && (nameTag == null || entity.getScoreboardTags().contains(nameTag))) {
                    matches.add(entity);
                }
            }
        }
        return matches;
    }

    public static int removeVisualParts(String nameOrNull) {
        List<Entity> parts = findVisualParts(nameOrNull);
        parts.forEach(Entity::remove);
        return parts.size();
    }
}
