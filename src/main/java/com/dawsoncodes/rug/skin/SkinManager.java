package com.dawsoncodes.rug.skin;

import com.dawsoncodes.rug.nms.ReflectionUtil;
import com.dawsoncodes.rug.util.Names;
import com.dawsoncodes.rug.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Skin/profile lookups with a session cache: online player profile first, then
 * Paper's offline profile, then the Mojang session servers. Failures are cached
 * briefly so rate limits never spam the log.
 */
public final class SkinManager {

    private static final long CACHE_OK_MS = 60L * 60L * 1000L;
    private static final long CACHE_FAIL_MS = 10L * 60L * 1000L;

    private final JavaPlugin plugin;
    private final Map<String, SkinResult> cache = new LinkedHashMap<String, SkinResult>();
    private final Map<String, Long> cacheTime = new LinkedHashMap<String, Long>();
    private final String userAgent;

    public SkinManager(JavaPlugin plugin, String version) {
        this.plugin = plugin;
        this.userAgent = "Rug/" + version;
    }

    /** Canonicalizes a requested skin name via online players, then Mojang. */
    public String resolveSkinName(String requested) {
        String cleaned = Names.sanitize(requested);
        Player online = Names.findOnlineIgnoreCase(cleaned);
        if (online != null) {
            return Names.sanitize(online.getName());
        }
        String mojang = lookupMojangProfileName(cleaned);
        return mojang == null ? cleaned : Names.sanitize(mojang);
    }

    public SkinResult resolveProfile(String skinName) {
        String clean = Names.sanitize(skinName);
        SkinResult cached = cachedSkin(clean);
        if (cached != null) return cached;

        SkinResult online = fetchOnlineSkin(clean);
        if (online.hasTexture()) return cacheSkin(clean, online);

        SkinResult paper = fetchPaperSkin(clean);
        if (paper.hasTexture()) return cacheSkin(clean, paper);

        SkinResult mojang = fetchMojangSkinResult(clean);
        if (mojang.hasTexture()) return cacheSkin(clean, mojang);

        SkinResult failed = paper.error != null && !paper.error.isEmpty() ? paper : mojang;
        return cacheSkin(clean, failed);
    }

    private SkinResult cachedSkin(String skinName) {
        String key = Names.key(skinName);
        SkinResult result = cache.get(key);
        Long time = cacheTime.get(key);
        if (result == null || time == null) return null;
        long age = System.currentTimeMillis() - time.longValue();
        long ttl = result.hasTexture() ? CACHE_OK_MS : CACHE_FAIL_MS;
        if (age > ttl) {
            cache.remove(key);
            cacheTime.remove(key);
            return null;
        }
        return result;
    }

    private SkinResult cacheSkin(String skinName, SkinResult result) {
        String key = Names.key(skinName);
        cache.put(key, result);
        cacheTime.put(key, System.currentTimeMillis());
        return result;
    }

    // ---------------------------------------------------------------- fetches

