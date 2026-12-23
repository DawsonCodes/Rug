package com.dawsoncodes.rug.skin;

import com.dawsoncodes.rug.fakeplayer.FakeTags;
import com.dawsoncodes.rug.util.Names;
import com.dawsoncodes.rug.util.Scheduler;
import com.dawsoncodes.rug.util.Text;
import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Skin lookups with a session cache: an online player's own skin first, then
 * Mojang. Web requests never run on the server thread, and failures are cached
 * briefly so rate limits are respected.
 */
public final class SkinManager implements AutoCloseable {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final long KEEP_FOUND_MS = Duration.ofHours(1).toMillis();
    private static final long KEEP_MISSING_MS = Duration.ofMinutes(10).toMillis();
    private static final long KEEP_ERROR_MS = Duration.ofMinutes(1).toMillis();

    private record Cached(SkinResult result, long expiresAt) {
    }

    private String nameEndpoint = "https://api.mojang.com/users/profiles/minecraft/";
    private String profileEndpoint = "https://sessionserver.mojang.com/session/minecraft/profile/";

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    private final String userAgent;
    // Both maps are only touched on the server thread.
    private final Map<String, Cached> cache = new HashMap<>();
    private final Map<String, List<Consumer<SkinResult>>> waiting = new HashMap<>();

    public SkinManager(String version) {
        this.userAgent = "Rug/" + version;
    }

    /** A skin that is available right now, or null if it needs a web lookup. */
    public SkinResult known(String skinName) {
        String name = Names.sanitize(skinName);
        Player online = Names.findOnlineIgnoreCase(name);
        if (online != null && !FakeTags.isFakePlayer(online)) {
            for (ProfileProperty property : online.getPlayerProfile().getProperties()) {
                if (property.getName().equals("textures")) return SkinResult.ok(online.getName(), "online player", property);
            }
        }
        Cached cached = cache.get(Names.key(name));
        if (cached == null) return null;
        if (cached.expiresAt > System.currentTimeMillis()) return cached.result;
        cache.remove(Names.key(name));
        return null;
    }

    /** Finds a skin and hands it to the callback on the server thread. */
    public void lookup(String skinName, Consumer<SkinResult> callback) {
        SkinResult known = known(skinName);
        if (known != null) {
            callback.accept(known);
            return;
        }
        String name = Names.sanitize(skinName);
        String key = Names.key(name);
        List<Consumer<SkinResult>> others = waiting.get(key);
        if (others != null) {
            others.add(callback);
            return;
        }
        waiting.put(key, new ArrayList<>(List.of(callback)));
        fetch(name)
                .exceptionally(failure -> new Cached(SkinResult.fail(name, "Mojang", Text.rootMessage(failure)), expiry(KEEP_ERROR_MS)))
                .thenAccept(fetched -> Scheduler.later(() -> {
                    cache.put(key, fetched);
                    waiting.remove(key).forEach(each -> each.accept(fetched.result));
                }, 0L));
    }

    private CompletableFuture<Cached> fetch(String name) {
        return get(nameEndpoint + name).thenCompose(account -> {
            if (account == null) return missing(name, "no such account");
            String canonicalName = account.get("name").getAsString();
            return get(profileEndpoint + account.get("id").getAsString() + "?unsigned=false").thenCompose(profile -> {
                if (profile != null) {
                    for (JsonElement element : profile.getAsJsonArray("properties")) {
                        JsonObject property = element.getAsJsonObject();
                        if (!property.get("name").getAsString().equals("textures")) continue;
                        String signature = property.has("signature") ? property.get("signature").getAsString() : null;
                        return CompletableFuture.completedFuture(new Cached(SkinResult.ok(canonicalName, "Mojang",
                                new ProfileProperty("textures", property.get("value").getAsString(), signature)), expiry(KEEP_FOUND_MS)));
                    }
                }
                return missing(canonicalName, "account has no skin");
            });
        });
    }

    private static CompletableFuture<Cached> missing(String name, String reason) {
        return CompletableFuture.completedFuture(new Cached(SkinResult.fail(name, "Mojang", reason), expiry(KEEP_MISSING_MS)));
    }

    private static long expiry(long keepMillis) {
        return System.currentTimeMillis() + keepMillis;
    }

    /** Fetches a JSON object, or null when the server says there is none. */
    private CompletableFuture<JsonObject> get(String url) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT).header("User-Agent", userAgent).build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(response -> switch (response.statusCode()) {
            case 200 -> JsonParser.parseString(response.body()).getAsJsonObject();
            case 204, 404 -> null;
            case 429 -> throw new IllegalStateException("rate limited, try again in a minute");
            default -> throw new IllegalStateException("HTTP " + response.statusCode());
        });
    }

    /** Puts a resolved skin on a player head item. */
    public static void applyToHead(ItemStack head, SkinResult skin) {
        PlayerProfile profile = Bukkit.createProfile(Names.fakeUuid(skin.name), skin.name);
        profile.setProperty(skin.property());
        head.editMeta(SkullMeta.class, meta -> meta.setPlayerProfile(profile));
    }

    @Override
    public void close() {
        http.shutdownNow();
    }
}
