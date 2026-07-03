package com.dawsoncodes.rug.fakeplayer;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.nms.ReflectionUtil;
import com.dawsoncodes.rug.util.Items;
import com.dawsoncodes.rug.util.Names;
import com.dawsoncodes.rug.util.Scheduler;
import com.dawsoncodes.rug.util.Sounds;
import com.dawsoncodes.rug.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * The deterministic fake-player death path. Vanilla death is unreliable for
 * clientless ServerPlayers (they get stuck as corpses), so the lethal-damage
 * interceptor is the source of truth: totem check, one vanilla-style death
 * message, one round of drops, full removal, then one verified leave line.
 */
public final class FakePlayerLifecycle {

    private final Rug plugin;
    // Death is handled exactly once per fake-player UUID, even across the lethal
    // damage interceptor, a vanilla death fallback, and multiple cleanup passes.
    private final Set<UUID> deathHandled = new LinkedHashSet<UUID>();
    // Leave line broadcast at most once per fake name per life.
    private final Set<String> quitSent = new LinkedHashSet<String>();

    public FakePlayerLifecycle(Rug plugin) {
        this.plugin = plugin;
    }

    /** A fresh spawn under this name can die (and leave) again later. */
    public void clearGuards(String name) {
        deathHandled.remove(Names.fakeUuid(name));
        quitSent.remove(Names.key(name));
    }

    // ------------------------------------------------------------ lethal path