    private SkinResult fetchOnlineSkin(String skinName) {
        try {
            Player online = Names.findOnlineIgnoreCase(skinName);
            if (online == null) return SkinResult.fail(skinName, "online", "not online");
            Object paperProfile = ReflectionUtil.invokeFlexible(online, "getPlayerProfile");
            SkinResult paper = skinFromPaperProfile(paperProfile, online.getName(), "online-player-profile");
            if (paper.hasTexture()) return paper;
            Object gameProfile = findGameProfile(online);
            if (gameProfile == null) {
                Object handle = ReflectionUtil.invokeFirst(online, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
                gameProfile = findGameProfile(handle);
            }
            if (gameProfile != null) {
                SkinResult game = skinFromGameProfile(gameProfile, online.getName(), "online-gameprofile");
                if (game.hasTexture()) return game;
            }
            return SkinResult.fail(skinName, "online", "online profile had no textures");
        } catch (Throwable throwable) {
            return SkinResult.fail(skinName, "online", Text.rootMessage(throwable));
        }
    }

    private SkinResult skinFromGameProfile(Object profile, String skinName, String source) {
        try {
            Object props = profileProperties(profile);
            if (props == null) return SkinResult.fail(skinName, source, "no properties map");
            Object textures = ReflectionUtil.invokeFlexible(props, "get", "textures");
            if (textures instanceof Iterable) {
                for (Object prop : (Iterable<?>) textures) {
                    String value = ReflectionUtil.stringValue(ReflectionUtil.invokeFlexible(prop, "value"));
                    if (value == null) value = ReflectionUtil.stringValue(ReflectionUtil.invokeFlexible(prop, "getValue"));
                    String signature = null;
                    try {
                        signature = ReflectionUtil.stringValue(ReflectionUtil.invokeFlexible(prop, "signature"));
                    } catch (Throwable ignored) {
                    }
                    if (signature == null) {
                        try {
                            signature = ReflectionUtil.stringValue(ReflectionUtil.invokeFlexible(prop, "getSignature"));
                        } catch (Throwable ignored) {
                        }
                    }
                    if (value != null && !value.isEmpty()) return SkinResult.ok(skinName, source, value, signature);
                }
            }
        } catch (Throwable ignored) {
        }
        return SkinResult.fail(skinName, source, "no textures property found");
    }

    private SkinResult fetchPaperSkin(String skinName) {
        try {
            Object offline = ReflectionUtil.invokeStaticFlexible(Bukkit.class, "getOfflinePlayer", skinName);
            if (offline == null) return SkinResult.fail(skinName, "paper", "Bukkit.getOfflinePlayer returned null");
            Object profile = ReflectionUtil.invokeFlexible(offline, "getPlayerProfile");
            if (profile == null) return SkinResult.fail(skinName, "paper", "OfflinePlayer profile unavailable");
            Object completed = profile;
            try {
                Object completeResult = ReflectionUtil.invokeFlexible(profile, "complete");
                if (completeResult instanceof Boolean && !((Boolean) completeResult).booleanValue()) {
                    return SkinResult.fail(skinName, "paper", "profile.complete returned false");
                }
            } catch (Throwable ignored) {
                Object future = ReflectionUtil.invokeFlexible(profile, "update");
                if (future != null) {
                    completed = ReflectionUtil.invokeFlexible(future, "get");
                }
            }
            if (completed == null) completed = profile;
            SkinResult result = skinFromPaperProfile(completed, skinName, "paper-profile");
            if (result.hasTexture()) return result;
            return SkinResult.fail(skinName, "paper", "profile had no textures property");
        } catch (Throwable throwable) {
            return SkinResult.fail(skinName, "paper", Text.rootMessage(throwable));
        }
    }

    private SkinResult skinFromPaperProfile(Object profile, String skinName, String source) {
        try {
            Object props = profileProperties(profile);
            if (props instanceof Iterable) {
                for (Object prop : (Iterable<?>) props) {
                    String propName = ReflectionUtil.stringValue(ReflectionUtil.invokeFlexible(prop, "getName"));
                    if (!"textures".equals(propName)) continue;
                    String value = ReflectionUtil.stringValue(ReflectionUtil.invokeFlexible(prop, "getValue"));
                    String signature = ReflectionUtil.stringValue(ReflectionUtil.invokeFlexible(prop, "getSignature"));
                    if (value != null && !value.isEmpty()) {
                        return SkinResult.ok(skinName, source, value, signature);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return SkinResult.fail(skinName, source, "no textures property found");
    }

    private SkinResult fetchMojangSkinResult(String skinName) {
        try {
            String profileJson = httpGet("https://api.mojang.com/users/profiles/minecraft/" + Names.sanitize(skinName));
            String id = jsonValue(profileJson, "id");
            String canonicalName = jsonValue(profileJson, "name");
            if (id == null || id.isEmpty()) {
                return SkinResult.fail(skinName, "mojang", "UUID lookup returned no id");
            }
            String sessionJson = httpGet("https://sessionserver.mojang.com/session/minecraft/profile/" + id + "?unsigned=false");
            String value = jsonValue(sessionJson, "value");
            String signature = jsonValue(sessionJson, "signature");
            if (value == null || value.isEmpty()) {
                return SkinResult.fail(skinName, "mojang", "session profile returned no textures value");
            }
            return SkinResult.ok(canonicalName == null ? skinName : canonicalName, "mojang-session", value, signature);
        } catch (Throwable throwable) {
            return SkinResult.fail(skinName, "mojang", Text.rootMessage(throwable));
        }
    }

    public String lookupMojangProfileName(String skinName) {
        try {
            String profileJson = httpGet("https://api.mojang.com/users/profiles/minecraft/" + Names.sanitize(skinName));
            String canonical = jsonValue(profileJson, "name");
            return canonical == null || canonical.isEmpty() ? null : canonical;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String httpGet(String urlText) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(urlText).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setRequestProperty("User-Agent", userAgent);
        int code = connection.getResponseCode();
        if (code == 429) {
            // Mojang/Paper rate limit. Keep this quiet and let callers fall back
            // to the session cache or the default skin instead of spamming logs.
            throw new IllegalStateException("rate limited (HTTP 429)");
        }
        if (code < 200 || code >= 300) {
            throw new IllegalStateException("HTTP " + code + " from " + urlText);
        }
        BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8));
        StringBuilder builder = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            builder.append(line);
        }
        reader.close();
        return builder.toString();
    }

    private String jsonValue(String json, String key) {
        if (json == null) return null;
        Matcher matcher = Pattern.compile("\\\"" + Pattern.quote(key) + "\\\"\\s*:\\s*\\\"([^\\\"]*)\\\"").matcher(json);
        return matcher.find() ? matcher.group(1) : null;
    }

    // ----------------------------------------------------- profile mutations

    /** Copies the resolved texture (or an online/Mojang lookup) into a GameProfile. */
    public void copySkinProfile(Object targetProfile, String skinName, SkinResult skin) {
        boolean copied = false;
        if (skin != null && skin.hasTexture()) {
            copied = putTextureProperty(targetProfile, skin.value, skin.signature);
        }
        if (!copied) {
            copied = copyOnlinePlayerSkin(targetProfile, skinName);
        }
        if (!copied) {
            SkinResult mojang = fetchMojangSkinResult(skinName);
            if (mojang.hasTexture()) {
                copied = putTextureProperty(targetProfile, mojang.value, mojang.signature);
            }
        }
        if (!copied) {
            plugin.getLogger().fine("No skin textures found for " + skinName + "; using default skin.");
        }
    }

    private boolean putTextureProperty(Object targetProfile, String value, String signature) {
        try {
            if (value == null || value.isEmpty()) return false;
            Class<?> propertyClass = Class.forName("com.mojang.authlib.properties.Property");
            Object property;
            try {
                Constructor<?> ctor = propertyClass.getConstructor(String.class, String.class, String.class);
                property = ctor.newInstance("textures", value, signature);
            } catch (Throwable ignored) {
                Constructor<?> ctor = propertyClass.getConstructor(String.class, String.class);
                property = ctor.newInstance("textures", value);
            }
            Object targetProps = profileProperties(targetProfile);
            if (targetProps == null) return false;
            clearTextureProperties(targetProps);
            return flexiblePutProperty(targetProps, property);
        } catch (Throwable throwable) {
            plugin.getLogger().fine("Could not put skin texture into GameProfile: " + Text.rootMessage(throwable));
            return false;
        }
    }

    private boolean copyOnlinePlayerSkin(Object targetProfile, String skinName) {
        try {
            Player online = Names.findOnlineIgnoreCase(skinName);
            if (online == null) {
                return false;
            }
            Object sourceProfile = findGameProfile(online);
            if (sourceProfile == null) {
                Object handle = ReflectionUtil.invokeFirst(online, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
                sourceProfile = findGameProfile(handle);
            }
            if (sourceProfile == null) {
                return false;
            }
            Object sourceProps = profileProperties(sourceProfile);
            Object targetProps = profileProperties(targetProfile);
            Object textures = ReflectionUtil.invokeFlexible(sourceProps, "get", "textures");
            boolean any = false;
            if (textures instanceof Iterable) {
                clearTextureProperties(targetProps);
                for (Object property : (Iterable<?>) textures) {
                    any = flexiblePutProperty(targetProps, property) || any;
                }
            }
            return any;
        } catch (Throwable throwable) {
            return false;
        }
    }

    public Object findGameProfile(Object source) {
        if (source == null) return null;
        try {
            Class<?> profileClass = Class.forName("com.mojang.authlib.GameProfile");
            if (profileClass.isInstance(source)) return source;
            Class<?> clazz = source.getClass();
            while (clazz != null) {
                for (Method method : clazz.getDeclaredMethods()) {
                    try {
                        if (method.getParameterTypes().length == 0 && profileClass.isAssignableFrom(method.getReturnType())) {
                            method.setAccessible(true);
                            Object value = method.invoke(source);
                            if (profileClass.isInstance(value)) return value;
                        }
                    } catch (Throwable ignored) {
                    }
                }
                for (Field field : clazz.getDeclaredFields()) {
                    try {
                        if (profileClass.isAssignableFrom(field.getType())) {
                            field.setAccessible(true);
                            Object value = field.get(source);
                            if (profileClass.isInstance(value)) return value;
                        }
                    } catch (Throwable ignored) {
                    }
                }
                clazz = clazz.getSuperclass();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private Object profileProperties(Object profile) {
        if (profile == null) return null;
        try {
            return ReflectionUtil.invokeFlexible(profile, "getProperties");
        } catch (Throwable ignored) {
        }
        try {
            return ReflectionUtil.invokeFlexible(profile, "properties");
        } catch (Throwable ignored) {
        }
        try {
            Field field = profile.getClass().getDeclaredField("properties");
            field.setAccessible(true);
            return field.get(profile);
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void clearTextureProperties(Object props) {
        try {
            Object values = ReflectionUtil.invokeFlexible(props, "removeAll", "textures");
            if (values != null) return;
        } catch (Throwable ignored) {
        }
        try {
            ReflectionUtil.invokeFlexible(props, "remove", "textures");
        } catch (Throwable ignored) {
        }
    }

    private boolean flexiblePutProperty(Object propertyMap, Object property) {
        try {
            for (Method method : ReflectionUtil.allMethods(propertyMap.getClass())) {
                if (!"put".equals(method.getName()) || method.getParameterTypes().length != 2) continue;
                Class<?>[] types = method.getParameterTypes();
                if (!types[0].isAssignableFrom(String.class) && types[0] != Object.class && types[0] != CharSequence.class) continue;
                if (!types[1].isInstance(property) && types[1] != Object.class) continue;
                method.setAccessible(true);
                Object result = method.invoke(propertyMap, "textures", property);
                return !(result instanceof Boolean) || ((Boolean) result).booleanValue();
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** Applies the resolved texture to a spawned fake's Paper profile so tab/skin match. */
    public void applyPaperSkinToBukkitPlayer(Object bukkitPlayer, String skinName, SkinResult skin) {
        if (bukkitPlayer == null || skin == null || !skin.hasTexture()) return;
        try {
            Object playerProfile = ReflectionUtil.invokeFlexible(bukkitPlayer, "getPlayerProfile");
            if (playerProfile == null) return;
            addPaperProfileProperty(playerProfile, skin.value, skin.signature);
            ReflectionUtil.invokeFlexible(bukkitPlayer, "setPlayerProfile", playerProfile);
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public boolean addPaperProfileProperty(Object playerProfile, String value, String signature) {
        try {
            Class<?> profilePropertyClass = Class.forName("com.destroystokyo.paper.profile.ProfileProperty");
            Object property;
            try {
                Constructor<?> ctor = profilePropertyClass.getConstructor(String.class, String.class, String.class);
                property = ctor.newInstance("textures", value, signature);
            } catch (Throwable ignored) {
                Constructor<?> ctor = profilePropertyClass.getConstructor(String.class, String.class);
                property = ctor.newInstance("textures", value);
            }
            Object props = profileProperties(playerProfile);
            if (props instanceof Collection) {
                Collection collection = (Collection) props;
                List<Object> remove = new ArrayList<Object>();
                for (Object existing : collection) {
                    try {
                        if ("textures".equals(ReflectionUtil.stringValue(ReflectionUtil.invokeFlexible(existing, "getName")))) {
                            remove.add(existing);
                        }
                    } catch (Throwable ignored) {
                    }
                }
                collection.removeAll(remove);
                collection.add(property);
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** Writes the resolved skin texture onto a PLAYER_HEAD item via its Paper profile. */
    public boolean applyHeadTexture(ItemStack headItem, String skinName, SkinResult skin) {
        try {
            ItemMeta meta = headItem.getItemMeta();
            if (meta == null) return false;
            UUID id = UUID.nameUUIDFromBytes(("RugHead:" + Names.sanitize(skinName)).getBytes(StandardCharsets.UTF_8));
            Object profile = ReflectionUtil.invokeStaticFlexible(Bukkit.class, "createProfile", id, Names.sanitize(skinName));
            if (profile == null) return false;
            if (!addPaperProfileProperty(profile, skin.value, skin.signature)) {
                return false;
            }
            // SkullMeta#setPlayerProfile(PlayerProfile) on Paper.
            ReflectionUtil.invokeFlexible(meta, "setPlayerProfile", profile);
            headItem.setItemMeta(meta);
            return true;
        } catch (Throwable throwable) {
            return false;
        }
    }
}
