package com.dawsoncodes.rug.nms;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

/**
 * An in-memory netty channel for a player that has no client. Every write
 * succeeds immediately and goes nowhere, and no threads or sockets are used.
 * Closing it is remembered, so the server's own disconnect logic (kicks, bans,
 * removals) works on fake players exactly like on real ones.
 */
final class FakeConnection {

    static final InetSocketAddress ADDRESS = new InetSocketAddress("127.0.0.1", 0);

    private final List<Object> parts = new ArrayList<>();
    private final Object attributes;
    private volatile boolean open = true;
    private Object future;

    private FakeConnection() throws ReflectiveOperationException {
        attributes = Class.forName("io.netty.util.DefaultAttributeMap").getConstructor().newInstance();
    }

    static Object openChannel() throws ReflectiveOperationException {
        FakeConnection connection = new FakeConnection();
        connection.future = connection.proxy("io.netty.channel.ChannelPromise", connection::onFuture);
        connection.proxy("io.netty.channel.EventLoop", connection::onEventLoop);
        connection.proxy("io.netty.channel.ChannelPipeline", connection::onPipeline);
        connection.proxy("io.netty.channel.ChannelConfig", (self, method, args) -> connection.fallback(self, method));
        return connection.proxy("io.netty.channel.Channel", connection::onChannel);
    }

    private Object proxy(String interfaceName, InvocationHandler handler) throws ClassNotFoundException {
        Class<?> type = Class.forName(interfaceName);
        Object proxy = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "equals" -> self == args[0];
                    case "hashCode" -> System.identityHashCode(self);
                    default -> "RugFake" + type.getSimpleName();
                };
            }
            return handler.invoke(self, method, args);
        });
        parts.add(proxy);
        return proxy;
    }

    private Object onChannel(Object self, Method method, Object[] args) throws Throwable {
        switch (method.getName()) {
            case "isOpen", "isActive", "isRegistered", "isWritable":
                return open;
            case "close", "disconnect":
                open = false;
                return future;
            case "localAddress", "remoteAddress":
                return ADDRESS;
            case "attr", "hasAttr":
                try {
                    return attributes.getClass().getMethod(method.getName(), method.getParameterTypes()).invoke(attributes, args);
                } catch (InvocationTargetException failure) {
                    throw failure.getCause();
                }
            default:
                return fallback(self, method);
        }
    }

    private Object onPipeline(Object self, Method method, Object[] args) {
        switch (method.getName()) {
            case "close", "disconnect":
                open = false;
                return future;
            default:
                return fallback(self, method);
        }
    }

    /** Futures are always already complete, so listeners run straight away. */
    private Object onFuture(Object self, Method method, Object[] args) throws Throwable {
        switch (method.getName()) {
            case "isDone", "isSuccess", "await", "awaitUninterruptibly", "trySuccess", "setUncancellable":
                return method.getReturnType() == boolean.class ? Boolean.TRUE : self;
            case "addListener":
                complete(self, args[0]);
                return self;
            case "addListeners":
                for (Object listener : (Object[]) args[0]) complete(self, listener);
                return self;
            default:
                return fallback(self, method);
        }
    }

    private void complete(Object self, Object listener) throws Throwable {
        Class<?> listenerType = Class.forName("io.netty.util.concurrent.GenericFutureListener");
        Class<?> futureType = Class.forName("io.netty.util.concurrent.Future");
        try {
            listenerType.getMethod("operationComplete", futureType).invoke(listener, self);
        } catch (InvocationTargetException failure) {
            throw failure.getCause();
        }
    }

    /** Runs tasks inline: there is nothing to wait for, so no thread is needed. */
    private Object onEventLoop(Object self, Method method, Object[] args) {
        if (method.getName().equals("inEventLoop")) return true;
        if (method.getName().equals("execute")) {
            ((Runnable) args[0]).run();
            return null;
        }
        return fallback(self, method);
    }

    /** Answers anything else with a neutral value or the matching fake part. */
    private Object fallback(Object self, Method method) {
        Class<?> type = method.getReturnType();
        if (type == void.class) return null;
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type.isInstance(self)) return self;
        for (Object part : parts) {
            if (type.isInstance(part)) return part;
        }
        return null;
    }
}
