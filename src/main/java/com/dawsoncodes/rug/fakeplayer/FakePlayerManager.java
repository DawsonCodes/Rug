package com.dawsoncodes.rug.fakeplayer;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.nms.NmsMovement;
import com.dawsoncodes.rug.nms.NmsRemover;
import com.dawsoncodes.rug.nms.NmsSpawnResult;
import com.dawsoncodes.rug.nms.ReflectionUtil;
import com.dawsoncodes.rug.skin.SkinLayers;
import com.dawsoncodes.rug.skin.SkinResult;
import com.dawsoncodes.rug.util.Items;
import com.dawsoncodes.rug.util.Names;
import com.dawsoncodes.rug.util.Scheduler;
import com.dawsoncodes.rug.util.Sounds;
import com.dawsoncodes.rug.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.UUID;

/**
 * Spawn/remove/kill/teleport/status/purge for fake players, plus the visual
 * (armor stand + hidden hitbox) fallback backend.
 */
public final class FakePlayerManager {

    private static final char C = Text.COLOR;
    private static final String PREFIX = Text.PREFIX;

    private final Rug plugin;

    public FakePlayerManager(Rug plugin) {
        this.plugin = plugin;
    }

    private FakePlayerRegistry registry() {
        return plugin.registry();
    }

    // ------------------------------------------------------------------ spawn

