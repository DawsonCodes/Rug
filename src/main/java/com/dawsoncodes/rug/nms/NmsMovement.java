package com.dawsoncodes.rug.nms;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * Server-side movement for clientless fake players. Bukkit's Player#teleport
 * routes through the (no-op) connection and can silently do nothing, so Rug
 * always sets the NMS position directly across every known method name, then
 * force-broadcasts the new position to viewers.
 */
public final class NmsMovement {

    private NmsMovement() {
    }

    /** Sets the NMS position/rotation with every known method-name generation. */
    public static void moveNmsPlayer(Object nmsPlayer, Location loc) {
        double x = loc.getX(), y = loc.getY(), z = loc.getZ();
        float yaw = loc.getYaw(), pitch = loc.getPitch();
        Class<?>[] posRot = new Class[]{double.class, double.class, double.class, float.class, float.class};
        // 1.21.2+ renamed moveTo/absMoveTo to snapTo/absSnapTo; try all generations.
        ReflectionUtil.invokeIfExists(nmsPlayer, "snapTo", posRot, x, y, z, yaw, pitch);
        ReflectionUtil.invokeIfExists(nmsPlayer, "absSnapTo", posRot, x, y, z, yaw, pitch);
        ReflectionUtil.invokeIfExists(nmsPlayer, "moveTo", posRot, x, y, z, yaw, pitch);
        ReflectionUtil.invokeIfExists(nmsPlayer, "absMoveTo", posRot, x, y, z, yaw, pitch);
        ReflectionUtil.invokeIfExists(nmsPlayer, "teleportTo", new Class[]{double.class, double.class, double.class}, x, y, z);
        ReflectionUtil.invokeIfExists(nmsPlayer, "setPos", new Class[]{double.class, double.class, double.class}, x, y, z);
        ReflectionUtil.invokeIfExists(nmsPlayer, "setPosRaw", new Class[]{double.class, double.class, double.class}, x, y, z);
        applyRotationFields(nmsPlayer, yaw, pitch);
        Object bukkit = ReflectionUtil.invokeFirst(nmsPlayer, new String[]{"getBukkitEntity"}, new Class[]{}, new Object[]{});
        if (bukkit instanceof Entity) {
            try {
                ((Entity) bukkit).teleport(loc);
            } catch (Throwable ignored) {
            }
        }
    }

    public static void applyRotationFields(Object nmsPlayer, float yaw, float pitch) {
        ReflectionUtil.invokeIfExists(nmsPlayer, "setYRot", new Class[]{float.class}, yaw);
        ReflectionUtil.invokeIfExists(nmsPlayer, "setXRot", new Class[]{float.class}, pitch);
        ReflectionUtil.invokeIfExists(nmsPlayer, "setRot", new Class[]{float.class, float.class}, yaw, pitch);
        ReflectionUtil.invokeIfExists(nmsPlayer, "setYHeadRot", new Class[]{float.class}, yaw);
        ReflectionUtil.invokeIfExists(nmsPlayer, "setYBodyRot", new Class[]{float.class}, yaw);
        ReflectionUtil.setFloatFieldIfExists(nmsPlayer, "yRot", yaw);
        ReflectionUtil.setFloatFieldIfExists(nmsPlayer, "xRot", pitch);
        ReflectionUtil.setFloatFieldIfExists(nmsPlayer, "yHeadRot", yaw);
        ReflectionUtil.setFloatFieldIfExists(nmsPlayer, "yBodyRot", yaw);
        ReflectionUtil.setFloatFieldIfExists(nmsPlayer, "headYaw", yaw);
        ReflectionUtil.setFloatFieldIfExists(nmsPlayer, "bodyYaw", yaw);
    }

    /**
     * Moves a living fake to a location (NMS first, Bukkit second) and pushes a
     * position-sync packet so real viewers actually see the move.
     */
    public static void moveFakePlayerTo(Entity victim, Object nms, Location loc) {
        double x = loc.getX(), y = loc.getY(), z = loc.getZ();
        float yaw = loc.getYaw(), pitch = loc.getPitch();
        Class<?>[] posRot = new Class[]{double.class, double.class, double.class, float.class, float.class};
        if (nms != null) {
            ReflectionUtil.invokeIfExists(nms, "absSnapTo", posRot, x, y, z, yaw, pitch);
            ReflectionUtil.invokeIfExists(nms, "snapTo", posRot, x, y, z, yaw, pitch);
            ReflectionUtil.invokeIfExists(nms, "absMoveTo", posRot, x, y, z, yaw, pitch);
            ReflectionUtil.invokeIfExists(nms, "moveTo", posRot, x, y, z, yaw, pitch);
            ReflectionUtil.invokeIfExists(nms, "setPos", new Class[]{double.class, double.class, double.class}, x, y, z);
            ReflectionUtil.invokeIfExists(nms, "setPosRaw", new Class[]{double.class, double.class, double.class}, x, y, z);
        }
        try {
            victim.teleport(loc);
        } catch (Throwable ignored) {
        }
        NmsPackets.broadcastEntityTeleport(nms);
    }

    public static void setNmsDeltaMovement(Object nms, double x, double y, double z) {
        if (nms == null) return;
        try {
            Class<?> vec3 = ReflectionUtil.firstClass("net.minecraft.world.phys.Vec3");
            Object v = vec3.getConstructor(double.class, double.class, double.class).newInstance(x, y, z);
            ReflectionUtil.invokeIfExists(nms, "setDeltaMovement", new Class[]{vec3}, v);
        } catch (Throwable ignored) {
        }
        ReflectionUtil.invokeIfExists(nms, "push", new Class[]{double.class, double.class, double.class}, x, y, z);
    }

    /**
     * A clientless ServerPlayer never runs its aiStep, so armor attribute
     * modifiers and equipment broadcasts don't happen on their own. Calling
     * detectEquipmentUpdates applies attribute modifiers (real armor protection)
     * and queues vanilla equipment packets.
     */
    public static void detectEquipmentUpdates(Player fake) {
        try {
            Object nms = ReflectionUtil.invokeFirst(fake, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
            if (nms == null) return;
            ReflectionUtil.invokeIfExists(nms, "detectEquipmentUpdates", new Class[]{}, new Object[]{});
            ReflectionUtil.invokeIfExists(nms, "collectEquipmentChanges", new Class[]{}, new Object[]{});
        } catch (Throwable ignored) {
        }
    }
}
