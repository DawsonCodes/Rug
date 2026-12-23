package com.dawsoncodes.rug.nms;

import com.dawsoncodes.rug.fakeplayer.FakeTags;
import com.dawsoncodes.rug.util.Names;
import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.SocketAddress;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The only class that touches Paper/Minecraft internals. It places a real
 * ServerPlayer without a client, gives it the player tick a client connection
 * would normally drive, and disconnects it again through the server's own path.
 *
 * <p>Every internal is looked up once, by its exact name, when the plugin
 * starts. If one is missing the lookup fails as a whole and Rug uses the
 * visual backend instead.
 */
public final class NmsBackend {

    private final Object minecraftServer;
    private final Object playerList;
    private final Constructor<?> newServerPlayer;
    private final Constructor<?> newGameProfile;
    private final Constructor<?> newConnection;
    private final Constructor<?> newDisconnectDetails;
    private final Object serverbound;
    private final Method defaultClientInformation;
    private final Method literal;
    private final Method createCookie;
    private final Method placeNewPlayer;
    private final Method getBukkitEntity;
    private final Method snapTo;
    private final Method setPos;
    private final Method setYHeadRot;
    private final Method doTick;
    private final Method doCheckFallDamage;
    private final Method isChangingDimension;
    private final Method hasChangedDimension;
    private final Method level;
    private final Method getChunkSource;
    private final Method chunkSourceMove;
    private final Method getEntityData;
    private final Method setEntityData;
    private final Object skinLayerData;
    private final Field listenerField;
    private final Field connectionField;
    private final Field channelField;
    private final Field addressField;
    private final Method hasClientLoaded;
    private final Method markClientLoaded;
    private final Method isConnected;
    private final Method disconnect;
    private final Method handleDisconnection;
    private final Map<String, Object> playersByName;

    @SuppressWarnings("unchecked")
    public NmsBackend() throws ReflectiveOperationException {
        Object craftServer = Bukkit.getServer();
        minecraftServer = craftServer.getClass().getMethod("getServer").invoke(craftServer);
        playerList = craftServer.getClass().getMethod("getHandle").invoke(craftServer);

        Class<?> serverClass = Class.forName("net.minecraft.server.MinecraftServer");
        Class<?> levelClass = Class.forName("net.minecraft.server.level.ServerLevel");
        Class<?> playerClass = Class.forName("net.minecraft.server.level.ServerPlayer");
        Class<?> entityClass = Class.forName("net.minecraft.world.entity.Entity");
        Class<?> clientInfoClass = Class.forName("net.minecraft.server.level.ClientInformation");
        Class<?> profileClass = Class.forName("com.mojang.authlib.GameProfile");
        Class<?> connectionClass = Class.forName("net.minecraft.network.Connection");
        Class<?> flowClass = Class.forName("net.minecraft.network.protocol.PacketFlow");
        Class<?> cookieClass = Class.forName("net.minecraft.server.network.CommonListenerCookie");
        Class<?> listenerClass = Class.forName("net.minecraft.server.network.ServerGamePacketListenerImpl");
        Class<?> commonListenerClass = Class.forName("net.minecraft.server.network.ServerCommonPacketListenerImpl");
        Class<?> componentClass = Class.forName("net.minecraft.network.chat.Component");
        Class<?> detailsClass = Class.forName("net.minecraft.network.DisconnectionDetails");
        Class<?> chunkSourceClass = Class.forName("net.minecraft.server.level.ServerChunkCache");
        Class<?> dataClass = Class.forName("net.minecraft.network.syncher.SynchedEntityData");
        Class<?> accessorClass = Class.forName("net.minecraft.network.syncher.EntityDataAccessor");

        newServerPlayer = playerClass.getConstructor(serverClass, levelClass, profileClass, clientInfoClass);
        newGameProfile = profileClass.getConstructor(UUID.class, String.class);
        newConnection = connectionClass.getConstructor(flowClass);
        newDisconnectDetails = detailsClass.getConstructor(componentClass);
        serverbound = flowClass.getField("SERVERBOUND").get(null);
        defaultClientInformation = clientInfoClass.getMethod("createDefault");
        literal = componentClass.getMethod("literal", String.class);
        createCookie = cookieClass.getMethod("createInitial", profileClass, boolean.class);
        placeNewPlayer = playerList.getClass().getMethod("placeNewPlayer", connectionClass, playerClass, cookieClass);
        getBukkitEntity = playerClass.getMethod("getBukkitEntity");
        snapTo = entityClass.getMethod("snapTo", double.class, double.class, double.class, float.class, float.class);
        setPos = entityClass.getMethod("setPos", double.class, double.class, double.class);
        setYHeadRot = entityClass.getMethod("setYHeadRot", float.class);
        doTick = playerClass.getMethod("doTick");
        doCheckFallDamage = entityClass.getMethod("doCheckFallDamage", double.class, double.class, double.class, boolean.class);
        isChangingDimension = playerClass.getMethod("isChangingDimension");
        hasChangedDimension = playerClass.getMethod("hasChangedDimension");
        level = playerClass.getMethod("level");
        getChunkSource = levelClass.getMethod("getChunkSource");
        chunkSourceMove = chunkSourceClass.getMethod("move", playerClass);
        getEntityData = entityClass.getMethod("getEntityData");
        setEntityData = dataClass.getMethod("set", accessorClass, Object.class);
        skinLayerData = Class.forName("net.minecraft.world.entity.Avatar").getField("DATA_PLAYER_MODE_CUSTOMISATION").get(null);
        listenerField = playerClass.getField("connection");
        connectionField = accessible(commonListenerClass.getDeclaredField("connection"));
        channelField = accessible(connectionClass.getDeclaredField("channel"));
        addressField = accessible(connectionClass.getDeclaredField("address"));
        hasClientLoaded = listenerClass.getMethod("hasClientLoaded");
        markClientLoaded = listenerClass.getDeclaredMethod("markClientLoaded", boolean.class);
        markClientLoaded.setAccessible(true);
        isConnected = connectionClass.getMethod("isConnected");
        disconnect = connectionClass.getMethod("disconnect", detailsClass);
        handleDisconnection = connectionClass.getMethod("handleDisconnection");
        playersByName = (Map<String, Object>) accessible(
                Class.forName("net.minecraft.server.players.PlayerList").getDeclaredField("playersByName")).get(playerList);
    }

