package com.dawsoncodes.rug.fakeplayer;

import com.dawsoncodes.rug.nms.ReflectionUtil;
import com.dawsoncodes.rug.util.Names;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Scoreboard-tag identity for every entity Rug spawns, plus tag-based lookups. */
public final class FakeTags {

    public static final String HITBOX_TAG = "rug_hitbox";
    public static final String VISUAL_TAG = "rug_visual";
    public static final String REMOVING_TAG = "rug_removing";
    public static final String NMS_TAG = "rug_nms_player";
    public static final String NAME_TAG_PREFIX = "rug_name_";
    public static final String SKIN_TAG_PREFIX = "rug_skin_";

    private FakeTags() {
    }

    public static String nameTag(String name) {
        return NAME_TAG_PREFIX + Names.sanitize(name).toLowerCase(Locale.ROOT);
    }

    public static String skinTag(String name) {
        return SKIN_TAG_PREFIX + Names.sanitize(name).toLowerCase(Locale.ROOT);
    }

    public static boolean hasTag(Entity entity, String tag) {
        try {
            Set<String> tags = entity.getScoreboardTags();
            return tags != null && tags.contains(tag);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    public static Set<String> tagsOf(Object entity) {
        try {
            if (entity instanceof Entity) {
                Set<String> tags = ((Entity) entity).getScoreboardTags();
                return tags == null ? Collections.<String>emptySet() : tags;
            }
            Object tags = entity.getClass().getMethod("getScoreboardTags").invoke(entity);
            if (tags instanceof Set) {
                return (Set<String>) tags;
            }
        } catch (Throwable ignored) {
        }
        return Collections.emptySet();
    }

    public static void tagEntity(Object entity, String mainTag, String name, String skinName) {
        ReflectionUtil.invokeIfExists(entity, "addScoreboardTag", new Class[]{String.class}, mainTag);
        ReflectionUtil.invokeIfExists(entity, "addScoreboardTag", new Class[]{String.class}, nameTag(name));
        ReflectionUtil.invokeIfExists(entity, "addScoreboardTag", new Class[]{String.class}, skinTag(skinName));
    }

    public static void markRemoving(Object entity) {
        ReflectionUtil.invokeIfExists(entity, "addScoreboardTag", new Class[]{String.class}, REMOVING_TAG);
    }

    public static String nameFromTags(Entity entity) {
        try {
            for (String tag : entity.getScoreboardTags()) {
                if (tag.startsWith(NAME_TAG_PREFIX)) {
                    return Names.sanitize(tag.substring(NAME_TAG_PREFIX.length()));
                }
            }
        } catch (Throwable ignored) {
        }
        return "FakePlayer";
    }

    public static String nameFromEntityOrTags(Entity entity) {
        if (entity instanceof Player) {
            try {
                return Names.sanitize(((Player) entity).getName());
            } catch (Throwable ignored) {
            }
        }
        return nameFromTags(entity);
    }

    /**
     * A clientless Rug ServerPlayer either carries the NMS tag or shows the fake
     * loopback:0 address our proxy connection reports.
     */
    public static boolean isLikelyFakeOnlinePlayer(Player player) {
        try {
            if (hasTag(player, NMS_TAG)) return true;
            String address = String.valueOf(player.getAddress());
            return address.contains("127.0.0.1") && address.endsWith(":0");
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isRugFakeEntity(Entity entity) {
        if (entity == null) return false;
        if (hasTag(entity, HITBOX_TAG) || hasTag(entity, VISUAL_TAG) || hasTag(entity, NMS_TAG)) return true;
        try {
            if (entity instanceof Player) {
                return isLikelyFakeOnlinePlayer((Player) entity);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static boolean isNmsFakeEntity(Entity entity) {
        if (entity == null) return false;
        if (hasTag(entity, NMS_TAG)) return true;
        return entity instanceof Player && isLikelyFakeOnlinePlayer((Player) entity);
    }

    /** Scans every world for Rug-tagged entities, optionally filtered by fake name. */
    public static List<Entity> findByTag(String mainTag, String rawName) {
        List<Entity> matches = new ArrayList<Entity>();
        String wantedNameTag = rawName == null ? null : nameTag(rawName);
        try {
            for (World world : Bukkit.getWorlds()) {
                for (Entity entity : world.getEntities()) {
                    Set<String> tags = tagsOf(entity);
                    if (tags.contains(mainTag) && (wantedNameTag == null || tags.contains(wantedNameTag))) {
                        matches.add(entity);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return matches;
    }

    public static int removeTagged(String mainTag, String rawName, boolean markRemoving) {
        List<Entity> entities = findByTag(mainTag, rawName);
        int removed = 0;
        for (Entity entity : entities) {
            if (markRemoving) {
                markRemoving(entity);
            }
            try {
                entity.remove();
            } catch (Throwable ignored) {
            }
            removed++;
        }
        return removed;
    }
}
