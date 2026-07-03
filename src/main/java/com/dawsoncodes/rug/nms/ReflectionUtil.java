package com.dawsoncodes.rug.nms;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * All the generic reflection plumbing Rug uses to talk to Paper/NMS internals
 * without compiling against them. Everything is defensive: a missing method or
 * field is never fatal, callers fall back or ignore.
 */
public final class ReflectionUtil {

    private ReflectionUtil() {
    }

    public static Object invokeRequired(Object target, String method, Class<?>[] types, Object... args) throws Exception {
        Method m = target.getClass().getMethod(method, types);
        return m.invoke(target, args);
    }

    public static Object invokeStaticRequired(Class<?> clazz, String method, Class<?>[] types, Object... args) throws Exception {
        Method m = clazz.getMethod(method, types);
        return m.invoke(null, args);
    }

    public static Object invokeStaticFlexible(Class<?> clazz, String method, Object... args) throws Exception {
        for (Method m : allMethods(clazz)) {
            if (!m.getName().equals(method) || m.getParameterTypes().length != args.length) continue;
            if (!accepts(m.getParameterTypes(), args)) continue;
            m.setAccessible(true);
            return m.invoke(null, args);
        }
        throw new NoSuchMethodException(clazz.getName() + "." + method + "/" + args.length);
    }

    public static Object invokeFlexible(Object target, String method, Object... args) throws Exception {
        if (target == null) return null;
        for (Method m : allMethods(target.getClass())) {
            if (!m.getName().equals(method) || m.getParameterTypes().length != args.length) continue;
            if (!accepts(m.getParameterTypes(), args)) continue;
            m.setAccessible(true);
            return m.invoke(target, args);
        }
        throw new NoSuchMethodException(target.getClass().getName() + "." + method + "/" + args.length);
    }

    public static void invokeIfExists(Object target, String method, Class<?>[] types, Object... args) {
        if (target == null) {
            return;
        }
        try {
            Method m = target.getClass().getMethod(method, types);
            m.invoke(target, args);
        } catch (Throwable ignored) {
        }
    }

