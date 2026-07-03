package com.dawsoncodes.rug.fakeplayer;

import com.dawsoncodes.rug.util.Names;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The session-scoped registry of tracked fake players and learned name suggestions. */
public final class FakePlayerRegistry {

    private final Map<String, FakePlayerHandle> tracked = new LinkedHashMap<String, FakePlayerHandle>();
    private final Set<String> learnedNames = new LinkedHashSet<String>();

    public void track(FakePlayerHandle handle) {
        tracked.put(Names.key(handle.name), handle);
    }

    public FakePlayerHandle get(String rawName) {
        return tracked.get(Names.key(rawName));
    }

    public void untrack(String rawName) {
        tracked.remove(Names.key(rawName));
    }

    public void clear() {
        tracked.clear();
    }

    public boolean isEmpty() {
        return tracked.isEmpty();
    }

    public int size() {
        return tracked.size();
    }

    public Collection<FakePlayerHandle> handles() {
        return new ArrayList<FakePlayerHandle>(tracked.values());
    }

    public List<String> names() {
        List<String> names = new ArrayList<String>();
        for (FakePlayerHandle handle : tracked.values()) {
            names.add(handle.name);
        }
        return names;
    }

    public void learnName(String rawName) {
        String clean = Names.sanitize(rawName);
        learnedNames.add(clean);
        if (learnedNames.size() > 80) {
            String first = learnedNames.iterator().next();
            learnedNames.remove(first);
        }
    }

    /** Names offered by tab completion: tracked fakes, online players, learned, defaults. */
    public List<String> suggestableNames() {
        List<String> out = new ArrayList<String>();
        out.addAll(names());
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                out.add(player.getName());
            } catch (Throwable ignored) {
            }
        }
        out.addAll(learnedNames);
        out.addAll(Names.DEFAULT_NAME_SUGGESTIONS);
        return out;
    }
}
