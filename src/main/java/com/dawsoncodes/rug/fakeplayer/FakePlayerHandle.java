package com.dawsoncodes.rug.fakeplayer;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.UUID;

/** Tracked state for one Rug fake player (either backend). */
public final class FakePlayerHandle {

    public final String name;
    /** The real server-side player; null on the visual backend. */
    public final Player player;
    /** Armor stand and hidden hitbox; null on the NMS backend. */
    public final UUID visualId;
    public final UUID hitboxId;

    public String skinName;

    /** Knockback to apply on the next player tick. */
    Vector pendingVelocity;
    /** Died this tick; it leaves the server on the next one. */
    boolean dying;
    /** Killed by command, so the death message is the plain "<name> died". */
    boolean killedByCommand;
    /** Leave without a chat line. */
    boolean quiet;
    /** A failing player tick is logged once, not twenty times a second. */
    boolean tickFailureLogged;

    private FakePlayerHandle(String name, String skinName, Player player, UUID visualId, UUID hitboxId) {
        this.name = name;
        this.skinName = skinName;
        this.player = player;
        this.visualId = visualId;
        this.hitboxId = hitboxId;
    }

    static FakePlayerHandle nms(String name, String skinName, Player player) {
        return new FakePlayerHandle(name, skinName, player, null, null);
    }

    static FakePlayerHandle visual(String name, String skinName, Entity visual, Entity hitbox) {
        return new FakePlayerHandle(name, skinName, null,
                visual == null ? null : visual.getUniqueId(), hitbox == null ? null : hitbox.getUniqueId());
    }

    public boolean isNms() {
        return player != null;
    }

    public String backend() {
        return isNms() ? "nms" : "visual";
    }

    public Entity visual() {
        return visualId == null ? null : Bukkit.getEntity(visualId);
    }

    public Entity hitbox() {
        return hitboxId == null ? null : Bukkit.getEntity(hitboxId);
    }

    /** The entity that stands for this fake in the world, or null if unloaded. */
    public Entity body() {
        if (isNms()) return player;
        Entity hitbox = hitbox();
        return hitbox != null ? hitbox : visual();
    }

    public boolean isAlive() {
        if (dying) return false;
        Entity body = body();
        return body != null && !body.isDead();
    }

    public Location location() {
        Entity body = body();
        return body == null ? null : body.getLocation();
    }
}