    public boolean spawn(CommandSender sender, String rawName, String rawSkinName) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(PREFIX + "Run this in-game so I can spawn it at your location.");
            return true;
        }
        String requestedName = Names.sanitize(rawName);
        String name = requestedName;

        // Minecraft names cap at 16 chars. If we truncated, say so once, plainly.
        String cleanedRequest = rawName == null ? "" : rawName.replaceAll("[^A-Za-z0-9_]", "");
        if (cleanedRequest.length() > 16) {
            sender.sendMessage(PREFIX + C + "eName capped at 16 chars" + C + "7; spawned as " + C + "e" + name + C + "7.");
        }

        // Same-name fake already alive? Teleport it to the sender instead of
        // spawning a duplicate/numbered variant.
        Player existingLive = liveFakePlayer(name);
        if (existingLive != null && !isFakeDeadOrRemoving(existingLive)) {
            ensureTracked(name, existingLive);
            return teleportFakeToSender(sender, name, true);
        }
        if (existingLive != null) {
            // Dead/stuck body under this name: hard-remove it, then spawn fresh.
            purgeName(name, true);
            removeFake(sender, name, false, false, false);
            plugin.verbose(sender, PREFIX + "Removed a stuck fake named " + C + "e" + name + C + "7 before respawning.");
        }

        Player realNameConflict = findRealOnlineIgnoreCase(name);
        if (realNameConflict != null && !plugin.rules().bool("allowDuplicateOnlineNames", false)) {
            String oldName = name;
            name = uniqueBotName(realNameConflict.getName());
            sender.sendMessage(PREFIX + C + "e" + oldName + C + "7 is a real online player; spawned as " + C + "e" + name + C + "7 instead.");
            plugin.verbose(sender, PREFIX + "Set /rug rule allowDuplicateOnlineNames true to allow risky duplicate names.");
        }

        String requestedSkinName = Names.sanitize(rawSkinName == null ? name : rawSkinName);
        String skinName = plugin.skins().resolveSkinName(requestedSkinName);
        registry().learnName(name);
        registry().learnName(skinName);

        purgeName(name, true);
        removeFake(sender, name, false, false, false);
        // Fresh spawn under this name can die (and leave) again later.
        plugin.lifecycle().clearGuards(name);

        Location base = ((Player) sender).getLocation();

        // Resolve the skin once so the spawn line can honestly say whether a real
        // skin was found or the default skin is in use.
        SkinResult spawnSkin = plugin.skins().resolveProfile(skinName);
        String skinDesc = (spawnSkin != null && spawnSkin.hasTexture())
                ? "using skin " + C + "e" + spawnSkin.name + C + "7"
                : "using default skin";

        String backend = plugin.rules().text("playerBackend", "auto").toLowerCase(Locale.ROOT);
        if (!backend.equals("visual")) {
            byte layerMask = SkinLayers.mask(plugin.rules().text("skinLayers", "all"));
            NmsSpawnResult nms = plugin.spawner().trySpawn(base, name, skinName, spawnSkin, layerMask);
            if (nms.success) {
                FakePlayerHandle handle = new FakePlayerHandle(name, skinName, ReflectionUtil.uuidOf(nms.bukkitPlayer), null,
                        System.currentTimeMillis(), "nms", nms.bukkitPlayer, nms.nmsPlayer);
                registry().track(handle);
                plugin.fakeInventory().syncFakeEquipment(handle);
                // One concise line by default; details live behind verboseMessages.
                sender.sendMessage(PREFIX + "Spawned " + C + "e" + name + C + "7 " + skinDesc + C + "7.");
                plugin.verbose(sender, PREFIX + "Backend=nms (" + nms.bukkitClass + "), skinLayers="
                        + plugin.rules().text("skinLayers", "all") + ". Use /rug player " + name + " status for details.");
                return true;
            }
            if (backend.equals("nms")) {
                sender.sendMessage(PREFIX + C + "cNMS spawn failed: " + Text.safeText(nms.message));
                plugin.verbose(sender, PREFIX + C + "7Set /rug rule playerBackend auto or visual to use fallback mode.");
                return true;
            }
            plugin.verbose(sender, PREFIX + C + "eNMS backend failed, using visual fallback: " + Text.safeText(nms.message));
        }

        Object visual = null;
        Object hitbox = null;
        if (plugin.rules().bool("playerVisualEnabled", true)) {
            visual = spawnPlayerVisual(base, name, skinName, spawnSkin);
        }
        if (plugin.rules().bool("hitboxEnabled", true)) {
            hitbox = spawnHitbox(base, name, skinName);
        }

        registry().track(new FakePlayerHandle(name, skinName, ReflectionUtil.uuidOf(visual), ReflectionUtil.uuidOf(hitbox),
                System.currentTimeMillis(), "visual", null, null));
        Sounds.playConfigured(plugin.rules().text("summonAlertSound", "none"), 1.0f, 1.0f);
        sender.sendMessage(PREFIX + "Spawned " + C + "e" + name + C + "7 " + skinDesc + C + "7 (visual backend).");
        return true;
    }

    /** Re-tracks a live but untracked fake so teleport/kill/status keep working. */
    private void ensureTracked(String name, Player live) {
        if (registry().get(name) != null) return;
        Object nms = ReflectionUtil.invokeFirst(live, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
        registry().track(new FakePlayerHandle(Names.sanitize(name), Names.sanitize(name), null, null,
                System.currentTimeMillis(), "nms", live, nms));
    }

    // --------------------------------------------------------------- teleport

    /** Teleports an existing fake player to the sender with a small woosh effect. */
    public boolean teleportFakeToSender(CommandSender sender, String rawName, boolean announce) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(PREFIX + "Run this in-game so I can move it to your location.");
            return true;
        }
        Player to = (Player) sender;
        String name = Names.sanitize(rawName);
        Location dest = to.getLocation().clone();

        Player fake = liveFakePlayer(name);
        if (fake != null && !isFakeDeadOrRemoving(fake)) {
            Location old = fake.getLocation();
            FakePlayerHandle handle = registry().get(name);
            Object nms = handle != null ? handle.nmsPlayer
                    : ReflectionUtil.invokeFirst(fake, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
            Sounds.playWoosh(old);
            NmsMovement.moveFakePlayerTo(fake, nms, dest);
            Sounds.playWoosh(dest);
            if (handle != null) {
                handle.velocityY = 0.0;
                handle.fallDistance = 0.0;
            }
            plugin.fakeInventory().refreshFakePlayerEquipment(fake);
            if (announce) {
                sender.sendMessage(PREFIX + "Moved " + C + "e" + name + C + "7 to you.");
            }
            return true;
        }

        // Visual backend: move the stand + hitbox instead.
        boolean movedAny = false;
        for (Entity entity : FakeTags.findByTag(FakeTags.VISUAL_TAG, name)) {
            try {
                Sounds.playWoosh(entity.getLocation());
                entity.teleport(dest);
                movedAny = true;
            } catch (Throwable ignored) {
            }
        }
        for (Entity entity : FakeTags.findByTag(FakeTags.HITBOX_TAG, name)) {
            try {
                entity.teleport(dest);
                movedAny = true;
            } catch (Throwable ignored) {
            }
        }
        if (movedAny) {
            Sounds.playWoosh(dest);
            if (announce) {
                sender.sendMessage(PREFIX + "Moved " + C + "e" + name + C + "7 to you.");
            }
        } else if (announce) {
            sender.sendMessage(PREFIX + C + "cNo fake player named " + C + "e" + name + C + "c to teleport.");
        }
        return true;
    }

    // --------------------------------------------------------- remove / purge

    public void killFake(CommandSender sender, String rawName) {
        String name = Names.sanitize(rawName);
        FakePlayerHandle fake = registry().get(name);
        if (fake != null && fake.isNmsBackend() && fake.bukkitPlayer instanceof Player) {
            // Deterministic death: one basic "<name> died" message, drop inventory,
            // then full removal so the fake actually leaves the server.
            plugin.lifecycle().killFakeNow((Player) fake.bukkitPlayer, name, name + " died");
            plugin.verbose(sender, PREFIX + "Killed " + C + "e" + name + C + "7; dropped items and left.");
            return;
        }
        removeFake(sender, name, true, true, false);
    }

    public void removeFake(CommandSender sender, String rawName, boolean tell, boolean deathSound, boolean quitLine) {
        String name = Names.sanitize(rawName);
        FakePlayerHandle fake = registry().get(name);
        boolean wasLive = false;
        if (fake != null && fake.isNmsBackend()) {
            wasLive = fake.bukkitPlayer instanceof Player && !isFakeDeadOrRemoving((Player) fake.bukkitPlayer);
            removeNmsFake(fake, true);
        }
        int removed = removeEntities(name, true);
        registry().untrack(name);
        if (deathSound) {
            plugin.lifecycle().broadcastFakeDeath(name, sender instanceof Player ? ((Player) sender).getName() : null);
            Sounds.playConfigured(plugin.rules().text("deathAlertSound", "wither"), 1.0f, 1.0f);
        }
        if (quitLine && wasLive) {
            plugin.lifecycle().broadcastQuitWhenGone(name);
        }
        if (tell) {
            sender.sendMessage(PREFIX + "Removed " + C + "e" + name + C + "7. Pieces removed=" + C + "e" + removed + C + "7.");
        }
    }

    public boolean removeAll(CommandSender sender) {
        int trackedRemoved = 0;
        for (String name : new LinkedHashSet<String>(registry().names())) {
            removeFake(sender, name, false, false, false);
            trackedRemoved++;
        }
        registry().clear();
        int visuals = FakeTags.removeTagged(FakeTags.VISUAL_TAG, null, true);
        int hitboxes = FakeTags.removeTagged(FakeTags.HITBOX_TAG, null, true);
        int fakeOnline = purgeAllFakeOnlinePlayers(true) + removeNmsEntities(null, true);
        sender.sendMessage(PREFIX + "Removed " + C + "e" + trackedRemoved + C + "7 tracked fake player(s). Swept loose entities: visual="
                + C + "e" + visuals + C + "7 hitbox=" + C + "e" + hitboxes + C + "7 fakeOnline=" + C + "e" + fakeOnline + C + "7.");
        return true;
    }

    public boolean purgeFakePlayers(CommandSender sender) {
        int fakeOnline = purgeAllFakeOnlinePlayers(true) + removeNmsEntities(null, true);
        int visuals = FakeTags.removeTagged(FakeTags.VISUAL_TAG, null, true);
        int hitboxes = FakeTags.removeTagged(FakeTags.HITBOX_TAG, null, true);
        registry().clear();
        sender.sendMessage(PREFIX + "Purged stuck Rug test players. fakeOnline=" + C + "e" + fakeOnline + C + "7 visual="
                + C + "e" + visuals + C + "7 hitbox=" + C + "e" + hitboxes + C + "7.");
        return true;
    }

    public int removeEntities(String rawName, boolean markRemoving) {
        String name = Names.sanitize(rawName);
        return FakeTags.removeTagged(FakeTags.HITBOX_TAG, name, markRemoving)
                + FakeTags.removeTagged(FakeTags.VISUAL_TAG, name, markRemoving)
                + removeNmsEntities(name, markRemoving);
    }

    public int removeNmsFake(FakePlayerHandle fake, boolean markRemoving) {
        int removed = 0;
        final Object nms = fake == null ? null : fake.nmsPlayer;
        final Object bukkit = fake == null ? null : fake.bukkitPlayer;
        if (bukkit instanceof Entity) {
            if (markRemoving) FakeTags.markRemoving(bukkit);
            removed++;
        }
        NmsRemover.hardRemove(nms, bukkit);
        Scheduler.later(new Runnable() {
            @Override
            public void run() {
                NmsRemover.hardRemove(nms, bukkit);
            }
        }, 1L);
        Scheduler.later(new Runnable() {
            @Override
            public void run() {
                NmsRemover.hardRemove(nms, bukkit);
            }
        }, 10L);
        return removed;
    }

    public int removeNmsEntities(String rawName, boolean markRemoving) {
        int removed = 0;
        for (Entity entity : FakeTags.findByTag(FakeTags.NMS_TAG, rawName)) {
            try {
                if (markRemoving) FakeTags.markRemoving(entity);
                Object handle = null;
                if (entity instanceof Player) {
                    handle = ReflectionUtil.invokeFirst(entity, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
                    NmsRemover.disconnectBukkitPlayer((Player) entity);
                }
                NmsRemover.hardRemove(handle, entity);
                try {
                    entity.remove();
                } catch (Throwable ignored) {
                }
                removed++;
            } catch (Throwable ignored) {
            }
        }
        return removed;
    }

    public int purgeAllFakeOnlinePlayers(boolean markRemoving) {
        int removed = 0;
        for (Player player : new ArrayList<Player>(Bukkit.getOnlinePlayers())) {
            if (FakeTags.isLikelyFakeOnlinePlayer(player)) {
                if (markRemoving) FakeTags.markRemoving(player);
                Object handle = ReflectionUtil.invokeFirst(player, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
                NmsRemover.hardRemove(handle, player);
                removed++;
            }
        }
        return removed;
    }

    public int purgeName(String rawName, boolean markRemoving) {
        String name = Names.sanitize(rawName);
        int removed = 0;
        for (Player player : new ArrayList<Player>(Bukkit.getOnlinePlayers())) {
            if (player.getName().equalsIgnoreCase(name) && FakeTags.isLikelyFakeOnlinePlayer(player)) {
                if (markRemoving) FakeTags.markRemoving(player);
                Object handle = ReflectionUtil.invokeFirst(player, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
                NmsRemover.hardRemove(handle, player);
                removed++;
            }
        }
        return removed;
    }

    public int countFakeOnlinePlayers() {
        int count = 0;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (FakeTags.isLikelyFakeOnlinePlayer(player)) count++;
        }
        return count;
    }

    // ----------------------------------------------------------------- lookup

    public Player liveFakePlayer(String name) {
        FakePlayerHandle fake = registry().get(name);
        if (fake != null && fake.bukkitPlayer instanceof Player) {
            Player player = (Player) fake.bukkitPlayer;
            try {
                if (player.isOnline() || player.isValid()) return player;
            } catch (Throwable ignored) {
                return player;
            }
            return player;
        }
        Player online = Names.findOnlineIgnoreCase(name);
        if (online != null && FakeTags.isLikelyFakeOnlinePlayer(online)) {
            return online;
        }
        return null;
    }

    public boolean isFakeDeadOrRemoving(Player target) {
        try {
            Object dead = ReflectionUtil.invokeFlexible(target, "isDead");
            if (Boolean.TRUE.equals(dead)) return true;
        } catch (Throwable ignored) {
        }
        return FakeTags.hasTag(target, FakeTags.REMOVING_TAG);
    }

    public Player findRealOnlineIgnoreCase(String rawName) {
        Player player = Names.findOnlineIgnoreCase(rawName);
        if (player == null) return null;
        return FakeTags.isLikelyFakeOnlinePlayer(player) ? null : player;
    }

    public String uniqueBotName(String realName) {
        String clean = Names.sanitize(realName);
        String base = clean;
        if (base.length() > 13) base = base.substring(0, 13);
        String candidate = Names.sanitize(base + "Bot");
        int i = 2;
        while (Names.findOnlineIgnoreCase(candidate) != null || registry().get(candidate) != null) {
            String suffix = "B" + i;
            int maxBase = Math.max(1, 16 - suffix.length());
            candidate = Names.sanitize(clean.substring(0, Math.min(clean.length(), maxBase)) + suffix);
            i++;
        }
        return candidate;
    }

    // ----------------------------------------------------------------- status

    public void showStatus(CommandSender sender, String rawName) {
        String name = Names.sanitize(rawName);
        FakePlayerHandle fake = registry().get(name);
        int looseVisuals = FakeTags.findByTag(FakeTags.VISUAL_TAG, name).size();
        int looseHitboxes = FakeTags.findByTag(FakeTags.HITBOX_TAG, name).size();
        if (fake == null) {
            sender.sendMessage(PREFIX + C + "e" + name + C + "7 is not tracked this session. Loose pieces: visual=" + looseVisuals + " hitbox=" + looseHitboxes);
            return;
        }
        sender.sendMessage(PREFIX + C + "e" + fake.name + C + "7 skin=" + C + "e" + fake.skinName + C + "7 backend=" + C + "e" + fake.backend
                + C + "7 visual=" + Text.shortId(fake.visualId) + " hitbox=" + Text.shortId(fake.hitboxId));
        sender.sendMessage(PREFIX + "Loose pieces: visual=" + C + "e" + looseVisuals + C + "7 hitbox=" + C + "e" + looseHitboxes);
    }

    public boolean refreshFakeHand(CommandSender sender, String rawName) {
        String name = Names.sanitize(rawName);
        FakePlayerHandle fake = registry().get(name);
        if (fake == null || !(fake.bukkitPlayer instanceof Player)) {
            Player online = Names.findOnlineIgnoreCase(name);
            if (online != null && FakeTags.isLikelyFakeOnlinePlayer(online)) {
                plugin.fakeInventory().refreshFakePlayerEquipment(online);
                sender.sendMessage(PREFIX + "Refreshed held item/equipment for " + C + "e" + online.getName() + C + "7.");
                return true;
            }
            sender.sendMessage(PREFIX + C + "cCould not find tracked fake player " + name + ".");
            return true;
        }
        plugin.fakeInventory().syncFakeEquipment(fake);
        sender.sendMessage(PREFIX + "Refreshed held item/equipment for " + C + "e" + fake.name + C + "7.");
        return true;
    }

    // ----------------------------------------------------------- maintenance

    /** Periodic (every few ticks) upkeep for living NMS fakes: pickup + equipment. */
    public void maintenanceTick() {
        if (registry().isEmpty()) {
            return;
        }
        for (FakePlayerHandle handle : registry().handles()) {
            if (handle == null || !handle.isNmsBackend() || !(handle.bukkitPlayer instanceof Player)) {
                continue;
            }
            Player player = (Player) handle.bukkitPlayer;
            try {
                if (isFakeDeadOrRemoving(player)) {
                    continue;
                }
                plugin.fakeInventory().tick(handle);
            } catch (Throwable ignored) {
            }
        }
    }

    // ---------------------------------------------------------------- visual

    public Object spawnPlayerVisual(Location base, String name, String skinName, SkinResult skin) {
        Location loc = base.clone();
        Object stand = spawnEntity(loc, "ARMOR_STAND");
        FakeTags.tagEntity(stand, FakeTags.VISUAL_TAG, name, skinName);
        ReflectionUtil.invokeIfExists(stand, "setCustomName", new Class[]{String.class}, name);
        ReflectionUtil.invokeIfExists(stand, "setCustomNameVisible", new Class[]{boolean.class}, true);
        ReflectionUtil.invokeIfExists(stand, "setGravity", new Class[]{boolean.class}, false);
        ReflectionUtil.invokeIfExists(stand, "setInvulnerable", new Class[]{boolean.class}, true);
        ReflectionUtil.invokeIfExists(stand, "setSilent", new Class[]{boolean.class}, true);
        ReflectionUtil.invokeIfExists(stand, "setPersistent", new Class[]{boolean.class}, true);
        ReflectionUtil.invokeIfExists(stand, "setVisible", new Class[]{boolean.class}, true);
        ReflectionUtil.invokeIfExists(stand, "setArms", new Class[]{boolean.class}, true);
        ReflectionUtil.invokeIfExists(stand, "setBasePlate", new Class[]{boolean.class}, false);
        ReflectionUtil.invokeIfExists(stand, "setSmall", new Class[]{boolean.class}, false);
        ReflectionUtil.invokeIfExists(stand, "setCollidable", new Class[]{boolean.class}, false);
        equipPlayerLook(stand, skinName, skin);
        return stand;
    }

    public Object spawnHitbox(Location base, String name, String skinName) {
        Location loc = base.clone();
        Object zombie = spawnEntity(loc, "ZOMBIE");
        FakeTags.tagEntity(zombie, FakeTags.HITBOX_TAG, name, skinName);
        ReflectionUtil.invokeIfExists(zombie, "setCustomName", new Class[]{String.class}, name);
        ReflectionUtil.invokeIfExists(zombie, "setCustomNameVisible", new Class[]{boolean.class}, false);
        ReflectionUtil.invokeIfExists(zombie, "setAI", new Class[]{boolean.class}, false);
        ReflectionUtil.invokeIfExists(zombie, "setAware", new Class[]{boolean.class}, false);
        ReflectionUtil.invokeIfExists(zombie, "setSilent", new Class[]{boolean.class}, true);
        ReflectionUtil.invokeIfExists(zombie, "setPersistent", new Class[]{boolean.class}, true);
        ReflectionUtil.invokeIfExists(zombie, "setInvulnerable", new Class[]{boolean.class}, false);
        ReflectionUtil.invokeIfExists(zombie, "setRemoveWhenFarAway", new Class[]{boolean.class}, false);
        ReflectionUtil.invokeIfExists(zombie, "setAdult", new Class[]{}, new Object[]{});
        if (plugin.rules().bool("hitboxInvisible", true)) {
            ReflectionUtil.invokeIfExists(zombie, "setInvisible", new Class[]{boolean.class}, true);
        }
        if (plugin.rules().bool("hitboxFireProof", true)) {
            ReflectionUtil.invokeIfExists(zombie, "setFireTicks", new Class[]{int.class}, 0);
        }
        return zombie;
    }

    public boolean resyncHitbox(CommandSender sender, String rawName) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(PREFIX + "Run this in-game so I can rebuild the hitbox at your location.");
            return true;
        }
        String name = Names.sanitize(rawName);
        FakePlayerHandle old = registry().get(name);
        String skinName = old == null ? name : old.skinName;
        FakeTags.removeTagged(FakeTags.HITBOX_TAG, name, true);
        Object hitbox = null;
        if (plugin.rules().bool("hitboxEnabled", true)) {
            hitbox = spawnHitbox(((Player) sender).getLocation(), name, skinName);
        }
        UUID visualId = old == null ? null : old.visualId;
        registry().track(new FakePlayerHandle(name, skinName, visualId, ReflectionUtil.uuidOf(hitbox),
                System.currentTimeMillis(), "visual", null, null));
        sender.sendMessage(PREFIX + "Rebuilt hitbox for " + C + "e" + name + C + "7.");
        return true;
    }

    private Object spawnEntity(Location loc, String entityTypeName) {
        try {
            Object world = ReflectionUtil.invokeRequired(loc, "getWorld", new Class[]{}, new Object[]{});
            Class<?> entityTypeClass = Class.forName("org.bukkit.entity.EntityType");
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object type = Enum.valueOf(entityTypeClass.asSubclass(Enum.class), entityTypeName);
            return ReflectionUtil.invokeRequired(world, "spawnEntity", new Class[]{Location.class, entityTypeClass}, loc, type);
        } catch (Throwable throwable) {
            throw new IllegalStateException("Could not spawn " + entityTypeName + ": " + Text.rootMessage(throwable), throwable);
        }
    }

    private void equipPlayerLook(Object entity, String skinName, SkinResult skin) {
        try {
            Object equipment = ReflectionUtil.invokeRequired(entity, "getEquipment", new Class[]{}, new Object[]{});
            Object head = makePlayerHead(skinName, skin);
            if (head != null) {
                ReflectionUtil.invokeIfExists(equipment, "setHelmet", new Class[]{Class.forName("org.bukkit.inventory.ItemStack")}, head);
            }
            setEquipment(equipment, "setChestplate", "LEATHER_CHESTPLATE");
            setEquipment(equipment, "setLeggings", "LEATHER_LEGGINGS");
            setEquipment(equipment, "setBoots", "LEATHER_BOOTS");
        } catch (Throwable ignored) {
        }
    }

    private void setEquipment(Object equipment, String method, String materialName) {
        try {
            Object item = Items.makeItem(materialName);
            if (item != null) {
                ReflectionUtil.invokeIfExists(equipment, method, new Class[]{Class.forName("org.bukkit.inventory.ItemStack")}, item);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Builds the visual-backend helmet head: the resolved texture first (so the
     * dummy wears the requested face, not the default one), then an owner-based
     * head, then a plain head — never any warning spam.
     */
    private Object makePlayerHead(String skinName, SkinResult skin) {
        Object item = Items.makeItem("PLAYER_HEAD");
        if (item == null || !plugin.rules().bool("playerHeadEnabled", true)) {
            return item;
        }
        if (skin != null && skin.hasTexture() && item instanceof org.bukkit.inventory.ItemStack
                && plugin.skins().applyHeadTexture((org.bukkit.inventory.ItemStack) item, skinName, skin)) {
            return item;
        }
        try {
            Object meta = ReflectionUtil.invokeRequired(item, "getItemMeta", new Class[]{}, new Object[]{});
            Object offlinePlayer = ReflectionUtil.invokeStaticRequired(Bukkit.class, "getOfflinePlayer", new Class[]{String.class}, skinName);
            ReflectionUtil.invokeIfExists(meta, "setOwningPlayer", new Class[]{Class.forName("org.bukkit.OfflinePlayer")}, offlinePlayer);
            ReflectionUtil.invokeIfExists(item, "setItemMeta", new Class[]{Class.forName("org.bukkit.inventory.meta.ItemMeta")}, meta);
        } catch (Throwable ignored) {
        }
        return item;
    }
}
