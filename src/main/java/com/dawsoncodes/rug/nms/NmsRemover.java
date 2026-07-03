package com.dawsoncodes.rug.nms;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;

/**
 * Hard removal of a fake ServerPlayer from every server-side structure:
 * PlayerList, level/chunk tracker, entity state, and the Bukkit wrapper.
 */
public final class NmsRemover {

    private NmsRemover() {
    }

    public static void hardRemove(Object nmsPlayer, Object bukkitPlayer) {
        // If we only have the Bukkit entity (e.g. an untracked dead body), pull
        // the NMS handle off it so the level/PlayerList removal still runs.
        if (nmsPlayer == null && bukkitPlayer instanceof Player) {
            nmsPlayer = ReflectionUtil.invokeFirst(bukkitPlayer, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
        }
        // Tell every real client to drop the tab-list entry AND the in-world
        // entity first, while the entity id / uuid are still readable.
        NmsPackets.broadcastFakeRemoval(nmsPlayer, bukkitPlayer);
        if (nmsPlayer != null) {
            removeFromPlayerList(nmsPlayer);
            removeFromLevel(nmsPlayer);
            Object reason = removalReason();
            ReflectionUtil.invokeAnyOneArg(nmsPlayer, new String[]{"remove", "setRemoved"}, reason);
            ReflectionUtil.invokeIfExists(nmsPlayer, "discard", new Class[]{}, new Object[]{});
            ReflectionUtil.invokeIfExists(nmsPlayer, "remove", new Class[]{}, new Object[]{});
        }
        if (bukkitPlayer instanceof Entity) {
            if (bukkitPlayer instanceof Player) {
                disconnectBukkitPlayer((Player) bukkitPlayer);
            }
            ReflectionUtil.invokeIfExists(bukkitPlayer, "kickPlayer", new Class[]{String.class}, "Rug removed");
            ReflectionUtil.invokeIfExists(bukkitPlayer, "remove", new Class[]{}, new Object[]{});
        }
    }

    public static void removeFromPlayerList(Object nmsPlayer) {
        if (nmsPlayer == null) {
            return;
        }
        try {
            Object craftServer = ReflectionUtil.invokeStaticRequired(Bukkit.class, "getServer", new Class[]{}, new Object[]{});
            Object playerList = ReflectionUtil.invokeFirst(craftServer, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
            if (playerList == null) {
                return;
            }
            ReflectionUtil.invokeAnyOneArg(playerList, new String[]{"remove", "removePlayer", "disconnect"}, nmsPlayer);
        } catch (Throwable ignored) {
        }
    }

    public static void removeFromLevel(Object nmsPlayer) {
        if (nmsPlayer == null) return;
        Object reason = removalReason();
        try {
            Object level = null;
            for (String method : new String[]{"serverLevel", "level", "getCommandSenderWorld", "getLevel"}) {
                try {
                    level = ReflectionUtil.invokeFlexible(nmsPlayer, method);
                    break;
                } catch (Throwable ignored) {
                }
            }
            if (level == null) return;
            for (Method method : ReflectionUtil.allMethods(level.getClass())) {
                try {
                    Class<?>[] types = method.getParameterTypes();
                    if (types.length == 2 && types[0].isInstance(nmsPlayer) && (reason == null || types[1].isInstance(reason))) {
                        method.setAccessible(true);
                        method.invoke(level, nmsPlayer, reason);
                        return;
                    }
                    if (types.length == 1 && types[0].isInstance(nmsPlayer)) {
                        method.setAccessible(true);
                        method.invoke(level, nmsPlayer);
                        return;
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static void disconnectBukkitPlayer(Player player) {
        try {
            Object handle = ReflectionUtil.invokeFirst(player, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
            if (handle != null) {
                removeFromPlayerList(handle);
                Object connection = ReflectionUtil.getFieldAssignable(handle,
                        "net.minecraft.server.network.ServerGamePacketListenerImpl", "net.minecraft.server.network.PlayerConnection");
                if (connection != null) {
                    ReflectionUtil.invokeIfExists(connection, "disconnect", new Class[]{String.class}, "Rug removed");
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Object removalReason() {
        try {
            Class<?> reasonClass = Class.forName("net.minecraft.world.entity.Entity$RemovalReason");
            if (reasonClass.isEnum()) {
                for (String name : new String[]{"DISCARDED", "KILLED", "UNLOADED_TO_CHUNK"}) {
                    try {
                        return Enum.valueOf((Class<? extends Enum>) reasonClass.asSubclass(Enum.class), name);
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
