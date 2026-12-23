package com.dawsoncodes.rug.fakeplayer;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.nms.NmsBackend;
import com.dawsoncodes.rug.skin.SkinLayers;
import com.dawsoncodes.rug.skin.SkinManager;
import com.dawsoncodes.rug.skin.SkinResult;
import com.dawsoncodes.rug.util.Names;
import com.dawsoncodes.rug.util.Sounds;
import com.dawsoncodes.rug.util.Text;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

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

    // ------------------------------------------------------------------ spawn

    /** Spawns a fake at the sender. A null skin name means "same as the bot name". */
    public void spawn(CommandSender sender, String rawName, String rawSkinName) {
        if (!(sender instanceof Player owner)) {
            sender.sendMessage(PREFIX + "Run this in-game so I can spawn it at your location.");
            return;
        }
        String name = Names.sanitize(rawName);
        if (Names.isTooLong(rawName)) {
            sender.sendMessage(PREFIX + C + "eName capped at 16 chars" + C + "7; using " + C + "e" + name + C + "7.");
        }

        // Same name already alive? Bring it over instead of making a duplicate.
        FakePlayerHandle existing = plugin.registry().get(name);
        if (existing != null && existing.isAlive()) {
            teleportToSender(sender, name, true);
            return;
        }
        if (existing != null) remove(existing, true);

        Player namesake = Names.findOnlineIgnoreCase(name);
        if (namesake != null && !plugin.rules().bool("allowDuplicateOnlineNames")) {
            name = uniqueBotName(namesake.getName());
            sender.sendMessage(PREFIX + C + "e" + namesake.getName() + C + "7 is a real online player; using " + C + "e" + name + C + "7 instead.");
        }

        String skinName = rawSkinName == null ? name : Names.sanitize(rawSkinName);
        plugin.registry().learnName(name);
        plugin.registry().learnName(skinName);
        SkinResult skin = plugin.skins().known(skinName);

        FakePlayerHandle handle = spawnBody(sender, owner.getLocation(), name, skinName, skin);
        if (handle == null) return;
        plugin.registry().track(handle);
        restoreKeptInventory(handle);

        String backendNote = handle.isNms() ? "" : " (visual backend)";
        String skinNote = skin != null && skin.hasTexture() ? " using skin " + C + "e" + skin.name + C + "7" : "";
        sender.sendMessage(PREFIX + "Spawned " + C + "e" + name + C + "7" + skinNote + backendNote + ".");
        plugin.verbose(sender, PREFIX + "Backend=" + handle.backend() + ", skinLayers=" + plugin.rules().text("skinLayers") + ".");

        // A skin that needs a web lookup arrives a moment after the bot does.
        if (skin == null || !skin.hasTexture()) applySkinWhenFound(sender, handle, skinName, rawSkinName != null);
    }

    private FakePlayerHandle spawnBody(CommandSender sender, Location at, String name, String skinName, SkinResult skin) {
        String backend = plugin.rules().text("playerBackend");
        if (!backend.equals("visual")) {
            try {
                if (plugin.nms() == null) throw new IllegalStateException("this server version is not supported");
                byte layers = SkinLayers.mask(plugin.rules().text("skinLayers"));
                Player player = plugin.nms().spawn(at, name,
                        skin != null && skin.hasTexture() ? skin.property() : null, layers);
                return FakePlayerHandle.nms(name, skinName, player);
            } catch (RuntimeException failure) {
                plugin.getLogger().log(Level.WARNING, "Could not spawn " + name + " as a real player", failure);
                if (backend.equals("nms")) {
                    sender.sendMessage(PREFIX + C + "cSpawn failed: " + Text.rootMessage(failure));
                    return null;
                }
            }
        }

        FakeTags.removeVisualParts(name);
        Entity visual = plugin.rules().bool("playerVisualEnabled") ? spawnVisual(at, name, skin) : null;
        Entity hitbox = plugin.rules().bool("hitboxEnabled") ? spawnHitbox(at, name) : null;
        if (visual == null && hitbox == null) {
            sender.sendMessage(PREFIX + C + "cNothing to spawn: playerVisualEnabled and hitboxEnabled are both off.");
            return null;
        }
        Sounds.playToAll(plugin.rules().text("summonAlertSound"));
        return FakePlayerHandle.visual(name, skinName, visual, hitbox);
    }

    private void restoreKeptInventory(FakePlayerHandle handle) {
        if (!handle.isNms()) return;
        ItemStack[] kept = plugin.registry().takeKeptInventory(handle.name);
        if (kept != null) handle.player.getInventory().setContents(kept);
    }

    private String uniqueBotName(String realName) {
        String candidate = Names.withSuffix(realName, "Bot");
        for (int i = 2; Names.findOnlineIgnoreCase(candidate) != null || plugin.registry().get(candidate) != null; i++) {
            candidate = Names.withSuffix(realName, "Bot" + i);
        }
        return candidate;
    }

    // ------------------------------------------------------------------- skin

    /** Changes the skin of a living bot in place: same spot, same items. */
    public void changeSkin(CommandSender sender, String rawName, String skinName) {
        FakePlayerHandle handle = requireAlive(sender, rawName);
        if (handle == null) return;
        plugin.registry().learnName(skinName);
        applySkinWhenFound(sender, handle, skinName, true);
    }

    private void applySkinWhenFound(CommandSender sender, FakePlayerHandle handle, String skinName, boolean announceFailure) {
        plugin.skins().lookup(skinName, skin -> {
            // The bot may have died, or been replaced, while the lookup ran.
            if (plugin.registry().get(handle.name) != handle || !handle.isAlive()) return;
            if (!skin.hasTexture()) {
                if (announceFailure) {
                    sender.sendMessage(PREFIX + C + "cNo skin found for " + C + "e" + skinName + C + "c (" + skin.error + ").");
                }
                return;
            }
            handle.skinName = skin.name;
            if (handle.isNms()) {
                NmsBackend.setTexture(handle.player, skin.property());
            } else if (handle.visual() instanceof ArmorStand stand) {
                stand.getEquipment().setHelmet(playerHead(skin));
            }
            if (announceFailure) {
                sender.sendMessage(PREFIX + C + "e" + handle.name + C + "7 now wears " + C + "e" + skin.name + C + "7's skin.");
            }
        });
    }

    /** Applies the skinLayers rule to every bot that is already out there. */
    public void refreshSkinLayers() {
        byte layers = SkinLayers.mask(plugin.rules().text("skinLayers"));
        for (FakePlayerHandle handle : plugin.registry().handles()) {
            if (handle.isNms()) plugin.nms().setSkinLayers(handle.player, layers);
        }
    }

    // --------------------------------------------------------------- teleport

    /** Teleports an existing fake player to the sender with a small woosh effect. */
    public void teleportToSender(CommandSender sender, String rawName, boolean announce) {
        if (!(sender instanceof Player owner)) {
            sender.sendMessage(PREFIX + "Run this in-game so I can move it to your location.");
            return;
        }
        FakePlayerHandle handle = requireAlive(sender, rawName);
        if (handle == null) return;
        Location from = handle.location();
        Location to = owner.getLocation();
        boolean moved = true;
        for (Entity entity : bodies(handle)) {
            entity.leaveVehicle();
            entity.setVelocity(new Vector());
            entity.setFallDistance(0f);
            moved &= entity.teleport(to);
        }
        handle.pendingVelocity = null;
        if (!moved) {
            sender.sendMessage(PREFIX + C + "cThe server or another plugin blocked that teleport.");
            return;
        }
        Sounds.playWoosh(from);
        Sounds.playWoosh(to);
        if (announce) sender.sendMessage(PREFIX + "Moved " + C + "e" + handle.name + C + "7 to you.");
    }

    private static List<Entity> bodies(FakePlayerHandle handle) {
        List<Entity> bodies = new ArrayList<>();
        if (handle.isNms()) {
            bodies.add(handle.player);
        } else {
            if (handle.visual() != null) bodies.add(handle.visual());
            if (handle.hitbox() != null) bodies.add(handle.hitbox());
        }
        return bodies;
    }

    // --------------------------------------------------------- kill / remove

    /** A normal vanilla death with the plain "<name> died" message. */
    public void kill(CommandSender sender, String rawName) {
        FakePlayerHandle handle = requireAlive(sender, rawName);
        if (handle == null) return;
        if (handle.isNms()) {
            plugin.editor().sync(handle);
            handle.killedByCommand = true;
            // Unlike damage, this can't be stopped by a totem or armor.
            handle.player.setHealth(0.0);
        } else {
            plugin.lifecycle().killVisual(handle, null);
        }
    }

    public void removeByName(CommandSender sender, String rawName) {
        String name = Names.sanitize(rawName);
        FakePlayerHandle handle = plugin.registry().get(name);
        if (handle != null) {
            remove(handle, false);
        } else if (FakeTags.removeVisualParts(name) == 0) {
            sendNotFound(sender, name);
            return;
        }
        sender.sendMessage(PREFIX + "Removed " + C + "e" + (handle == null ? name : handle.name) + C + "7.");
    }

    /** Takes a fake out of the world and the player list right now. */
    public void remove(FakePlayerHandle handle, boolean quiet) {
        handle.quiet = quiet;
        if (handle.isNms()) {
            disconnect(handle);
        } else {
            plugin.registry().untrack(handle);
            // By id as well: name tags can't be searched in unloaded chunks.
            bodies(handle).forEach(Entity::remove);
            FakeTags.removeVisualParts(handle.name);
            plugin.lifecycle().broadcastVisualQuit(handle);
        }
    }

    void disconnect(FakePlayerHandle handle) {
        try {
            plugin.nms().disconnect(handle.player);
        } finally {
            // Normally done by the quit event already.
            plugin.registry().untrack(handle);
        }
    }

    /** Removes every tracked fake without leave messages. Returns how many. */
    public int removeAllQuietly() {
        List<FakePlayerHandle> handles = plugin.registry().handles();
        for (FakePlayerHandle handle : handles) {
            try {
                remove(handle, true);
            } catch (RuntimeException failure) {
                plugin.getLogger().log(Level.WARNING, "Could not remove " + handle.name, failure);
            }
        }
        return handles.size();
    }

    public void removeAll(CommandSender sender) {
        int removed = removeAllQuietly();
        sender.sendMessage(PREFIX + "Removed " + C + "e" + removed + C + "7 fake player(s).");
    }

    /** Like removeAll, but also sweeps up anything Rug has lost track of. */
    public void purge(CommandSender sender) {
        int removed = removeAllQuietly();
        for (Player player : new ArrayList<>(Bukkit.getOnlinePlayers())) {
            if (FakeTags.isFakePlayer(player) && plugin.nms() != null) {
                plugin.nms().disconnect(player);
                removed++;
            }
        }
        int pieces = FakeTags.removeVisualParts(null);
        sender.sendMessage(PREFIX + "Purged " + C + "e" + removed + C + "7 fake player(s) and " + C + "e" + pieces + C + "7 leftover piece(s).");
    }

    // ----------------------------------------------------------------- lookup

    /** The living fake with that name, or null after telling the sender. */
    public FakePlayerHandle requireAlive(CommandSender sender, String rawName) {
        FakePlayerHandle handle = plugin.registry().get(rawName);
        if (handle != null && handle.isAlive()) return handle;
        if (handle != null && !handle.isNms()) {
            sender.sendMessage(PREFIX + C + "e" + handle.name + C + "c is in an unloaded chunk.");
        } else {
            sendNotFound(sender, Names.sanitize(rawName));
        }
        return null;
    }

    private static void sendNotFound(CommandSender sender, String name) {
        sender.sendMessage(PREFIX + C + "cNo fake player named " + C + "e" + name + C + "c.");
    }

    boolean isTrackedPart(Entity entity) {
        for (FakePlayerHandle handle : plugin.registry().handles()) {
            if (entity.getUniqueId().equals(handle.visualId) || entity.getUniqueId().equals(handle.hitboxId)) return true;
        }
        return false;
    }

    // ----------------------------------------------------------------- status

    public void showStatus(CommandSender sender, String rawName) {
        FakePlayerHandle handle = requireAlive(sender, rawName);
        if (handle == null) return;
        Location at = handle.location();
        sender.sendMessage(PREFIX + C + "e" + handle.name + C + "7 backend=" + C + "e" + handle.backend() + C + "7 skin=" + C + "e" + handle.skinName);
        sender.sendMessage(PREFIX + "At " + C + "e" + Text.describe(at) + (handle.isNms()
                ? C + "7, health " + C + "e" + Math.round(handle.player.getHealth()) + "/" + Math.round(handle.player.getAttribute(Attribute.MAX_HEALTH).getValue())
                + C + "7, food " + C + "e" + handle.player.getFoodLevel() + "/20"
                : ""));
    }

    public void refreshHand(CommandSender sender, String rawName) {
        FakePlayerHandle handle = requireAlive(sender, rawName);
        if (handle == null) return;
        if (!handle.isNms()) {
            sender.sendMessage(PREFIX + C + "cVisual-backend bots have no inventory.");
            return;
        }
        FakePlayerInventory.holdSomething(handle.player);
        FakePlayerInventory.resendEquipment(handle.player);
        sender.sendMessage(PREFIX + "Refreshed held item/equipment for " + C + "e" + handle.name + C + "7.");
    }

    /** Slow upkeep, a few times a second. */
    public void maintenanceTick() {
        for (FakePlayerHandle handle : plugin.registry().handles()) {
            if (handle.isNms() && handle.isAlive()) FakePlayerInventory.holdSomething(handle.player);
        }
    }

    // ---------------------------------------------------------------- visual

    private Entity spawnVisual(Location at, String name, SkinResult skin) {
        return at.getWorld().spawn(at, ArmorStand.class, stand -> {
            FakeTags.tag(stand, FakeTags.VISUAL_TAG, name);
            stand.customName(Component.text(name));
            stand.setCustomNameVisible(true);
            stand.setGravity(false);
            stand.setInvulnerable(true);
            stand.setSilent(true);
            stand.setArms(true);
            stand.setBasePlate(false);
            // A marker has no hitbox, so punches reach the hidden zombie behind it.
            stand.setMarker(plugin.rules().bool("hitboxEnabled"));
            stand.getEquipment().setHelmet(playerHead(skin));
            stand.getEquipment().setChestplate(clothing(Material.LEATHER_CHESTPLATE, Color.TEAL));
            stand.getEquipment().setLeggings(clothing(Material.LEATHER_LEGGINGS, Color.NAVY));
            stand.getEquipment().setBoots(clothing(Material.LEATHER_BOOTS, Color.GRAY));
        });
    }

    private Entity spawnHitbox(Location at, String name) {
        // No random data: a hidden baby, armed, or chicken-riding zombie looks odd.
        return at.getWorld().spawn(at, Zombie.class, false, zombie -> {
            FakeTags.tag(zombie, FakeTags.HITBOX_TAG, name);
            zombie.setBaby(false);
            // Unaware mobs keep their physics but never move or attack.
            zombie.setAware(false);
            zombie.setSilent(true);
            zombie.setRemoveWhenFarAway(false);
            zombie.setCanPickupItems(false);
            zombie.getEquipment().clear();
            zombie.setInvisible(plugin.rules().bool("hitboxInvisible"));
            zombie.setShouldBurnInDay(!plugin.rules().bool("hitboxFireProof"));
        });
    }

    private ItemStack playerHead(SkinResult skin) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (skin != null && skin.hasTexture() && plugin.rules().bool("playerHeadEnabled")) SkinManager.applyToHead(head, skin);
        return head;
    }

    private static ItemStack clothing(Material material, Color color) {
        ItemStack item = new ItemStack(material);
        item.editMeta(LeatherArmorMeta.class, meta -> meta.setColor(color));
        return item;
    }
}
