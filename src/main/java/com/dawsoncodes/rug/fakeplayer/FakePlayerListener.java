package com.dawsoncodes.rug.fakeplayer;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.util.Scheduler;
import io.papermc.paper.event.entity.EntityKnockbackEvent;
import org.bukkit.entity.Entity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.EntitiesLoadEvent;

/** Routes Bukkit events into the fake-player lifecycle/physics pieces. */
public final class FakePlayerListener implements Listener {

    private final Rug plugin;

    public FakePlayerListener(Rug plugin) {
        this.plugin = plugin;
    }

    /** Pending editor clicks must land before damage can turn into drops. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        FakePlayerHandle handle = plugin.registry().get(event.getEntity());
        if (handle != null) plugin.editor().sync(handle);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onKnockback(EntityKnockbackEvent event) {
        FakePlayerHandle handle = plugin.registry().get(event.getEntity());
        if (handle != null) plugin.physics().onKnockback(handle, event);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerDeath(PlayerDeathEvent event) {
        FakePlayerHandle handle = plugin.registry().get(event.getEntity());
        if (handle != null) plugin.lifecycle().onDeath(handle, event);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuit(PlayerQuitEvent event) {
        FakePlayerHandle handle = plugin.registry().get(event.getPlayer());
        if (handle != null) plugin.lifecycle().onQuit(handle, event);
    }

    /** Bots still earn advancements, but nobody wants to read about it. */
    @EventHandler
    public void onAdvancement(PlayerAdvancementDoneEvent event) {
        if (FakeTags.isFakePlayer(event.getPlayer())) event.message(null);
    }

    /** A real player always wins their own name back from a bot. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        String name = event.getName();
        Scheduler.later(() -> {
            FakePlayerHandle handle = plugin.registry().get(name);
            if (handle != null && !plugin.rules().bool("allowDuplicateOnlineNames")) plugin.fakes().remove(handle, false);
        }, 1L);
    }

    // --------------------------------------------------------- visual backend

    @EventHandler(ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {
        if (event.getEntity().getScoreboardTags().contains(FakeTags.HITBOX_TAG)) plugin.lifecycle().onHitboxDeath(event);
    }

    @EventHandler
    public void onCombust(EntityCombustEvent event) {
        if (FakeTags.isVisualPart(event.getEntity()) && plugin.rules().bool("hitboxFireProof")) event.setCancelled(true);
    }

    /** The hidden hitbox must not turn into a drowned. */
    @EventHandler
    public void onTransform(EntityTransformEvent event) {
        if (FakeTags.isVisualPart(event.getEntity())) event.setCancelled(true);
    }

    /** The visual's head and clothes are not loot. */
    @EventHandler
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        if (FakeTags.isVisualPart(event.getRightClicked())) event.setCancelled(true);
    }

    /** Clears visual pieces left behind by a crash as soon as their chunk loads. */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            if (FakeTags.isVisualPart(entity) && !plugin.fakes().isTrackedPart(entity)) entity.remove();
        }
    }
}
