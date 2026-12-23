package com.dawsoncodes.rug.fakeplayer;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.rules.RuleManager;
import io.papermc.paper.event.entity.EntityKnockbackEvent;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.util.Vector;

/** Drives every fake once per tick and applies the punchKnockback rule. */
public final class FakePlayerPhysics {

    /** Vanilla's upward knockback limit; stronger punches slide further, not higher. */
    private static final double MAX_HOP = 0.4;
    private static final double RESYNC_DISTANCE_SQUARED = 0.0025;

    private final Rug plugin;

    public FakePlayerPhysics(Rug plugin) {
        this.plugin = plugin;
    }

    public void tick() {
        for (FakePlayerHandle handle : plugin.registry().handles()) {
            if (handle.isNms()) {
                tickPlayer(handle);
            } else {
                alignVisualToHitbox(handle);
            }
        }
    }

    private void tickPlayer(FakePlayerHandle handle) {
        try {
            if (plugin.nms().finishIfKicked(handle.player)) return;
            if (handle.player.isDead()) {
                plugin.fakes().disconnect(handle);
                return;
            }
            // Clears a death that another plugin cancelled.
            handle.dying = false;
            handle.killedByCommand = false;

            // Editor changes go in before the tick and pickups come out after
            // it, so the two can never overwrite each other.
            plugin.editor().sync(handle);
            if (handle.pendingVelocity != null) {
                handle.player.setVelocity(handle.pendingVelocity);
                handle.pendingVelocity = null;
            }
            plugin.nms().tick(handle.player);
            if (handle.isAlive()) plugin.editor().sync(handle);
        } catch (RuntimeException failure) {
            if (!handle.tickFailureLogged) {
                handle.tickFailureLogged = true;
                plugin.getLogger().log(java.util.logging.Level.WARNING, "Fake player " + handle.name + " failed to tick", failure);
            }
        }
    }

    /**
     * Scales the knockback of a hit and remembers the result. The server hands
     * knockback to the victim's client and then forgets it, so for a player
     * without a client Rug has to apply it on the next tick.
     */
    public void onKnockback(FakePlayerHandle handle, EntityKnockbackEvent event) {
        Vector knockback = event.getKnockback();
        if (isPunch(event.getCause())) {
            double scale = plugin.rules().number("punchKnockback") / RuleManager.VANILLA_KNOCKBACK;
            if (scale <= 0.0) {
                event.setCancelled(true);
                return;
            }
            double hop = knockback.getY();
            knockback.multiply(scale);
            knockback.setY(hop <= 0.0 ? hop : Math.min(hop * scale, Math.max(hop, MAX_HOP)));
            event.setKnockback(knockback);
        }
        handle.pendingVelocity = event.getEntity().getVelocity().add(knockback);
    }

    private static boolean isPunch(EntityKnockbackEvent.Cause cause) {
        return cause != EntityKnockbackEvent.Cause.EXPLOSION && cause != EntityKnockbackEvent.Cause.PUSH;
    }

    /** Keeps the visual backend's armor stand on its physical (hidden) hitbox. */
    private void alignVisualToHitbox(FakePlayerHandle handle) {
        Entity visual = handle.visual();
        Entity hitbox = handle.hitbox();
        if (visual == null || hitbox == null || hitbox.isDead()) return;
        Location target = hitbox.getLocation();
        if (visual.getWorld() != target.getWorld()
                || visual.getLocation().distanceSquared(target) > RESYNC_DISTANCE_SQUARED) {
            visual.teleport(target);
        }
    }
}
