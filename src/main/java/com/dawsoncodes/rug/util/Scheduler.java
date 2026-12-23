package com.dawsoncodes.rug.util;

import org.bukkit.plugin.Plugin;

/** Tiny wrapper around the Bukkit scheduler so callers don't need the plugin instance. */
public final class Scheduler {

    private static Plugin plugin;

    private Scheduler() {
    }

    public static void init(Plugin owner) {
        plugin = owner;
    }

    /** Runs on the server thread after the delay; ignored once the plugin is disabled. */
    public static void later(Runnable runnable, long delayTicks) {
        if (plugin.isEnabled()) plugin.getServer().getScheduler().runTaskLater(plugin, runnable, delayTicks);
    }

    public static void timer(Runnable runnable, long delayTicks, long periodTicks) {
        plugin.getServer().getScheduler().runTaskTimer(plugin, runnable, delayTicks, periodTicks);
    }
}
