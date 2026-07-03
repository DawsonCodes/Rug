package com.dawsoncodes.rug.nms;

import com.dawsoncodes.rug.fakeplayer.FakeTags;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.util.Vector;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Reflective packet construction and sending. Clientless fake players are not
 * always covered by the normal entity tracker, so Rug pushes the important
 * updates (equipment, motion, teleports, removal) to real viewers itself.
 */
public final class NmsPackets {

    private NmsPackets() {
    }

    public static void sendPacket(Player player, Object packet) {
        try {
            Object handle = ReflectionUtil.invokeFirst(player, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
            if (handle == null) return;
            Object connection = ReflectionUtil.getFieldAssignable(handle,
                    "net.minecraft.server.network.ServerGamePacketListenerImpl", "net.minecraft.server.network.PlayerConnection");
            if (connection == null) return;
            for (Method method : ReflectionUtil.allMethods(connection.getClass())) {
                if (!method.getName().equals("send")) continue;
                Class<?>[] types = method.getParameterTypes();
                if (types.length == 1 && types[0].isInstance(packet)) {
                    method.setAccessible(true);
                    method.invoke(connection, packet);
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /** Sends a packet to every real (non-fake) viewer. */
    public static void broadcastToReal(Object packet) {
        if (packet == null) return;
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (FakeTags.isLikelyFakeOnlinePlayer(viewer)) continue;
            sendPacket(viewer, packet);
        }
    }

    public static int readEntityId(Object bukkitPlayer, Object nmsPlayer) {
        int id = 0;
        try {
            if (bukkitPlayer != null) id = ((Number) ReflectionUtil.invokeFlexible(bukkitPlayer, "getEntityId")).intValue();
        } catch (Throwable ignored) {
        }
        if (id == 0 && nmsPlayer != null) {
            try {
                id = ((Number) ReflectionUtil.invokeFlexible(nmsPlayer, "getId")).intValue();
            } catch (Throwable ignored) {
            }
        }
        return id;
    }

    // ---------------------------------------------------------------- removal

    /**
     * Sends ClientboundPlayerInfoRemovePacket (drop the tab-list/profile entry)
     * and ClientboundRemoveEntitiesPacket (despawn the body client-side) to every
     * real viewer. This is what makes a dead fake player actually disappear
     * instead of leaving a stuck corpse.
     */
    public static void broadcastFakeRemoval(Object nmsPlayer, Object bukkitPlayer) {
        try {
            int entityId = readEntityId(bukkitPlayer, nmsPlayer);
            UUID uuid = bukkitPlayer == null ? null : ReflectionUtil.uuidOf(bukkitPlayer);
            if (uuid == null && nmsPlayer != null) {
                try {
                    uuid = (UUID) ReflectionUtil.invokeFlexible(nmsPlayer, "getUUID");
                } catch (Throwable ignored) {
                }
            }
            Object infoRemove = uuid == null ? null : constructPlayerInfoRemovePacket(uuid);
            Object entityRemove = entityId == 0 ? null : constructRemoveEntitiesPacket(entityId);
            if (infoRemove != null) broadcastToReal(infoRemove);
            if (entityRemove != null) broadcastToReal(entityRemove);
        } catch (Throwable ignored) {
        }
    }

    private static Object constructPlayerInfoRemovePacket(UUID uuid) {
        try {
            Class<?> packetClass = Class.forName("net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket");
            List<UUID> ids = new ArrayList<UUID>();
            ids.add(uuid);
            for (Constructor<?> ctor : packetClass.getDeclaredConstructors()) {
                Class<?>[] types = ctor.getParameterTypes();
                if (types.length == 1 && types[0].isAssignableFrom(List.class)) {
                    ctor.setAccessible(true);
                    return ctor.newInstance(ids);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Object constructRemoveEntitiesPacket(int entityId) {
        try {
            Class<?> packetClass = Class.forName("net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket");
            for (Constructor<?> ctor : packetClass.getDeclaredConstructors()) {
                Class<?>[] types = ctor.getParameterTypes();
                if (types.length == 1 && types[0] == int[].class) {
                    ctor.setAccessible(true);
                    return ctor.newInstance((Object) new int[]{entityId});
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    // -------------------------------------------------------------- equipment

    public static Object equipmentSlotMainHand() {
        return equipmentSlotByName("MAINHAND");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Object equipmentSlotByName(String name) {
        try {
            Class<?> slotClass = ReflectionUtil.firstClass("net.minecraft.world.entity.EnumItemSlot", "net.minecraft.world.entity.EquipmentSlot");
            try {
                return Enum.valueOf((Class<? extends Enum>) slotClass.asSubclass(Enum.class), name);
            } catch (Throwable ignored) {
            }
            Object[] constants = slotClass.getEnumConstants();
            if (constants != null) {
                for (Object constant : constants) {
                    if (String.valueOf(constant).equalsIgnoreCase(name)) return constant;
                }
            }
            for (String fieldName : new String[]{name, "MAINHAND", "a", "HAND"}) {
                try {
                    Field field = slotClass.getDeclaredField(fieldName);
                    field.setAccessible(true);
                    Object value = field.get(null);
                    if (slotClass.isInstance(value)) return value;
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static Object constructEquipmentPacket(int entityId, List<Object> pairs) {
        try {
            Class<?> packetClass = Class.forName("net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket");
            for (Constructor<?> ctor : packetClass.getDeclaredConstructors()) {
                Class<?>[] types = ctor.getParameterTypes();
                if (types.length == 2 && (types[0] == int.class || types[0] == Integer.class) && List.class.isAssignableFrom(types[1])) {
                    ctor.setAccessible(true);
                    return ctor.newInstance(Integer.valueOf(entityId), pairs);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static void addEquipPair(List<Object> pairs, String slotName, ItemStack bukkitItem) {
        try {
            Object slot = equipmentSlotByName(slotName);
            if (slot == null) return;
            Class<?> craftItem = Class.forName("org.bukkit.craftbukkit.inventory.CraftItemStack");
            Class<?> itemStackClass = Class.forName("org.bukkit.inventory.ItemStack");
            ItemStack send = bukkitItem == null ? new ItemStack(Material.AIR) : bukkitItem;
            Object nmsItem = craftItem.getMethod("asNMSCopy", itemStackClass).invoke(null, send);
            if (nmsItem == null) return;
            Class<?> pairClass = Class.forName("com.mojang.datafixers.util.Pair");
            Object pair = pairClass.getMethod("of", Object.class, Object.class).invoke(null, slot, nmsItem);
            pairs.add(pair);
        } catch (Throwable ignored) {
        }
    }

    /** Broadcasts all six equipment slots to real viewers so armor/offhand appears on the fake. */
    public static void broadcastAllEquipment(Player fake) {
        try {
            if (fake == null) return;
            Object nmsPlayer = ReflectionUtil.invokeFirst(fake, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
            int entityId = readEntityId(fake, nmsPlayer);
            if (entityId == 0) return;
            PlayerInventory inv = fake.getInventory();
            List<Object> pairs = new ArrayList<Object>();
            addEquipPair(pairs, "MAINHAND", inv.getItemInMainHand());
            addEquipPair(pairs, "OFFHAND", inv.getItemInOffHand());
            addEquipPair(pairs, "HEAD", inv.getHelmet());
            addEquipPair(pairs, "CHEST", inv.getChestplate());
            addEquipPair(pairs, "LEGS", inv.getLeggings());
            addEquipPair(pairs, "FEET", inv.getBoots());
            if (pairs.isEmpty()) return;
            broadcastToReal(constructEquipmentPacket(entityId, pairs));
        } catch (Throwable ignored) {
        }
    }

    public static void broadcastMainHandPacket(Player fake, Object nmsPlayer, Object bukkitItem) {
        try {
            Object nmsItem = bukkitItem;
            try {
                Class<?> craftItem = Class.forName("org.bukkit.craftbukkit.inventory.CraftItemStack");
                Class<?> itemStackClass = Class.forName("org.bukkit.inventory.ItemStack");
                nmsItem = craftItem.getMethod("asNMSCopy", itemStackClass).invoke(null, bukkitItem);
            } catch (Throwable ignored) {
            }
            Object slot = equipmentSlotMainHand();
            if (slot == null || nmsItem == null) return;
            Class<?> pairClass = Class.forName("com.mojang.datafixers.util.Pair");
            Object pair = pairClass.getMethod("of", Object.class, Object.class).invoke(null, slot, nmsItem);
            List<Object> pairs = new ArrayList<Object>();
            pairs.add(pair);
            int entityId = readEntityId(fake, nmsPlayer);
            if (entityId == 0) return;
            broadcastToReal(constructEquipmentPacket(entityId, pairs));
        } catch (Throwable ignored) {
        }
    }

    // ----------------------------------------------------------------- motion

    public static void broadcastMotion(Entity victim, Object nms, Vector velocity) {
        try {
            int entityId = readEntityId(victim, nms);
            if (entityId == 0) return;
            broadcastToReal(constructMotionPacket(entityId, velocity.getX(), velocity.getY(), velocity.getZ()));
        } catch (Throwable ignored) {
        }
    }

    private static Object constructMotionPacket(int entityId, double x, double y, double z) {
        try {
            Class<?> vec3 = ReflectionUtil.firstClass("net.minecraft.world.phys.Vec3");
            Object v = vec3.getConstructor(double.class, double.class, double.class).newInstance(x, y, z);
            Class<?> packetClass = Class.forName("net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket");
            for (Constructor<?> ctor : packetClass.getDeclaredConstructors()) {
                Class<?>[] types = ctor.getParameterTypes();
                if (types.length == 2 && (types[0] == int.class || types[0] == Integer.class) && types[1].isAssignableFrom(vec3)) {
                    ctor.setAccessible(true);
                    return ctor.newInstance(Integer.valueOf(entityId), v);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * Forces every real viewer to see the fake's current position. A clientless
     * player's tracker doesn't always broadcast position changes, so Rug sends an
     * explicit teleport/position-sync packet after moving it.
     */
    public static void broadcastEntityTeleport(Object nms) {
        if (nms == null) return;
        broadcastToReal(constructTeleportPacket(nms));
    }

    private static Object constructTeleportPacket(Object nms) {
        // Newer Paper: ClientboundEntityPositionSyncPacket.of(Entity)
        try {
            Class<?> pktClass = Class.forName("net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket");
            for (Method m : pktClass.getMethods()) {
                if (Modifier.isStatic(m.getModifiers()) && m.getName().equals("of")
                        && m.getParameterCount() == 1 && m.getParameterTypes()[0].isInstance(nms)) {
                    m.setAccessible(true);
                    return m.invoke(null, nms);
                }
            }
        } catch (Throwable ignored) {
        }
        // Older: ClientboundTeleportEntityPacket(Entity)
        try {
            Class<?> pktClass = Class.forName("net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket");
            for (Constructor<?> c : pktClass.getDeclaredConstructors()) {
                Class<?>[] t = c.getParameterTypes();
                if (t.length == 1 && t[0].isInstance(nms)) {
                    c.setAccessible(true);
                    return c.newInstance(nms);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