    /**
     * Runs at LOWEST priority on every damage event. For a lethal hit on a fake
     * player it consumes a totem if one is held, otherwise it cancels the broken
     * vanilla corpse-death and runs Rug's own death.
     */
    public void onLethalDamage(EntityDamageEvent event) {
        try {
            Entity victim = event.getEntity();
            if (!(victim instanceof Player) || !FakeTags.isNmsFakeEntity(victim)) return;
            Player fake = (Player) victim;
            if (FakeTags.hasTag(fake, FakeTags.REMOVING_TAG)) {
                // Already dying/removing: never let a stuck body take more damage.
                event.setCancelled(true);
                return;
            }
            double health;
            try {
                health = fake.getHealth();
            } catch (Throwable t) {
                return;
            }
            // getFinalDamage is post-armor/-resistance, so real armor genuinely
            // protects the fake here.
            if (event.getFinalDamage() < health) {
                return; // survivable hit; knockback handles it
            }
            // Lethal. Totem first, like vanilla.
            if (tryUseTotem(fake)) {
                event.setCancelled(true);
                return;
            }
            String name = FakeTags.nameFromEntityOrTags(fake);
            String message = deathMessageFor(name, fake, event);
            event.setCancelled(true);
            killFakeNow(fake, name, message);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Vanilla-like totem pop: main hand or off-hand only, consume exactly one,
     * keep the fake alive at low health with the usual effects.
     */
    public boolean tryUseTotem(Player fake) {
        try {
            PlayerInventory inv = fake.getInventory();
            ItemStack off = inv.getItemInOffHand();
            ItemStack main = inv.getItemInMainHand();
            boolean fromOff = !Items.isEmpty(off) && off.getType() == Material.TOTEM_OF_UNDYING;
            boolean fromMain = !fromOff && !Items.isEmpty(main) && main.getType() == Material.TOTEM_OF_UNDYING;
            if (!fromOff && !fromMain) return false;

            ItemStack totem = fromOff ? off : main;
            ItemStack rest = totem.getAmount() > 1 ? totem.clone() : null;
            if (rest != null) rest.setAmount(totem.getAmount() - 1);
            if (fromOff) inv.setItemInOffHand(rest);
            else inv.setItemInMainHand(rest);

            try {
                fake.setHealth(1.0d);
            } catch (Throwable ignored) {
            }
            try {
                fake.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 900, 1));
                fake.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 100, 1));
                fake.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 800, 0));
            } catch (Throwable ignored) {
            }
            playTotemEffects(fake);
            plugin.fakeInventory().refreshFakePlayerEquipment(fake);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void playTotemEffects(Player fake) {
        Location loc = fake.getLocation();
        World world = loc == null ? null : loc.getWorld();
        try {
            // Player#playEffect(EntityEffect.TOTEM_RESURRECT), reflectively so a
            // renamed constant can never break compilation.
            Class<?> effectClass = Class.forName("org.bukkit.EntityEffect");
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object effect = Enum.valueOf(effectClass.asSubclass(Enum.class), "TOTEM_RESURRECT");
            ReflectionUtil.invokeFlexible(fake, "playEffect", effect);
        } catch (Throwable ignored) {
        }
        if (world != null) {
            Sound sound = Sounds.resolve(new String[]{"ITEM_TOTEM_USE"});
            if (sound != null) {
                try {
                    world.playSound(loc, sound, SoundCategory.PLAYERS, 1.0f, 1.0f);
                } catch (Throwable ignored) {
                }
            }
            for (String particleName : new String[]{"TOTEM_OF_UNDYING", "TOTEM"}) {
                try {
                    Class<?> particleClass = Class.forName("org.bukkit.Particle");
                    @SuppressWarnings({"unchecked", "rawtypes"})
                    Object particle = Enum.valueOf(particleClass.asSubclass(Enum.class), particleName);
                    ReflectionUtil.invokeFlexible(world, "spawnParticle", particle,
                            loc.clone().add(0.0, 1.0, 0.0), Integer.valueOf(40),
                            Double.valueOf(0.4), Double.valueOf(0.6), Double.valueOf(0.4), Double.valueOf(0.3));
                    break;
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /**
     * Deterministic fake-player death used by the lethal-damage interceptor and
     * by /rug player kill. Runs exactly once per fake UUID.
     */
    public void killFakeNow(Player fake, String name, String deathMessage) {
        if (fake == null) return;
        UUID id = fake.getUniqueId();
        if (id == null) id = Names.fakeUuid(name);
        if (!deathHandled.add(id)) return; // already handled this death
        scheduleGuardClear(id);
        FakeTags.markRemoving(fake);
        broadcastDeathLine(deathMessage == null ? name + " died" : deathMessage);
        dropFakeInventory(fake);
        finishFakeDeath(name, fake);
    }

    /** Shared post-death finish: sound, full removal, registry update, leave line. */
    public void finishFakeDeath(String name, Entity entity) {
        FakeTags.markRemoving(entity);
        Sounds.playConfigured(plugin.rules().text("deathAlertSound", "wither"), 1.0f, 1.0f);
        FakePlayerHandle handle = plugin.registry().get(name);
        scheduleNmsRemoval(name, entity, handle);
        plugin.registry().untrack(name);
        if (plugin.rules().bool("sendQuitMessage", true)) {
            broadcastQuitWhenGone(name);
        }
    }

    /**
     * Drops the fake's storage, hotbar, armor, and off-hand like a normal
     * survival death: snapshot, clear, then drop — so repeated cleanup passes can
     * never duplicate anything. GUI placeholders are skipped as a last defense.
     */
    public void dropFakeInventory(Player fake) {
        try {
            if (plugin.rules().bool("keepInventory", false)) return;
            Location loc = fake.getLocation();
            World world = loc == null ? null : loc.getWorld();
            if (world == null) return;
            PlayerInventory inv;
            try {
                inv = fake.getInventory();
            } catch (Throwable t) {
                return;
            }
            if (inv == null) return;

            List<ItemStack> drops = new ArrayList<ItemStack>();
            ItemStack[] storage;
            try {
                storage = inv.getStorageContents();
            } catch (Throwable t) {
                storage = inv.getContents();
            }
            if (storage != null) {
                for (ItemStack item : storage) {
                    if (!Items.isEmpty(item) && !Items.isPlaceholder(item)) drops.add(item);
                }
            }
            ItemStack[] armor = null;
            try {
                armor = inv.getArmorContents();
            } catch (Throwable ignored) {
            }
            if (armor != null) {
                for (ItemStack item : armor) {
                    if (!Items.isEmpty(item) && !Items.isPlaceholder(item)) drops.add(item);
                }
            }
            ItemStack offhand = null;
            try {
                offhand = inv.getItemInOffHand();
            } catch (Throwable ignored) {
            }
            if (!Items.isEmpty(offhand) && !Items.isPlaceholder(offhand)) drops.add(offhand);

            // Clear first so the items only exist as ground drops (no duplication).
            try {
                inv.clear();
            } catch (Throwable ignored) {
            }
            try {
                inv.setArmorContents(null);
            } catch (Throwable ignored) {
            }
            try {
                inv.setItemInOffHand(null);
            } catch (Throwable ignored) {
            }

            for (ItemStack item : drops) {
                try {
                    world.dropItemNaturally(loc, item);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void scheduleGuardClear(final UUID id) {
        Scheduler.later(new Runnable() {
            @Override
            public void run() {
                deathHandled.remove(id);
            }
        }, 100L);
    }

    /** Cleanup passes: same tick, +1, +5, +20 — the fake leaves immediately. */
    public void scheduleNmsRemoval(final String name, final Entity entity, final FakePlayerHandle handle) {
        Runnable cleanup = new Runnable() {
            @Override
            public void run() {
                if (handle != null) {
                    plugin.fakes().removeNmsFake(handle, true);
                }
                plugin.fakes().purgeName(name, true);
                plugin.fakes().removeNmsEntities(name, true);
                com.dawsoncodes.rug.nms.NmsRemover.hardRemove(handle == null ? null : handle.nmsPlayer, entity);
            }
        };
        try {
            cleanup.run();
        } catch (Throwable ignored) {
        }
        Scheduler.later(cleanup, 1L);
        Scheduler.later(cleanup, 5L);
        Scheduler.later(cleanup, 20L);
    }

    // ------------------------------------------------------------- messages

    /** Builds the closest vanilla-style death message for the actual cause. */
    public String deathMessageFor(String name, Player fake, EntityDamageEvent event) {
        FakePlayerHandle handle = plugin.registry().get(name);
        if (handle != null && handle.fallDamagePending) {
            return handle.fallDistance > 5.0 ? name + " fell from a high place" : name + " hit the ground too hard";
        }
        if (event instanceof EntityDamageByEntityEvent) {
            Entity damager = ((EntityDamageByEntityEvent) event).getDamager();
            if (damager instanceof Player) {
                String killer = ((Player) damager).getName();
                String weapon = "";
                try {
                    weapon = ((Player) damager).getInventory().getItemInMainHand().getType().name();
                } catch (Throwable ignored) {
                }
                if (weapon.contains("MACE")) {
                    return name + " was smashed by " + killer;
                }
                return name + " was slain by " + killer;
            }
            if (damager != null) {
                String typeName = "";
                try {
                    typeName = damager.getType().name();
                } catch (Throwable ignored) {
                }
                if (typeName.contains("ARROW") || typeName.contains("TRIDENT")) {
                    String shooter = shooterName(damager);
                    return shooter == null ? name + " was shot" : name + " was shot by " + shooter;
                }
                String killer = killerDisplayName(damager);
                return killer == null ? name + " died" : name + " was slain by " + killer;
            }
        }
        String cause = "";
        try {
            cause = event.getCause().name();
        } catch (Throwable ignored) {
        }
        switch (cause) {
            case "FALL":
                double dist = handle != null && handle.fallDistance > 0.0 ? handle.fallDistance : safeFallDistance(fake);
                return dist > 5.0 ? name + " fell from a high place" : name + " hit the ground too hard";
            case "FIRE":
            case "FIRE_TICK":
                return name + " went up in flames";
            case "LAVA":
                return name + " tried to swim in lava";
            case "DROWNING":
                return name + " drowned";
            case "VOID":
                return name + " fell out of the world";
            case "BLOCK_EXPLOSION":
            case "ENTITY_EXPLOSION":
                return name + " was blown up";
            case "LIGHTNING":
                return name + " was struck by lightning";
            case "FREEZE":
                return name + " froze to death";
            case "WITHER":
                return name + " withered away";
            case "POISON":
            case "MAGIC":
                return name + " was killed by magic";
            case "SUFFOCATION":
                return name + " suffocated in a wall";
            case "STARVATION":
                return name + " starved to death";
            default:
                return name + " died";
        }
    }

    private double safeFallDistance(Player fake) {
        try {
            return ((Number) ReflectionUtil.invokeFlexible(fake, "getFallDistance")).doubleValue();
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    private String shooterName(Entity projectile) {
        try {
            Object shooter = ReflectionUtil.invokeFlexible(projectile, "getShooter");
            if (shooter instanceof Player) return ((Player) shooter).getName();
            if (shooter != null) return String.valueOf(ReflectionUtil.invokeFlexible(shooter, "getName"));
        } catch (Throwable ignored) {
        }
        return null;
    }

    private String killerDisplayName(Entity damager) {
        try {
            String custom = damager.getCustomName();
            if (custom != null && !custom.isEmpty()) return Text.stripColor(custom);
        } catch (Throwable ignored) {
        }
        try {
            String type = damager.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
            return type.isEmpty() ? null : type;
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** Broadcasts one plain, vanilla-white death line if broadcastDeaths is on. */
    public void broadcastDeathLine(String message) {
        if (!plugin.rules().bool("broadcastDeaths", true)) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendMessage(message);
        }
    }

    /** Visual-backend death: one death line then the quit line. */
    public void broadcastFakeDeath(String name, String killer) {
        broadcastDeathLine(killer == null || killer.isEmpty()
                ? name + " died"
                : name + " was slain by " + killer);
        if (plugin.rules().bool("sendQuitMessage", true)) {
            broadcastFakeQuit(name);
        }
    }

    public void broadcastFakeQuit(String name) {
        if (!quitSent.add(Names.key(name))) {
            return;
        }
        String leaveLine = Text.COLOR + "e" + name + " left the game";
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendMessage(leaveLine);
        }
    }

    /**
     * Broadcasts the leave line only after the fake is actually gone from the
     * player list — never while a stuck body remains. Retries briefly, then gives
     * up quietly (verbose log only).
     */
    public void broadcastQuitWhenGone(String name) {
        attemptQuit(name, 0);
    }

    private void attemptQuit(final String name, final int attempt) {
        Scheduler.later(new Runnable() {
            @Override
            public void run() {
                Player still = Names.findOnlineIgnoreCase(name);
                boolean stuck = still != null && FakeTags.isLikelyFakeOnlinePlayer(still);
                if (!stuck) {
                    broadcastFakeQuit(name);
                    return;
                }
                if (attempt < 3) {
                    attemptQuit(name, attempt + 1);
                } else if (plugin.rules().verbose()) {
                    plugin.getLogger().info("Skipped leave message for " + name + ": removal did not complete.");
                }
            }
        }, attempt == 0 ? 3L : 10L);
    }

    // ------------------------------------------------------------- fallbacks

    /**
     * Fallback for deaths Rug did not intercept (e.g. /kill or plugin damage that
     * bypassed the event). Drops once, then finishes the same removal/leave flow.
     * The vanilla event's own death message is left alone (no duplicate line).
     */
    public void onVanillaDeath(PlayerDeathEvent event) {
        Player entity = event.getEntity();
        if (entity == null || !FakeTags.isNmsFakeEntity(entity)) {
            return;
        }
        boolean keep = plugin.rules().bool("keepInventory", false);
        ReflectionUtil.invokeIfExists(event, "setDroppedExp", new Class[]{int.class}, 0);
        ReflectionUtil.invokeIfExists(event, "setKeepInventory", new Class[]{boolean.class}, keep);
        ReflectionUtil.invokeIfExists(event, "setKeepLevel", new Class[]{boolean.class}, false);

        UUID id = entity.getUniqueId();
        if (id != null && deathHandled.contains(id)) {
            // Already dropped via killFakeNow; don't double-drop.
            try {
                event.getDrops().clear();
            } catch (Throwable ignored) {
            }
        } else {
            if (id != null) {
                deathHandled.add(id);
                scheduleGuardClear(id);
            }
            if (keep) {
                try {
                    event.getDrops().clear();
                } catch (Throwable ignored) {
                }
            } else {
                // Re-drop manually so a clientless death still spawns items reliably.
                try {
                    List<ItemStack> snapshot = new ArrayList<ItemStack>(event.getDrops());
                    event.getDrops().clear();
                    Location loc = entity.getLocation();
                    World world = loc == null ? null : loc.getWorld();
                    if (world != null) {
                        for (ItemStack item : snapshot) {
                            if (!Items.isEmpty(item) && !Items.isPlaceholder(item)) {
                                try {
                                    world.dropItemNaturally(loc, item);
                                } catch (Throwable ignored) {
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        finishFakeDeath(FakeTags.nameFromEntityOrTags(entity), entity);
    }

    /** Visual-backend (hitbox/stand) death path. */
    public void onEntityDeath(EntityDeathEvent event) {
        Entity entity = event.getEntity();
        if (!FakeTags.isRugFakeEntity(entity)) {
            return;
        }
        if (FakeTags.hasTag(entity, FakeTags.REMOVING_TAG)) {
            return;
        }
        clearDeathDrops(event);
        String name = FakeTags.nameFromEntityOrTags(entity);
        boolean nmsFake = FakeTags.isNmsFakeEntity(entity);
        FakePlayerHandle dyingFake = plugin.registry().get(name);
        if (nmsFake) {
            scheduleNmsRemoval(name, entity, dyingFake);
            plugin.registry().untrack(name);
        } else {
            plugin.registry().untrack(name);
            plugin.fakes().removeEntities(name, true);
            String existingDeathMessage = readDeathMessage(event);
            if (existingDeathMessage == null || existingDeathMessage.trim().isEmpty()) {
                broadcastFakeDeath(name, killerName(entity));
            }
        }
        Sounds.playConfigured(plugin.rules().text("deathAlertSound", "wither"), 1.0f, 1.0f);
    }

    private void clearDeathDrops(EntityDeathEvent event) {
        try {
            event.getDrops().clear();
        } catch (Throwable ignored) {
        }
        ReflectionUtil.invokeIfExists(event, "setDroppedExp", new Class[]{int.class}, 0);
    }

    private String readDeathMessage(EntityDeathEvent event) {
        try {
            Object value = event.getClass().getMethod("getDeathMessage").invoke(event);
            return value == null ? null : String.valueOf(value);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String killerName(Entity entity) {
        try {
            Object killer = entity.getClass().getMethod("getKiller").invoke(entity);
            if (killer instanceof Player) {
                return ((Player) killer).getName();
            }
            if (killer != null) {
                Object name = killer.getClass().getMethod("getName").invoke(killer);
                return String.valueOf(name);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
