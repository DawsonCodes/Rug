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

    public static void later(Runnable runnable, long delayTicks) {
        try {
            plugin.getServer().getScheduler().runTaskLater(plugin, runnable, delayTicks);
        } catch (Throwable ignored) {
            if (delayTicks <= 0L) {
                runnable.run();
            }
        }
    }

    public static void timer(Runnable runnable, long delayTicks, long periodTicks) {
        try {
            plugin.getServer().getScheduler().runTaskTimer(plugin, runnable, delayTicks, periodTicks);
        } catch (Throwable ignored) {
        }
    }
}
