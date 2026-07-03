package com.dawsoncodes.rug.fakeplayer;

import java.util.UUID;

/** Tracked state for one Rug fake player (either backend). */
public final class FakePlayerHandle {

    public final String name;
    public final String skinName;
    public final UUID visualId;
    public final UUID hitboxId;
    public final long createdAtMillis;
    public final String backend;
    public final Object bukkitPlayer;
    public final Object nmsPlayer;

    // Lightweight physics state, only used for living NMS fakes.
    public double velocityY;
    public double fallDistance;
    /** Set just before Rug applies simulated fall damage so the death message can say "fell". */
    public boolean fallDamagePending;

    public FakePlayerHandle(String name, String skinName, UUID visualId, UUID hitboxId,
                            long createdAtMillis, String backend, Object bukkitPlayer, Object nmsPlayer) {
        this.name = name;
        this.skinName = skinName;
        this.visualId = visualId;
        this.hitboxId = hitboxId;
        this.createdAtMillis = createdAtMillis;
        this.backend = backend;
        this.bukkitPlayer = bukkitPlayer;
        this.nmsPlayer = nmsPlayer;
    }

    public boolean isNmsBackend() {
        return "nms".equalsIgnoreCase(backend);
    }
}
