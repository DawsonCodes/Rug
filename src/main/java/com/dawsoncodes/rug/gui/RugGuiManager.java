package com.dawsoncodes.rug.gui;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.command.HelpText;
import com.dawsoncodes.rug.fakeplayer.FakePlayerHandle;
import com.dawsoncodes.rug.rules.RuleManager;
import com.dawsoncodes.rug.util.Scheduler;
import com.dawsoncodes.rug.util.Sounds;
import com.dawsoncodes.rug.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** All chest-GUI pages except the inventory editor. */
public final class RugGuiManager implements Listener {

    private static final char C = Text.COLOR;
    private static final String PREFIX = Text.PREFIX;
    private static final int LIST_SIZE = 45;

    /** A page of buttons; each button carries its own click action. */
    private static final class Page extends RugMenu {
        private final Map<Integer, Runnable> actions = new HashMap<>();

        Page(int size, String title) {
            super(size, C + "6" + title);
            GuiItems.fill(getInventory());
        }

        void put(int slot, ItemStack item, Runnable action) {
            getInventory().setItem(slot, item);
            if (action != null) actions.put(slot, action);
        }
    }

    private final Rug plugin;

    public RugGuiManager(Rug plugin) {
        this.plugin = plugin;
    }

    /** Closes every open Rug menu. Without its listeners, buttons would be takeable. */
    public void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof RugMenu) player.closeInventory();
        }
    }

    // ----------------------------------------------------------------- clicks

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Page page)) return;
        event.setCancelled(true);
        Runnable action = page.actions.get(event.getRawSlot());
        if (action == null) return;
        // Opening another menu is only safe once this click is fully processed.
        Player player = (Player) event.getWhoClicked();
        Scheduler.later(() -> {
            if (player.getOpenInventory().getTopInventory().getHolder(false) == page) action.run();
        }, 1L);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Page) event.setCancelled(true);
    }

    // ------------------------------------------------------------------ pages

    public void openMain(Player player) {
        Page page = new Page(27, "Rug Control");
        page.put(10, GuiItems.button(Material.PLAYER_HEAD, C + "aFake Players",
                C + "7See, move, edit, and remove", C + "7your fake players."), () -> openPlayers(player, 0));
        page.put(12, GuiItems.button(Material.COMPASS, C + "eRules",
                C + "7Change how fake players behave."), () -> openRules(player));
        page.put(14, GuiItems.button(Material.NAME_TAG, C + "bSkin Tools",
                C + "7Test a skin lookup and", C + "7choose the skin layers."), () -> openSkin(player));
        page.put(16, GuiItems.button(Material.BARRIER, C + "cCleanup",
                C + "7Remove all fake players", C + "7and any leftovers."), () -> openCleanup(player));
        page.put(22, GuiItems.button(Material.BOOK, C + "6Help",
                C + "7Print the command list in chat."), () -> {
            player.closeInventory();
            HelpText.main(player);
        });
        player.openInventory(page.getInventory());
    }

    /** Fake-player list: each tracked fake is a clickable head. */
    public void openPlayers(Player player, int index) {
        List<FakePlayerHandle> handles = plugin.registry().handles();
        Page page = new Page(54, "Rug Fake Players");
        int first = index * LIST_SIZE;
        for (int slot = 0; slot < LIST_SIZE && first + slot < handles.size(); slot++) {
            FakePlayerHandle handle = handles.get(first + slot);
            List<String> lore = new ArrayList<>(status(handle));
            lore.add(C + "8Click to manage");
            page.put(slot, GuiItems.button(Material.PLAYER_HEAD, C + "a" + handle.name, lore), () -> openDetail(player, handle.name));
        }
        if (handles.isEmpty()) {
            page.put(22, GuiItems.button(Material.BARRIER, C + "7No fake players yet",
                    C + "8Use /rug player <name> spawn [skin]"), null);
        }
        if (index > 0) page.put(45, GuiItems.button(Material.ARROW, C + "ePrevious page"), () -> openPlayers(player, index - 1));
        if (first + LIST_SIZE < handles.size()) {
            page.put(53, GuiItems.button(Material.ARROW, C + "eNext page"), () -> openPlayers(player, index + 1));
        }
        page.put(49, back("Return to Rug Control."), () -> openMain(player));
        player.openInventory(page.getInventory());
    }

    private static List<String> status(FakePlayerHandle handle) {
        return List.of(
                C + "7State: " + (handle.isAlive() ? C + "aalive" : C + "cunloaded or leaving"),
                C + "7Backend: " + C + "f" + handle.backend(),
                C + "7Skin: " + C + "f" + handle.skinName,
                C + "7At: " + C + "f" + Text.describe(handle.location()));
    }

    /** Per-fake detail page. */
    public void openDetail(Player player, String name) {
        FakePlayerHandle handle = plugin.registry().get(name);
        if (handle == null) {
            openPlayers(player, 0);
            return;
        }
        Page page = new Page(27, "Rug Bot Details");
        page.put(4, GuiItems.button(Material.PLAYER_HEAD, C + "a" + name, status(handle)), null);
        page.put(10, GuiItems.button(Material.IRON_SWORD, C + "cKill", C + "7Dies, drops its items, and leaves."), ifMayUseBots(player, () -> {
            player.closeInventory();
            plugin.fakes().kill(player, name);
        }));
        page.put(11, GuiItems.button(Material.BARRIER, C + "cRemove", C + "7Leaves without dropping anything."), ifMayUseBots(player, () -> {
            plugin.fakes().removeByName(player, name);
            openPlayers(player, 0);
        }));
        page.put(12, GuiItems.button(Material.STICK, C + "eRefresh hand", C + "7Re-send its held item and armor."),
                ifMayUseBots(player, () -> plugin.fakes().refreshHand(player, name)));
        page.put(13, GuiItems.button(Material.CHEST, C + "bOpen inventory", C + "7Edit its items, armor, and off-hand."),
                ifMayUseBots(player, () -> plugin.editor().open(player, name)));
        page.put(14, GuiItems.button(Material.ENDER_PEARL, C + "aTeleport to it", C + "7Go to this fake player."), ifMayUseBots(player, () -> {
            Location at = handle.location();
            if (at == null) {
                plugin.fakes().requireAlive(player, name);
                return;
            }
            player.closeInventory();
            player.teleport(at);
        }));
        page.put(15, GuiItems.button(Material.ENDER_EYE, C + "aBring it here", C + "7Teleport it to you."),
                ifMayUseBots(player, () -> plugin.fakes().teleportToSender(player, name, false)));
        page.put(16, GuiItems.button(Material.NAME_TAG, C + "bChange skin", C + "7Use " + C + "f/rug player " + name + " skin <skinName>"), null);
        page.put(22, back("Back to the fake-player list."), () -> openPlayers(player, 0));
        player.openInventory(page.getInventory());
    }

    public void openRules(Player player) {
        Page page = new Page(54, "Rug Rules");
        rule(page, player, 10, "playerBackend", Material.COMPASS);
        rule(page, player, 11, "skinLayers", Material.PLAYER_HEAD);
        rule(page, player, 12, "broadcastDeaths", Material.BELL);
        rule(page, player, 13, "sendQuitMessage", Material.OAK_DOOR);
        rule(page, player, 14, "allowDuplicateOnlineNames", Material.NAME_TAG);
        rule(page, player, 15, "punchKnockback", Material.WIND_CHARGE);
        rule(page, player, 16, "deathAlertSound", Material.WITHER_SKELETON_SKULL);
        rule(page, player, 28, "hitboxEnabled", Material.IRON_SWORD);
        rule(page, player, 29, "hitboxInvisible", Material.GLASS);
        rule(page, player, 30, "hitboxFireProof", Material.LAVA_BUCKET);
        rule(page, player, 31, "playerHeadEnabled", Material.SKELETON_SKULL);
        rule(page, player, 32, "playerVisualEnabled", Material.ARMOR_STAND);
        rule(page, player, 33, "keepInventory", Material.CHEST);
        rule(page, player, 34, "verboseMessages", Material.PAPER);
        page.put(49, back("Return to Rug Control."), () -> openMain(player));
        player.openInventory(page.getInventory());
    }

    private void rule(Page page, Player player, int slot, String name, Material icon) {
        boolean isSound = name.equals("deathAlertSound");
        ItemStack button = GuiItems.button(icon, C + "e" + name,
                C + "7" + RuleManager.find(name).description(),
                C + "7Current: " + C + "f" + plugin.rules().text(name),
                C + "8Click to " + (isSound ? "choose a sound" : "change"));
        page.put(slot, button, isSound ? () -> openSounds(player) : ifMayChangeRules(player, () -> {
            plugin.rules().cycle(name);
            plugin.onRuleChanged(name);
            openRules(player);
        }));
    }

    /** Death-sound picker: choose any catalog sound for deathAlertSound. */
    public void openSounds(Player player) {
        Page page = new Page(54, "Rug Death Sound");
        String current = plugin.rules().text("deathAlertSound");
        int slot = 0;
        for (Sounds.SoundOption option : Sounds.DEATH_SOUNDS) {
            boolean selected = option.key().equals(current);
            ItemStack button = GuiItems.button(option.icon(), (selected ? C + "a" : C + "e") + option.label(),
                    selected ? C + "aSelected" : C + "8Click to select and preview");
            page.put(slot++, button, ifMayChangeRules(player, () -> {
                plugin.rules().set("deathAlertSound", option.key());
                Sounds.playTo(player, option.key());
                openSounds(player);
            }));
        }
        page.put(49, back("Return to the Rules page."), () -> openRules(player));
        player.openInventory(page.getInventory());
    }

    public void openSkin(Player player) {
        Page page = new Page(27, "Rug Skin Tools");
        page.put(11, GuiItems.button(Material.PLAYER_HEAD, C + "bCheck my skin", C + "7Test the skin lookup for your name."),
                () -> plugin.command().skincheck(player, player.getName()));
        page.put(13, GuiItems.button(Material.LEATHER_CHESTPLATE, C + "eSkin layers",
                C + "7Current: " + C + "f" + plugin.rules().text("skinLayers"), C + "8Click to change"), ifMayChangeRules(player, () -> {
            plugin.rules().cycle("skinLayers");
            plugin.onRuleChanged("skinLayers");
            openSkin(player);
        }));
        page.put(15, GuiItems.button(Material.NAME_TAG, C + "bChange a bot's skin",
                C + "7Use " + C + "f/rug player <name> skin <skinName>",
                C + "8Capes only show if that account has one."), null);
        page.put(22, back("Return to Rug Control."), () -> openMain(player));
        player.openInventory(page.getInventory());
    }

    public void openCleanup(Player player) {
        Page page = new Page(27, "Rug Cleanup");
        page.put(11, GuiItems.button(Material.TNT, C + "cRemove all fake players",
                C + "7Removes every tracked fake player."), ifMayUseBots(player, () -> plugin.fakes().removeAll(player)));
        page.put(15, GuiItems.button(Material.BARRIER, C + "cPurge",
                C + "7The same, plus anything stuck", C + "7or left over."), ifMayUseBots(player, () -> plugin.fakes().purge(player)));
        page.put(22, back("Return to Rug Control."), () -> openMain(player));
        player.openInventory(page.getInventory());
    }

    private static ItemStack back(String hint) {
        return GuiItems.button(Material.ARROW, C + "eBack", C + "7" + hint);
    }

    // ------------------------------------------------------------ permissions

    private static Runnable ifMayUseBots(Player player, Runnable action) {
        return ifAllowed(player, Rug.PERMISSION_PLAYER, action);
    }

    private static Runnable ifMayChangeRules(Player player, Runnable action) {
        return ifAllowed(player, Rug.PERMISSION_ADMIN, action);
    }

    private static Runnable ifAllowed(Player player, String permission, Runnable action) {
        return () -> {
            if (player.hasPermission(permission)) {
                action.run();
            } else {
                player.sendMessage(PREFIX + C + "cYou need the " + permission + " permission for that.");
            }
        };
    }
}
