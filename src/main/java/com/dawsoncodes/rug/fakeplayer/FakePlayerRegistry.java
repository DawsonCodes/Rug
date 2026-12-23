package com.dawsoncodes.rug.fakeplayer;

import com.dawsoncodes.rug.util.Names;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The session-scoped registry of tracked fake players and learned name suggestions. */
public final class FakePlayerRegistry {

    private static final int MAX_LEARNED_NAMES = 80;

    private final Map<String, FakePlayerHandle> tracked = new LinkedHashMap<>();
    private final Map<String, ItemStack[]> keptInventories = new HashMap<>();
    private final LinkedHashSet<String> learnedNames = new LinkedHashSet<>();

    public void track(FakePlayerHandle handle) {
        tracked.put(Names.key(handle.name), handle);
    }

    public FakePlayerHandle get(String rawName) {
        return tracked.get(Names.key(rawName));
    }

    /** The handle a player entity belongs to, or null for real players. */
    public FakePlayerHandle get(Entity entity) {
        if (!(entity instanceof Player player) || tracked.isEmpty()) return null;
        FakePlayerHandle handle = tracked.get(Names.key(player.getName()));
        return handle != null && handle.isNms() && handle.player.getUniqueId().equals(player.getUniqueId()) ? handle : null;
    }

    public void untrack(FakePlayerHandle handle) {
        tracked.remove(Names.key(handle.name), handle);
    }

    /** A copy, so callers may remove fakes while iterating. */
    public List<FakePlayerHandle> handles() {
        return new ArrayList<>(tracked.values());
    }

    public List<String> names() {
        return tracked.values().stream().map(handle -> handle.name).toList();
    }

    /** Holds a dead fake's items for its next spawn (keepInventory). */
    void keepInventory(String name, ItemStack[] contents) {
        keptInventories.put(Names.key(name), contents);
    }

    ItemStack[] takeKeptInventory(String name) {
        return keptInventories.remove(Names.key(name));
    }

    public void learnName(String rawName) {
        learnedNames.add(Names.sanitize(rawName));
        if (learnedNames.size() > MAX_LEARNED_NAMES) learnedNames.removeFirst();
    }

    /** Names offered by tab completion: tracked fakes, online players, learned, defaults. */
    public List<String> suggestableNames() {
        Set<String> out = new LinkedHashSet<>(names());
        for (Player player : Bukkit.getOnlinePlayers()) out.add(player.getName());
        out.addAll(learnedNames);
        out.addAll(Names.DEFAULT_NAME_SUGGESTIONS);
        return new ArrayList<>(out);
    }
}
