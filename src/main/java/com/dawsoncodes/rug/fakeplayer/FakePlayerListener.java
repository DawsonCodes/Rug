package com.dawsoncodes.rug.fakeplayer;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.util.Scheduler;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAttemptPickupItemEvent;

/** Routes Bukkit events into the fake-player lifecycle/physics/inventory pieces. */
public final class FakePlayerListener implements Listener {

    private final Rug plugin;

    public FakePlayerListener(Rug plugin) {
        this.plugin = plugin;
    }

    /** Lethal-damage interceptor: the source of truth for fake-player death. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onFakeLethalDamage(EntityDamageEvent event) {
        plugin.lifecycle().onLethalDamage(event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFakePlayerDamaged(EntityDamageByEntityEvent event) {
        plugin.physics().onFakePlayerDamaged(event);
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        plugin.lifecycle().onVanillaDeath(event);
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        plugin.lifecycle().onEntityDeath(event);
    }

    @EventHandler
    public void onEntityBurn(EntityCombustEvent event) {
        Entity entity = event.getEntity();
        if (FakeTags.hasTag(entity, FakeTags.HITBOX_TAG) || FakeTags.hasTag(entity, FakeTags.VISUAL_TAG)) {
            event.setCancelled(true);
            try {
                entity.setFireTicks(0);
            } catch (Throwable ignored) {
            }
        }
    }

    @EventHandler
    public void onEntityPickup(EntityPickupItemEvent event) {
        Entity entity = event.getEntity();
        if (entity instanceof Player && FakeTags.isNmsFakeEntity(entity)) {
            nudgePickup((Player) entity);
        }
    }

    @EventHandler
    public void onPlayerAttemptPickup(PlayerAttemptPickupItemEvent event) {
        try {
            Player player = event.getPlayer();
            if (player != null && FakeTags.isNmsFakeEntity(player)) {
                nudgePickup(player);
            }
        } catch (Throwable ignored) {
        }
    }

    private void nudgePickup(final Player fake) {
        Scheduler.later(new Runnable() {
            @Override
            public void run() {
                plugin.fakeInventory().manuallyPickupNearbyItems(fake);
                plugin.fakeInventory().refreshFakePlayerEquipment(fake);
            }
        }, 1L);
    }
}