    public static Object invokeFirst(Object target, String[] names, Class<?>[] types, Object... args) {
        for (String name : names) {
            try {
                return invokeRequired(target, name, types, args);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public static boolean invokeAnyOneArg(Object target, String[] names, Object arg) {
        if (target == null || arg == null) {
            return false;
        }
        Set<String> allowed = new LinkedHashSet<String>(Arrays.asList(names));
        for (Method method : target.getClass().getMethods()) {
            if (tryInvokeAllowedOneArg(method, target, allowed, arg)) return true;
        }
        for (Method method : target.getClass().getDeclaredMethods()) {
            if (tryInvokeAllowedOneArg(method, target, allowed, arg)) return true;
        }
        return false;
    }

    private static boolean tryInvokeAllowedOneArg(Method method, Object target, Set<String> allowed, Object arg) {
        try {
            if (!allowed.contains(method.getName())) return false;
            Class<?>[] types = method.getParameterTypes();
            if (types.length == 1 && types[0].isAssignableFrom(arg.getClass())) {
                method.setAccessible(true);
                method.invoke(target, arg);
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static boolean tryInvokeOneArg(Method method, Object target, String name, Object arg) {
        try {
            if (!method.getName().equals(name)) return false;
            Class<?>[] types = method.getParameterTypes();
            if (types.length == 1 && types[0].isAssignableFrom(arg.getClass())) {
                method.setAccessible(true);
                method.invoke(target, arg);
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static List<Method> allMethods(Class<?> clazz) {
        List<Method> methods = new ArrayList<Method>();
        Class<?> c = clazz;
        while (c != null) {
            methods.addAll(Arrays.asList(c.getDeclaredMethods()));
            c = c.getSuperclass();
        }
        methods.addAll(Arrays.asList(clazz.getMethods()));
        return methods;
    }

    public static Class<?> firstClass(String... names) throws ClassNotFoundException {
        ClassNotFoundException last = null;
        for (String name : names) {
            try {
                return Class.forName(name);
            } catch (ClassNotFoundException ex) {
                last = ex;
            }
        }
        throw last == null ? new ClassNotFoundException("missing class") : last;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Object enumOrField(Class<?> clazz, String obfField, String enumName) throws Exception {
        try {
            Field field = clazz.getField(obfField);
            field.setAccessible(true);
            return field.get(null);
        } catch (Throwable ignored) {
        }
        if (clazz.isEnum()) {
            return Enum.valueOf((Class<? extends Enum>) clazz.asSubclass(Enum.class), enumName);
        }
        Field field = clazz.getDeclaredField(enumName);
        field.setAccessible(true);
        return field.get(null);
    }

    public static void setFirstFieldAssignable(Object target, Class<?> type, Object value) {
        Class<?> clazz = target.getClass();
        while (clazz != null) {
            for (Field field : clazz.getDeclaredFields()) {
                try {
                    if (type.isAssignableFrom(field.getType())) {
                        field.setAccessible(true);
                        field.set(target, value);
                        return;
                    }
                } catch (Throwable ignored) {
                }
            }
            clazz = clazz.getSuperclass();
        }
    }

    public static Object getFieldAssignable(Object target, String... classNames) {
        if (target == null) return null;
        List<Class<?>> wanted = new ArrayList<Class<?>>();
        for (String name : classNames) {
            try {
                wanted.add(Class.forName(name));
            } catch (Throwable ignored) {
            }
        }
        Class<?> clazz = target.getClass();
        while (clazz != null) {
            for (Field field : clazz.getDeclaredFields()) {
                try {
                    field.setAccessible(true);
                    Object value = field.get(target);
                    if (value == null) continue;
                    for (Class<?> type : wanted) {
                        if (type.isInstance(value)) return value;
                    }
                } catch (Throwable ignored) {
                }
            }
            clazz = clazz.getSuperclass();
        }
        return null;
    }

    public static void setFloatFieldIfExists(Object target, String name, float value) {
        if (target == null) return;
        Class<?> clazz = target.getClass();
        while (clazz != null) {
            try {
                Field field = clazz.getDeclaredField(name);
                if (field.getType() == float.class || field.getType() == Float.class) {
                    field.setAccessible(true);
                    field.set(target, value);
                    return;
                }
            } catch (Throwable ignored) {
            }
            clazz = clazz.getSuperclass();
        }
    }

    public static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        if (type == char.class) return (char) 0;
        return null;
    }

    public static double readDouble(Object target, String method) {
        try {
            return ((Number) invokeRequired(target, method, new Class[]{}, new Object[]{})).doubleValue();
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    public static float readFloat(Object target, String method) {
        try {
            return ((Number) invokeRequired(target, method, new Class[]{}, new Object[]{})).floatValue();
        } catch (Throwable ignored) {
            return 0.0f;
        }
    }

    public static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    public static UUID uuidOf(Object entity) {
        try {
            Object value = entity.getClass().getMethod("getUniqueId").invoke(entity);
            if (value instanceof UUID) {
                return (UUID) value;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean accepts(Class<?>[] types, Object[] args) {
        for (int i = 0; i < types.length; i++) {
            if (args[i] == null) continue;
            Class<?> want = wrap(types[i]);
            Class<?> got = wrap(args[i].getClass());
            if (!want.isAssignableFrom(got)) return false;
        }
        return true;
    }

    private static Class<?> wrap(Class<?> type) {
        if (!type.isPrimitive()) return type;
        if (type == int.class) return Integer.class;
        if (type == long.class) return Long.class;
        if (type == double.class) return Double.class;
        if (type == float.class) return Float.class;
        if (type == boolean.class) return Boolean.class;
        if (type == byte.class) return Byte.class;
        if (type == short.class) return Short.class;
        if (type == char.class) return Character.class;
        return type;
    }
}