    private static Field accessible(Field field) {
        field.setAccessible(true);
        return field;
    }

    // ------------------------------------------------------------------ spawn

    /** Joins a new clientless player at the location. The texture may be null. */
    public Player spawn(Location at, String name, ProfileProperty texture, byte skinLayers) {
        Player fake = null;
        try {
            Object world = at.getWorld().getClass().getMethod("getHandle").invoke(at.getWorld());
            Object profile = newGameProfile.newInstance(Names.fakeUuid(name), name);
            Object nms = newServerPlayer.newInstance(minecraftServer, world, profile, defaultClientInformation.invoke(null));
            snapTo.invoke(nms, at.getX(), at.getY(), at.getZ(), at.getYaw(), at.getPitch());
            setYHeadRot.invoke(nms, at.getYaw());

            fake = (Player) getBukkitEntity.invoke(nms);
            FakeTags.tag(fake, FakeTags.NMS_TAG, name);
            // Never write playerdata, stats, or advancement files for a bot.
            fake.setPersistent(false);
            if (texture != null) setTexture(fake, texture);
            setSkinLayers(fake, skinLayers);

            Object connection = newConnection.newInstance(serverbound);
            channelField.set(connection, FakeConnection.openChannel());
            addressField.set(connection, (SocketAddress) FakeConnection.ADDRESS);
            placeNewPlayer.invoke(playerList, connection, nms, createCookie.invoke(null, profile, false));
            if (!fake.isOnline()) throw new IllegalStateException("the server or another plugin refused the join");

            fake.setGameMode(GameMode.SURVIVAL);
            fake.setSleepingIgnored(true);
            markReady(nms);
            // Spawn plugins like to move first-time players; put the bot back.
            Location now = fake.getLocation();
            if (now.getWorld() != at.getWorld() || now.distanceSquared(at) > 0.01) fake.teleport(at);
            return fake;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            if (fake != null && fake.isOnline()) disconnect(fake);
            throw unwrap(failure);
        }
    }

