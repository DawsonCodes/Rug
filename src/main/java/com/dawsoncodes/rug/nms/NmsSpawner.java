package com.dawsoncodes.rug.nms;

import com.dawsoncodes.rug.fakeplayer.FakeTags;
import com.dawsoncodes.rug.skin.SkinManager;
import com.dawsoncodes.rug.skin.SkinResult;
import com.dawsoncodes.rug.util.Names;
import com.dawsoncodes.rug.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.UUID;

/**
 * Spawns a true clientless ServerPlayer through PlayerList#placeNewPlayer with
 * a fully faked netty connection, entirely via reflection. This is the risky
 * alpha backend; every step degrades gracefully so callers can fall back to the
 * visual backend.
 */
public final class NmsSpawner {

    private final SkinManager skins;

    public NmsSpawner(SkinManager skins) {
        this.skins = skins;
    }

    public NmsSpawnResult trySpawn(Location base, String name, String skinName, SkinResult skin, byte layerMask) {
        try {
            Object craftServer = ReflectionUtil.invokeStaticRequired(Bukkit.class, "getServer", new Class[]{}, new Object[]{});
            Object minecraftServer = ReflectionUtil.invokeFirst(craftServer, new String[]{"getServer"}, new Class[]{}, new Object[]{});
            if (minecraftServer == null) {
                return NmsSpawnResult.fail("CraftServer#getServer not found");
            }
            Object world = ReflectionUtil.invokeRequired(base, "getWorld", new Class[]{}, new Object[]{});
            Object nmsWorld = ReflectionUtil.invokeFirst(world, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
            if (nmsWorld == null) {
                return NmsSpawnResult.fail("CraftWorld#getHandle not found");
            }

            Class<?> gameProfileClass = Class.forName("com.mojang.authlib.GameProfile");
            Constructor<?> gameProfileCtor = gameProfileClass.getConstructor(UUID.class, String.class);
            UUID fakeUuid = Names.fakeUuid(name);
            Object gameProfile = gameProfileCtor.newInstance(fakeUuid, name);
            skins.copySkinProfile(gameProfile, skinName, skin);

            Object clientInfo = defaultClientInformation();
            Class<?> playerClass = ReflectionUtil.firstClass("net.minecraft.server.level.EntityPlayer", "net.minecraft.server.level.ServerPlayer");
            Object nmsPlayer = constructServerPlayer(playerClass, minecraftServer, nmsWorld, gameProfile, clientInfo);
            if (nmsPlayer == null) {
                return NmsSpawnResult.fail("No usable ServerPlayer/EntityPlayer constructor found");
            }
            NmsMovement.moveNmsPlayer(nmsPlayer, base);
            applySkinLayerMask(nmsPlayer, layerMask);

            Object bukkitPlayer = ReflectionUtil.invokeFirst(nmsPlayer, new String[]{"getBukkitEntity"}, new Class[]{}, new Object[]{});
            if (bukkitPlayer instanceof Entity) {
                FakeTags.tagEntity(bukkitPlayer, FakeTags.NMS_TAG, name, skinName);
                ReflectionUtil.invokeIfExists(bukkitPlayer, "setCanPickupItems", new Class[]{boolean.class}, true);
                ReflectionUtil.invokeIfExists(bukkitPlayer, "setCollidable", new Class[]{boolean.class}, true);
            }

            Object connection = createNmsConnection();
            Object cookie = createCommonListenerCookie(gameProfile);
            Object playerList = ReflectionUtil.invokeFirst(craftServer, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
            if (playerList != null && connection != null && cookie != null && invokePlaceNewPlayer(playerList, connection, nmsPlayer, cookie)) {
                skins.applyPaperSkinToBukkitPlayer(bukkitPlayer, skinName, skin);
                applySkinLayerMask(nmsPlayer, layerMask);
                NmsMovement.moveNmsPlayer(nmsPlayer, base);
                return NmsSpawnResult.ok(nmsPlayer, bukkitPlayer, bukkitPlayer == null ? "unknown" : bukkitPlayer.getClass().getSimpleName());
            }

            if (tryAddEntityToWorld(nmsWorld, nmsPlayer)) {
                applySkinLayerMask(nmsPlayer, layerMask);
                NmsMovement.moveNmsPlayer(nmsPlayer, base);
                return NmsSpawnResult.ok(nmsPlayer, bukkitPlayer, "world-added-no-playerlist");
            }
            return NmsSpawnResult.fail("Could not place player through PlayerList or World addEntity");
        } catch (Throwable throwable) {
            return NmsSpawnResult.fail(Text.rootMessage(throwable));
        }
    }

    // -------------------------------------------------------------- internals

    private Object defaultClientInformation() throws Exception {
        Class<?> infoClass = ReflectionUtil.firstClass("net.minecraft.server.level.ClientInformation");
        for (Method method : infoClass.getDeclaredMethods()) {
            if (Modifier.isStatic(method.getModifiers()) && method.getParameterCount() == 0 && infoClass.isAssignableFrom(method.getReturnType())) {
                method.setAccessible(true);
                return method.invoke(null);
            }
        }
        for (Field field : infoClass.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && infoClass.isAssignableFrom(field.getType())) {
                field.setAccessible(true);
                return field.get(null);
            }
        }
        Constructor<?> ctor = infoClass.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        Object[] args = new Object[ctor.getParameterCount()];
        Class<?>[] types = ctor.getParameterTypes();
        for (int i = 0; i < args.length; i++) {
            args[i] = ReflectionUtil.defaultValue(types[i]);
        }
        return ctor.newInstance(args);
    }

    private Object constructServerPlayer(Class<?> playerClass, Object minecraftServer, Object nmsWorld, Object gameProfile, Object clientInfo) throws Exception {
        for (Constructor<?> ctor : playerClass.getDeclaredConstructors()) {
            Class<?>[] types = ctor.getParameterTypes();
            if (types.length == 4
                    && types[0].isAssignableFrom(minecraftServer.getClass())
                    && types[1].isAssignableFrom(nmsWorld.getClass())
                    && types[2].isAssignableFrom(gameProfile.getClass())
                    && (clientInfo == null || types[3].isAssignableFrom(clientInfo.getClass()))) {
                ctor.setAccessible(true);
                return ctor.newInstance(minecraftServer, nmsWorld, gameProfile, clientInfo);
            }
        }
        return null;
    }

    private Object createNmsConnection() throws Exception {
        Class<?> connectionClass = ReflectionUtil.firstClass("net.minecraft.network.NetworkManager", "net.minecraft.network.Connection");
        Class<?> directionClass = ReflectionUtil.firstClass("net.minecraft.network.protocol.EnumProtocolDirection", "net.minecraft.network.protocol.PacketFlow");
        Object direction = ReflectionUtil.enumOrField(directionClass, "a", "SERVERBOUND");
        Object connection = null;
        for (Constructor<?> ctor : connectionClass.getDeclaredConstructors()) {
            Class<?>[] types = ctor.getParameterTypes();
            if (types.length == 1 && types[0].isAssignableFrom(directionClass)) {
                ctor.setAccessible(true);
                connection = ctor.newInstance(direction);
                break;
            }
        }
        if (connection == null) {
            return null;
        }

        Object channel = createFakeNettyChannel();
        ReflectionUtil.setFirstFieldAssignable(connection, Class.forName("io.netty.channel.Channel"), channel);
        ReflectionUtil.setFirstFieldAssignable(connection, java.net.SocketAddress.class, new java.net.InetSocketAddress("127.0.0.1", 0));
        return connection;
    }

    /**
     * Builds a fully proxied netty Channel whose writes are swallowed (and
     * released) so a clientless connection never blocks or leaks buffers.
     */
    private Object createFakeNettyChannel() throws Exception {
        Class<?> channelClass = Class.forName("io.netty.channel.Channel");
        Class<?> pipelineClass = Class.forName("io.netty.channel.ChannelPipeline");
        final Class<?> promiseClass = Class.forName("io.netty.channel.ChannelPromise");
        Class<?> futureClass = Class.forName("io.netty.channel.ChannelFuture");
        Class<?> configClass = Class.forName("io.netty.channel.ChannelConfig");
        Class<?> metadataClass = Class.forName("io.netty.channel.ChannelMetadata");
        Class<?> eventLoopClass = Class.forName("io.netty.channel.DefaultEventLoop");

        final Object[] channelRef = new Object[1];
        final Object eventLoop = eventLoopClass.getConstructor().newInstance();
        final Object metadata = metadataClass.getConstructor(boolean.class).newInstance(true);
        final Object[] pipelineRef = new Object[1];
        final Object[] promiseRef = new Object[1];
        final Object[] configRef = new Object[1];

        InvocationHandler futureHandler = (proxy, method, args) ->
                fakeNettyReturn(method.getReturnType(), proxy, channelRef[0], pipelineRef[0], promiseRef[0], configRef[0], eventLoop, metadata);
        final Object future = Proxy.newProxyInstance(futureClass.getClassLoader(), new Class[]{futureClass}, futureHandler);
        InvocationHandler promiseHandler = (proxy, method, args) -> {
            String mn = method.getName();
            if (mn.equals("setSuccess") || mn.equals("trySuccess") || mn.equals("setFailure") || mn.equals("tryFailure")) return proxy;
            if (mn.equals("isSuccess") || mn.equals("isDone")) return true;
            if (mn.equals("cause")) return null;
            return fakeNettyReturn(method.getReturnType(), proxy, channelRef[0], pipelineRef[0], proxy, configRef[0], eventLoop, metadata);
        };
        final Object promise = Proxy.newProxyInstance(promiseClass.getClassLoader(), new Class[]{promiseClass}, promiseHandler);
        promiseRef[0] = promise;

        InvocationHandler pipelineHandler = (proxy, method, args) -> {
            String mn = method.getName();
            if (mn.equals("write") || mn.equals("writeAndFlush")) {
                if (args != null && args.length > 0) releaseNetty(args[0]);
                if (args != null && args.length > 1 && promiseClass.isInstance(args[1])) return args[1];
                return future;
            }
            if (mn.equals("bind") || mn.equals("connect") || mn.equals("disconnect") || mn.equals("close") || mn.equals("deregister")) {
                if (args != null && args.length > 0 && promiseClass.isInstance(args[args.length - 1])) return args[args.length - 1];
                return future;
            }
            if (mn.equals("newPromise") || mn.equals("voidPromise")) return promise;
            if (mn.equals("newSucceededFuture")) return future;
            if (mn.equals("channel")) return channelRef[0];
            return fakeNettyReturn(method.getReturnType(), proxy, channelRef[0], proxy, promise, configRef[0], eventLoop, metadata);
        };
        final Object pipeline = Proxy.newProxyInstance(pipelineClass.getClassLoader(), new Class[]{pipelineClass}, pipelineHandler);
        pipelineRef[0] = pipeline;

        InvocationHandler configHandler = (proxy, method, args) ->
                fakeNettyReturn(method.getReturnType(), proxy, channelRef[0], pipeline, promise, proxy, eventLoop, metadata);
        final Object config = Proxy.newProxyInstance(configClass.getClassLoader(), new Class[]{configClass}, configHandler);
        configRef[0] = config;

        InvocationHandler channelHandler = (proxy, method, args) -> {
            String mn = method.getName();
            if (mn.equals("pipeline")) return pipeline;
            if (mn.equals("config")) return config;
            if (mn.equals("eventLoop")) return eventLoop;
            if (mn.equals("metadata")) return metadata;
            if (mn.equals("isOpen") || mn.equals("isActive") || mn.equals("isRegistered") || mn.equals("isWritable")) return true;
            if (mn.equals("localAddress") || mn.equals("remoteAddress")) return new java.net.InetSocketAddress("127.0.0.1", 0);
            if (mn.equals("write") || mn.equals("writeAndFlush")) {
                if (args != null && args.length > 0) releaseNetty(args[0]);
                return future;
            }
            if (mn.equals("newPromise") || mn.equals("voidPromise")) return promise;
            if (mn.equals("closeFuture") || mn.equals("newSucceededFuture")) return future;
            if (mn.equals("close") || mn.equals("disconnect") || mn.equals("deregister") || mn.equals("bind") || mn.equals("connect")) return future;
            return fakeNettyReturn(method.getReturnType(), proxy, proxy, pipeline, promise, config, eventLoop, metadata);
        };
        Object channel = Proxy.newProxyInstance(channelClass.getClassLoader(), new Class[]{channelClass}, channelHandler);
        channelRef[0] = channel;
        return channel;
    }

    private Object fakeNettyReturn(Class<?> type, Object self, Object channel, Object pipeline, Object promise, Object config, Object eventLoop, Object metadata) {
        if (type == Void.TYPE) return null;
        if (type == Boolean.TYPE) return false;
        if (type == Integer.TYPE) return 0;
        if (type == Long.TYPE) return 0L;
        if (type == Double.TYPE) return 0.0d;
        if (type == Float.TYPE) return 0.0f;
        if (type.isInstance(self)) return self;
        if (channel != null && type.isInstance(channel)) return channel;
        if (pipeline != null && type.isInstance(pipeline)) return pipeline;
        if (promise != null && type.isInstance(promise)) return promise;
        if (config != null && type.isInstance(config)) return config;
        if (eventLoop != null && type.isInstance(eventLoop)) return eventLoop;
        if (metadata != null && type.isInstance(metadata)) return metadata;
        if (type == String.class) return "RugFakeChannel";
        if (type == java.net.SocketAddress.class) return new java.net.InetSocketAddress("127.0.0.1", 0);
        if (type.isEnum()) return type.getEnumConstants()[0];
        return null;
    }

    private void releaseNetty(Object packet) {
        try {
            Class.forName("io.netty.util.ReferenceCountUtil").getMethod("release", Object.class).invoke(null, packet);
        } catch (Throwable ignored) {
        }
    }

    private Object createCommonListenerCookie(Object gameProfile) throws Exception {
        Class<?> cookieClass = Class.forName("net.minecraft.server.network.CommonListenerCookie");
        for (Method method : cookieClass.getDeclaredMethods()) {
            Class<?>[] types = method.getParameterTypes();
            if (Modifier.isStatic(method.getModifiers()) && cookieClass.isAssignableFrom(method.getReturnType())
                    && types.length == 2 && types[0].isAssignableFrom(gameProfile.getClass()) && types[1] == boolean.class) {
                method.setAccessible(true);
                return method.invoke(null, gameProfile, false);
            }
        }
        return null;
    }

    private boolean invokePlaceNewPlayer(Object playerList, Object connection, Object nmsPlayer, Object cookie) {
        for (Method method : playerList.getClass().getMethods()) {
            if (tryInvokePlace(method, playerList, connection, nmsPlayer, cookie)) return true;
        }
        for (Method method : playerList.getClass().getDeclaredMethods()) {
            if (tryInvokePlace(method, playerList, connection, nmsPlayer, cookie)) return true;
        }
        return false;
    }

    private boolean tryInvokePlace(Method method, Object target, Object connection, Object nmsPlayer, Object cookie) {
        try {
            Class<?>[] types = method.getParameterTypes();
            if (types.length == 3
                    && types[0].isAssignableFrom(connection.getClass())
                    && types[1].isAssignableFrom(nmsPlayer.getClass())
                    && types[2].isAssignableFrom(cookie.getClass())) {
                method.setAccessible(true);
                method.invoke(target, connection, nmsPlayer, cookie);
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private boolean tryAddEntityToWorld(Object nmsWorld, Object nmsPlayer) {
        String[] names = {"addFreshEntity", "addEntity", "b", "a"};
        for (String methodName : names) {
            for (Method method : nmsWorld.getClass().getMethods()) {
                if (ReflectionUtil.tryInvokeOneArg(method, nmsWorld, methodName, nmsPlayer)) return true;
            }
            for (Method method : nmsWorld.getClass().getDeclaredMethods()) {
                if (ReflectionUtil.tryInvokeOneArg(method, nmsWorld, methodName, nmsPlayer)) return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------ skin layers

    /** Writes the skin-layer byte into the player's synched entity data. */
    public static void applySkinLayerMask(Object nmsPlayer, byte mask) {
        if (nmsPlayer == null) return;
        try {
            Object data = ReflectionUtil.invokeFlexible(nmsPlayer, "getEntityData");
            if (data == null) return;
            Object accessor = findSkinLayerAccessor(nmsPlayer, data);
            if (accessor != null) {
                ReflectionUtil.invokeFlexible(data, "set", accessor, Byte.valueOf(mask));
            }
        } catch (Throwable ignored) {
        }
    }

    private static Object findSkinLayerAccessor(Object nmsPlayer, Object data) {
        Class<?> clazz = nmsPlayer.getClass();
        while (clazz != null) {
            for (Field field : clazz.getDeclaredFields()) {
                try {
                    if (!Modifier.isStatic(field.getModifiers())) continue;
                    String fieldName = field.getName().toLowerCase(java.util.Locale.ROOT);
                    // Matches DATA_PLAYER_MODE_CUSTOMISATION-style accessor fields.
                    if (!(fieldName.contains("custom") || fieldName.contains("skin") || fieldName.contains("mode"))) continue;
                    field.setAccessible(true);
                    Object accessor = field.get(null);
                    Object current = ReflectionUtil.invokeFlexible(data, "get", accessor);
                    if (current instanceof Byte) return accessor;
                } catch (Throwable ignored) {
                }
            }
            clazz = clazz.getSuperclass();
        }
        clazz = nmsPlayer.getClass();
        while (clazz != null) {
            for (Field field : clazz.getDeclaredFields()) {
                try {
                    if (!Modifier.isStatic(field.getModifiers())) continue;
                    field.setAccessible(true);
                    Object accessor = field.get(null);
                    Object current = ReflectionUtil.invokeFlexible(data, "get", accessor);
                    if (current instanceof Byte && ((Byte) current).byteValue() == 0) return accessor;
                } catch (Throwable ignored) {
                }
            }
            clazz = clazz.getSuperclass();
        }
        return null;
    }
}
