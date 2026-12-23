package com.dawsoncodes.rug.fakeplayer;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.util.Items;
import com.dawsoncodes.rug.util.Sounds;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Death and leaving. The server runs the whole vanilla death (totem, message,
 * drops); Rug only applies its rules on top and then makes the bot leave, since
 * nobody is there to press the respawn button.
 */
public final class FakePlayerLifecycle {

    private final Rug plugin;

    public FakePlayerLifecycle(Rug plugin) {
        this.plugin = plugin;
    }

    public void onDeath(FakePlayerHandle handle, PlayerDeathEvent event) {
        handle.dying = true;
        if (handle.killedByCommand) {
            event.deathMessage(Component.translatable("death.attack.generic", handle.player.displayName()));
        }
        if (!plugin.rules().bool("broadcastDeaths")) event.deathMessage(null);

        if (event.getKeepInventory() || plugin.rules().bool("keepInventory")) {
            event.getDrops().clear();
            event.setKeepInventory(true);
            plugin.registry().keepInventory(handle.name, handle.player.getInventory().getContents());
        } else {
            event.getDrops().removeIf(Items::isPlaceholder);
        }
        plugin.editor().close(handle);
        playDeathSound();
    }

    /** The one place a player fake stops being tracked, however it left. */
    public void onQuit(FakePlayerHandle handle, PlayerQuitEvent event) {
        if (handle.quiet || !plugin.rules().bool("sendQuitMessage")) event.quitMessage(null);
        plugin.editor().close(handle);
        plugin.registry().untrack(handle);
    }

    /** The visual backend's hitbox died. */
    public void onHitboxDeath(EntityDeathEvent event) {
        event.getDrops().clear();
        event.setDroppedExp(0);
        for (FakePlayerHandle handle : plugin.registry().handles()) {
            if (event.getEntity().getUniqueId().equals(handle.hitboxId)) {
                killVisual(handle, event.getEntity().getKiller());
                return;
            }
        }
    }

    void killVisual(FakePlayerHandle handle, LivingEntity killer) {
        plugin.registry().untrack(handle);
        FakeTags.removeVisualParts(handle.name);
        if (plugin.rules().bool("broadcastDeaths")) {
            Component name = Component.text(handle.name);
            Bukkit.broadcast(killer == null
                    ? Component.translatable("death.attack.generic", name)
                    : Component.translatable("death.attack.player", name,
                            killer instanceof Player player ? player.displayName() : killer.name()));
        }
        playDeathSound();
        broadcastVisualQuit(handle);
    }

    void broadcastVisualQuit(FakePlayerHandle handle) {
        if (handle.quiet || !plugin.rules().bool("sendQuitMessage")) return;
        Bukkit.broadcast(Component.translatable("multiplayer.player.left", NamedTextColor.YELLOW, Component.text(handle.name)));
    }

    private void playDeathSound() {
        Sounds.playToAll(plugin.rules().text("deathAlertSound"));
    }
}