    /** Swaps the skin on a fake, live or not yet joined, without respawning it. */
    public static void setTexture(Player fake, ProfileProperty texture) {
        PlayerProfile profile = fake.getPlayerProfile();
        profile.removeProperty("textures");
        profile.setProperty(texture);
        fake.setPlayerProfile(profile);
    }

    public void setSkinLayers(Player fake, byte mask) {
        try {
            setEntityData.invoke(getEntityData.invoke(handle(fake)), skinLayerData, mask);
        } catch (ReflectiveOperationException failure) {
            throw unwrap(failure);
        }
    }

    // ------------------------------------------------------------------- tick

    /**
     * Runs one player tick. For real players the network connection does this,
     * so without it a fake gets no gravity, knockback, effects, armor updates,
     * or item pickup.
     */
    public void tick(Player fake) {
        try {
            Object nms = handle(fake);
            markReady(nms);
            Location before = fake.getLocation();
            boolean riding = fake.isInsideVehicle();
            doTick.invoke(nms);
            if (fake.isDead() || fake.getWorld() != before.getWorld()) return;
            if (riding) {
                // The vehicle decides where its passenger is.
                if (fake.isInsideVehicle()) setPos.invoke(nms, before.getX(), before.getY(), before.getZ());
                return;
            }
            Location after = fake.getLocation();
            double dx = after.getX() - before.getX();
            double dy = after.getY() - before.getY();
            double dz = after.getZ() - before.getZ();
            // Movement packets normally trigger these two steps.
            doCheckFallDamage.invoke(nms, dx, dy, dz, fake.isOnGround());
            if (dx != 0.0 || dy != 0.0 || dz != 0.0) {
                chunkSourceMove.invoke(getChunkSource.invoke(level.invoke(nms)), nms);
            }
        } catch (ReflectiveOperationException failure) {
            throw unwrap(failure);
        }
    }

    /** Answers the "client finished loading" handshakes; until then it can't be hurt. */
    private void markReady(Object nms) throws ReflectiveOperationException {
        if ((boolean) isChangingDimension.invoke(nms)) hasChangedDimension.invoke(nms);
        Object listener = listenerField.get(nms);
        if (!(boolean) hasClientLoaded.invoke(listener)) markClientLoaded.invoke(listener, false);
    }

    // ------------------------------------------------------------- disconnect

    /** Makes the fake leave the server, with the normal quit event and message. */
    public void disconnect(Player fake) {
        try {
            Object connection = connection(fake);
            if ((boolean) isConnected.invoke(connection)) {
                disconnect.invoke(connection, newDisconnectDetails.newInstance(literal.invoke(null, "Fake player removed")));
            }
            finishDisconnect(fake, connection);
        } catch (ReflectiveOperationException failure) {
            throw unwrap(failure);
        }
    }

    /** Completes a kick or ban. Returns true if the fake has left the server. */
    public boolean finishIfKicked(Player fake) {
        try {
            Object connection = connection(fake);
            if ((boolean) isConnected.invoke(connection)) return false;
            finishDisconnect(fake, connection);
            return true;
        } catch (ReflectiveOperationException failure) {
            throw unwrap(failure);
        }
    }

    private void finishDisconnect(Player fake, Object connection) throws ReflectiveOperationException {
        handleDisconnection.invoke(connection);
        // The server's name lookup is shared; give it back to a real namesake.
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getName().equalsIgnoreCase(fake.getName())) {
                playersByName.putIfAbsent(online.getName().toLowerCase(Locale.ROOT), handle(online));
            }
        }
    }

    private Object connection(Player fake) throws ReflectiveOperationException {
        return connectionField.get(listenerField.get(handle(fake)));
    }

    private static Object handle(Player player) throws ReflectiveOperationException {
        return player.getClass().getMethod("getHandle").invoke(player);
    }

    private static RuntimeException unwrap(Exception failure) {
        Throwable cause = failure instanceof InvocationTargetException && failure.getCause() != null ? failure.getCause() : failure;
        return cause instanceof RuntimeException runtime ? runtime : new IllegalStateException(cause);
    }
}
