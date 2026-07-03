package com.dawsoncodes.rug.fakeplayer;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.nms.NmsMovement;
import com.dawsoncodes.rug.nms.NmsPackets;
import com.dawsoncodes.rug.nms.ReflectionUtil;
import com.dawsoncodes.rug.util.Scheduler;
import com.dawsoncodes.rug.util.Text;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.util.Vector;

/**
 * Server-side physics for clientless fakes: punch knockback (a fake player
 * never applies velocity itself) and a lightweight gravity simulation so fakes
 * fall, land, and take fall damage like players.
 */
public final class FakePlayerPhysics {

    private static final double GRAVITY = 0.08d;
    private static final double DRAG = 0.98d;
    private static final double TERMINAL = -3.5d;

    private final Rug plugin;

    public FakePlayerPhysics(Rug plugin) {
        this.plugin = plugin;
    }

    // -------------------------------------------------------------- knockback

    /** Non-lethal hit on a Rug fake: shove it away from the attacker, visibly. */
    public void onFakePlayerDamaged(EntityDamageByEntityEvent event) {
        try {
            Entity victim = event.getEntity();
            if (!FakeTags.isRugFakeEntity(victim)) return;
            Entity attacker = event.getDamager();
            if (attacker == null) return;
            // Lethal hits belong to the death path (which cancels the event at
            // LOWEST priority before this handler runs) — guard anyway.
            if (victim instanceof Player) {
                try {
                    if (((Player) victim).getHealth() <= event.getFinalDamage()) return;
                } catch (Throwable ignored) {
                }
            }
            if (FakeTags.hasTag(victim, FakeTags.REMOVING_TAG)) return;
            double kb = plugin.rules().dbl("punchKnockback", 0.55d);
            if (kb <= 0.0d) return;

            Location vLoc = victim.getLocation();
            Location aLoc = attacker.getLocation();
            // Horizontal direction from the attacker toward the fake player.
            Vector dir = vLoc.toVector().subtract(aLoc.toVector());
            dir.setY(0.0d);
            if (dir.lengthSquared() < 0.0001d) {
                Vector look = aLoc.getDirection();
                look.setY(0.0d);
                dir = look.lengthSquared() < 0.0001d ? new Vector(0.0d, 0.0d, 1.0d) : look;
            }
            dir.normalize().multiply(kb);

            if (victim instanceof Player && FakeTags.isNmsFakeEntity(victim)) {
                knockbackFakePlayer((Player) victim, dir, kb);
            } else if (FakeTags.hasTag(victim, FakeTags.HITBOX_TAG) || FakeTags.hasTag(victim, FakeTags.VISUAL_TAG)) {
                knockbackVisualFake(victim, dir);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Carpet-style knockback for a clientless player: set NMS delta movement,
     * then slide the real server-side position over several ticks with an
     * explicit position-sync packet each step so viewers actually see it move.
     * Bukkit velocity/teleport alone are ignored for fake connections.
     */
    private void knockbackFakePlayer(final Player victim, final Vector horizontal, double strength) {
        final Object nms = ReflectionUtil.invokeFirst(victim, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
        final Location before = victim.getLocation().clone();
        NmsMovement.setNmsDeltaMovement(nms, horizontal.getX(), 0.4d, horizontal.getZ());
        Vector velocity = horizontal.clone();
        velocity.setY(0.4d);
        try {
            victim.setVelocity(velocity);
        } catch (Throwable ignored) {
        }
        NmsPackets.broadcastMotion(victim, nms, velocity);

        // Give the slide a small hop, then decaying horizontal steps.
        FakePlayerHandle handle = plugin.registry().get(FakeTags.nameFromEntityOrTags(victim));
        if (handle != null) {
            handle.velocityY = 0.2d;
        }
        final double[] decay = {1.0d, 0.8d, 0.6d, 0.4d, 0.25d, 0.12d};
        for (int i = 0; i < decay.length; i++) {
            final double factor = decay[i];
            final boolean last = i == decay.length - 1;
            Scheduler.later(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (victim.isDead() || FakeTags.hasTag(victim, FakeTags.REMOVING_TAG)) return;
                        Location loc = victim.getLocation();
                        double dx = clampSlide(horizontal.getX() * factor);
                        double dz = clampSlide(horizontal.getZ() * factor);
                        Location moved = loc.clone().add(dx, 0.0d, dz);
                        // Never shove a fake inside a solid block.
                        if (isSolidAt(moved) && !isSolidAt(loc)) {
                            return;
                        }
                        NmsMovement.moveFakePlayerTo(victim, nms, moved);
                        if (last && plugin.rules().verbose()) {
                            plugin.getLogger().info("Knockback " + victim.getName() + ": "
                                    + fmt(before) + " -> " + fmt(victim.getLocation())
                                    + " (nms position + sync packet slide)");
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }, (long) (i + 1));
        }
    }

    /** Visual backend: shove the hitbox with normal velocity; the stand follows. */
    private void knockbackVisualFake(final Entity victim, final Vector horizontal) {
        final String name = FakeTags.nameFromEntityOrTags(victim);
        Vector velocity = horizontal.clone();
        velocity.setY(0.4d);
        try {
            victim.setVelocity(velocity);
        } catch (Throwable ignored) {
        }
        for (int i = 1; i <= 6; i++) {
            Scheduler.later(new Runnable() {
                @Override
                public void run() {
                    alignVisualToHitbox(name);
                }
            }, (long) i);
        }
    }

    private static double clampSlide(double value) {
        return Math.max(-1.5d, Math.min(1.5d, value));
    }

    private static String fmt(Location loc) {
        return (loc.getWorld() == null ? "?" : loc.getWorld().getName())
                + " " + String.format(java.util.Locale.ROOT, "%.2f,%.2f,%.2f", loc.getX(), loc.getY(), loc.getZ());
    }

    // ---------------------------------------------------------------- gravity

    /** Runs every tick: simulated gravity for living NMS fakes + visual follow. */
    public void tick() {
        if (plugin.registry().isEmpty()) return;
        for (FakePlayerHandle handle : plugin.registry().handles()) {
            try {
                if (handle == null) continue;
                if (handle.isNmsBackend() && handle.bukkitPlayer instanceof Player) {
                    gravityTick(handle, (Player) handle.bukkitPlayer);
                } else if (!handle.isNmsBackend()) {
                    alignVisualToHitbox(handle.name);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * Clientless ServerPlayers never run travel(), so vanilla gravity does not
     * apply. Simulate it: accumulate downward velocity, step down with a solid
     * check every quarter block (no tunneling), track fall distance, and hand
     * lethal landings to the Rug death path via a normal damage() call.
     */
    private void gravityTick(FakePlayerHandle handle, Player fake) {
        if (plugin.fakes().isFakeDeadOrRemoving(fake)) {
            handle.velocityY = 0.0;
            handle.fallDistance = 0.0;
            return;
        }
        Location loc = fake.getLocation();
        World world = loc == null ? null : loc.getWorld();
        if (world == null) return;

        // Void: no floor will ever come.
        if (loc.getY() < world.getMinHeight() - 32) {
            String name = FakeTags.nameFromEntityOrTags(fake);
            plugin.lifecycle().killFakeNow(fake, name, name + " fell out of the world");
            return;
        }

        boolean onGround = isStandingOnSolid(loc);
        if (onGround) {
            if (handle.fallDistance > 3.0d) {
                double damage = handle.fallDistance - 3.0d;
                handle.fallDamagePending = true;
                try {
                    // Normal damage pipeline: armor/feather falling reduce it and
                    // the lethal interceptor owns death + totems.
                    fake.damage(damage);
                } catch (Throwable ignored) {
                } finally {
                    handle.fallDamagePending = false;
                }
            }
            handle.velocityY = 0.0;
            handle.fallDistance = 0.0;
            return;
        }

        handle.velocityY = (handle.velocityY - GRAVITY) * DRAG;
        if (handle.velocityY < TERMINAL) handle.velocityY = TERMINAL;
        if (handle.velocityY >= 0.0) {
            // Small upward hop from knockback; just decay it, no collision above.
            return;
        }

        double startY = loc.getY();
        double targetY = startY + handle.velocityY;
        double newY = targetY;
        // Step down in quarter blocks so fast falls can't tunnel through floors.
        for (double y = startY; y >= targetY; y -= 0.25d) {
            Location probe = loc.clone();
            probe.setY(y - 0.05d);
            if (isSolidAt(probe)) {
                newY = Math.floor(y - 0.05d) + 1.0d;
                handle.velocityY = 0.0;
                break;
            }
        }
        if (newY >= startY) {
            return; // landed exactly where we are; ground check catches it next tick
        }
        handle.fallDistance += (startY - newY);
        Location moved = loc.clone();
        moved.setY(newY);
        NmsMovement.moveFakePlayerTo(fake, handle.nmsPlayer, moved);
    }

    private boolean isStandingOnSolid(Location loc) {
        Location below = loc.clone().add(0.0, -0.05, 0.0);
        return isSolidAt(below);
    }

    private boolean isSolidAt(Location loc) {
        try {
            World world = loc.getWorld();
            if (world == null) return false;
            return world.getBlockAt(loc.getBlockX(), (int) Math.floor(loc.getY()), loc.getBlockZ()).getType().isSolid();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Keeps the visual-backend armor stand glued to its falling zombie hitbox. */
    private void alignVisualToHitbox(String name) {
        try {
            Entity hitbox = null;
            for (Entity entity : FakeTags.findByTag(FakeTags.HITBOX_TAG, name)) {
                if (!entity.isDead()) {
                    hitbox = entity;
                    break;
                }
            }
            if (hitbox == null) return;
            Location target = hitbox.getLocation();
            for (Entity vis : FakeTags.findByTag(FakeTags.VISUAL_TAG, name)) {
                if (vis == hitbox || vis.isDead()) continue;
                try {
                    if (vis.getLocation().distanceSquared(target) > 0.16d) {
                        vis.teleport(target);
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
