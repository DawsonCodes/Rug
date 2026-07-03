package com.dawsoncodes.rug.nms;

/** Outcome of an NMS fake-player spawn attempt. */
public final class NmsSpawnResult {

    public final boolean success;
    public final String message;
    public final Object nmsPlayer;
    public final Object bukkitPlayer;
    public final String bukkitClass;

    private NmsSpawnResult(boolean success, String message, Object nmsPlayer, Object bukkitPlayer, String bukkitClass) {
        this.success = success;
        this.message = message;
        this.nmsPlayer = nmsPlayer;
        this.bukkitPlayer = bukkitPlayer;
        this.bukkitClass = bukkitClass;
    }

    public static NmsSpawnResult ok(Object nmsPlayer, Object bukkitPlayer, String bukkitClass) {
        return new NmsSpawnResult(true, "ok", nmsPlayer, bukkitPlayer, bukkitClass);
    }

    public static NmsSpawnResult fail(String message) {
        return new NmsSpawnResult(false, message, null, null, "none");
    }
}
