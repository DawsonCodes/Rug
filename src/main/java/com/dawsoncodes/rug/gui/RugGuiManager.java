package com.dawsoncodes.rug.gui;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.fakeplayer.FakePlayerHandle;
import com.dawsoncodes.rug.rules.RuleManager;
import com.dawsoncodes.rug.skin.SkinResult;
import com.dawsoncodes.rug.util.Names;
import com.dawsoncodes.rug.util.Sounds;
import com.dawsoncodes.rug.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** All chest-GUI pages (except the inventory editor) and their click handling. */
public final class RugGuiManager implements Listener {

    private static final char C = Text.COLOR;
    private static final String PREFIX = Text.PREFIX;

    public static final String TITLE_MAIN = C + "6Rug Control";
    public static final String TITLE_RULES = C + "6Rug Rules";
    public static final String TITLE_PLAYERS = C + "6Rug Fake Players";
    public static final String TITLE_DETAIL = C + "6Rug Bot Details";
    public static final String TITLE_CLEANUP = C + "6Rug Cleanup";
    public static final String TITLE_SKIN = C + "6Rug Skin Tools";
    public static final String TITLE_SOUND = C + "6Rug Death Sound";

    private final Rug plugin;
    // Which fake player a viewer's detail page is bound to.
    private final Map<UUID, String> detailTarget = new LinkedHashMap<UUID, String>();

    public RugGuiManager(Rug plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ pages

    public void openMain(Player player) {
        try {
            Inventory inv = Bukkit.createInventory(null, 27, TITLE_MAIN);
            GuiItems.fill(inv);
            GuiItems.put(inv, 10, Material.PLAYER_HEAD, C + "aFake Players", Arrays.asList(
                    C + "7Click for the list of tracked",
                    C + "7fake players and their tools.",
                    C + "8Commands still work too."));
            GuiItems.put(inv, 12, Material.COMPASS, C + "eRules", Arrays.asList(
                    C + "7Click to open the toggle/settings menu.",
                    C + "8Good for non-command users."));
            GuiItems.put(inv, 14, Material.NAME_TAG, C + "bSkin / Profile Tools", Arrays.asList(
                    C + "7Click to test skin lookup for your name",
                    C + "7and see the current skin-layer mask."));
            GuiItems.put(inv, 16, Material.BARRIER, C + "cCleanup / Purge", Arrays.asList(
                    C + "7Click to purge stuck Rug bots and",
                    C + "7remove any leftover dead bodies."));
            GuiItems.put(inv, 22, Material.BOOK, C + "6Help / About", Arrays.asList(
                    C + "7/rug player <name> spawn [skin]",
                    C + "7/rug rules",
                    C + "8Click for version/backend info."));
            // Navigation is silent: no "GUI opened" chat spam.
            player.openInventory(inv);
        } catch (Throwable throwable) {
            player.sendMessage(PREFIX + C + "cGUI failed: " + Text.safeText(Text.rootMessage(throwable)));
        }
    }

    public void openRules(Player player) {
        try {
            Inventory inv = Bukkit.createInventory(null, 54, TITLE_RULES);
            GuiItems.fill(inv);
            putRule(inv, 10, "playerBackend", Material.COMPASS);
            putRule(inv, 11, "skinLayers", Material.PLAYER_HEAD);
            putRule(inv, 12, "broadcastDeaths", Material.BELL);
            putRule(inv, 13, "sendQuitMessage", Material.OAK_DOOR);
            putRule(inv, 14, "allowDuplicateOnlineNames", Material.NAME_TAG);
            putRule(inv, 15, "punchKnockback", Material.WIND_CHARGE);
            putRule(inv, 16, "deathAlertSound", Material.WITHER_SKELETON_SKULL);
            putRule(inv, 28, "hitboxEnabled", Material.IRON_SWORD);
            putRule(inv, 29, "hitboxInvisible", Material.GLASS);
            putRule(inv, 30, "hitboxFireProof", Material.LAVA_BUCKET);
            putRule(inv, 31, "playerHeadEnabled", Material.PLAYER_HEAD);
            putRule(inv, 32, "playerVisualEnabled", Material.ARMOR_STAND);
            putRule(inv, 33, "keepInventory", Material.CHEST);
            putRule(inv, 34, "verboseMessages", Material.PAPER);
            GuiItems.put(inv, 49, Material.ARROW, C + "eBack", Arrays.asList(C + "7Return to Rug Control."));
            player.openInventory(inv);
        } catch (Throwable throwable) {
            player.sendMessage(PREFIX + C + "cGUI failed: " + Text.safeText(Text.rootMessage(throwable)));
        }
    }

    private void putRule(Inventory inv, int slot, String rule, Material material) {
        List<String> lore = new ArrayList<String>();
        lore.add(C + "7Current: " + C + "f" + plugin.rules().text(rule, "?"));
        lore.add(C + "8Click to toggle/cycle");
        GuiItems.put(inv, slot, material, C + "e" + rule, lore);
    }

    /** Fake-player list page: each tracked fake is a clickable head. */
    public void openPlayers(Player player) {
        try {
            Inventory inv = Bukkit.createInventory(null, 54, TITLE_PLAYERS);
            GuiItems.fill(inv);
            int slot = 0;
            for (FakePlayerHandle fake : plugin.registry().handles()) {
                if (slot >= 45) break;
                GuiItems.put(inv, slot, Material.PLAYER_HEAD, C + "a" + fake.name, statusLore(fake));
                slot++;
            }
            if (plugin.registry().isEmpty()) {
                GuiItems.put(inv, 22, Material.BARRIER, C + "7No fake players tracked", Arrays.asList(
                        C + "8Use /rug player <name> spawn [skin]"));
            }
            GuiItems.put(inv, 49, Material.ARROW, C + "eBack", Arrays.asList(C + "7Return to Rug Control."));
            player.openInventory(inv);
        } catch (Throwable throwable) {
            player.sendMessage(PREFIX + C + "cGUI failed: " + Text.safeText(Text.rootMessage(throwable)));
        }
    }

    private List<String> statusLore(FakePlayerHandle fake) {
        List<String> lore = new ArrayList<String>();
        boolean alive = true;
        try {
            if (fake.bukkitPlayer instanceof Player) {
                alive = !((Player) fake.bukkitPlayer).isDead();
            }
        } catch (Throwable ignored) {
        }
        lore.add(C + "7State: " + (alive ? C + "aalive" : C + "cdead/removing"));
        lore.add(C + "7Backend: " + C + "f" + fake.backend);
        lore.add(C + "7Skin: " + C + "f" + fake.skinName);
        try {
            if (fake.bukkitPlayer instanceof Player) {
                Location loc = ((Player) fake.bukkitPlayer).getLocation();
                String world = loc.getWorld() == null ? "?" : loc.getWorld().getName();
                lore.add(C + "7At: " + C + "f" + world + " " + (int) loc.getX() + "," + (int) loc.getY() + "," + (int) loc.getZ());
            }
        } catch (Throwable ignored) {
        }
        lore.add(C + "8Click to manage");
        return lore;
    }

    /** Per-fake detail page. The bound name is kept per-viewer. */
    public void openDetail(Player player, String name) {
        try {
            detailTarget.put(player.getUniqueId(), name);
            Inventory inv = Bukkit.createInventory(null, 27, TITLE_DETAIL);
            GuiItems.fill(inv);
            FakePlayerHandle fake = plugin.registry().get(name);
            GuiItems.put(inv, 4, Material.PLAYER_HEAD, C + "a" + name,
                    fake == null ? Arrays.asList(C + "cNot tracked anymore") : statusLore(fake));
            GuiItems.put(inv, 10, Material.IRON_SWORD, C + "cKill", Arrays.asList(C + "7Vanilla-style death, drops, then cleanup."));
            GuiItems.put(inv, 11, Material.BARRIER, C + "cRemove", Arrays.asList(C + "7Quietly remove this fake player."));
            GuiItems.put(inv, 12, Material.STICK, C + "eRefresh hand", Arrays.asList(C + "7Re-sync held item / equipment."));
            GuiItems.put(inv, 13, Material.CHEST, C + "bOpen inventory", Arrays.asList(C + "7Edit inventory, armor, and off-hand."));
            GuiItems.put(inv, 14, Material.ENDER_PEARL, C + "aTeleport to it", Arrays.asList(C + "7Teleport yourself to the fake."));
            GuiItems.put(inv, 15, Material.ENDER_EYE, C + "aTeleport to me", Arrays.asList(C + "7Bring the fake to you (with a woosh)."));
            GuiItems.put(inv, 16, Material.NAME_TAG, C + "bChange skin", Arrays.asList(
                    C + "7Use " + C + "f/rug player " + name + " skin <skinName>",
                    C + "8GUI text input isn't available; command applies it."));
            GuiItems.put(inv, 22, Material.ARROW, C + "eBack", Arrays.asList(C + "7Back to the fake-player list."));
            player.openInventory(inv);
        } catch (Throwable throwable) {
            player.sendMessage(PREFIX + C + "cGUI failed: " + Text.safeText(Text.rootMessage(throwable)));
        }
    }

    public void openCleanup(Player player) {
        try {
            Inventory inv = Bukkit.createInventory(null, 27, TITLE_CLEANUP);
            GuiItems.fill(inv);
            GuiItems.put(inv, 11, Material.BARRIER, C + "cPurge stuck / dead bots", Arrays.asList(
                    C + "7Force-remove stuck fake players and",
                    C + "7any leftover dead bodies."));
            GuiItems.put(inv, 13, Material.TNT, C + "cRemove ALL fake players", Arrays.asList(
                    C + "7Remove every tracked fake player."));
            GuiItems.put(inv, 15, Material.COMPASS, C + "eRefresh registry", Arrays.asList(
                    C + "7Re-scan and refresh this page."));
            GuiItems.put(inv, 22, Material.ARROW, C + "eBack", Arrays.asList(C + "7Return to Rug Control."));
            player.openInventory(inv);
        } catch (Throwable throwable) {
            player.sendMessage(PREFIX + C + "cGUI failed: " + Text.safeText(Text.rootMessage(throwable)));
        }
    }

    public void openSkin(Player player) {
        try {
            Inventory inv = Bukkit.createInventory(null, 27, TITLE_SKIN);
            GuiItems.fill(inv);
            GuiItems.put(inv, 11, Material.PLAYER_HEAD, C + "bSkincheck me", Arrays.asList(
                    C + "7Test the skin lookup for your name."));
            GuiItems.put(inv, 13, Material.LEATHER_CHESTPLATE, C + "eCycle skin layers", Arrays.asList(
                    C + "7Current: " + C + "f" + plugin.rules().text("skinLayers", "all"),
                    C + "8Click to toggle all/none."));
            GuiItems.put(inv, 15, Material.NAME_TAG, C + "bChange a fake's skin", Arrays.asList(
                    C + "7Use " + C + "f/rug player <name> skin <skinName>",
                    C + "8Copies that player's profile texture if found.",
                    C + "8Capes only show if the source profile has one."));
            GuiItems.put(inv, 22, Material.ARROW, C + "eBack", Arrays.asList(C + "7Return to Rug Control."));
            player.openInventory(inv);
        } catch (Throwable throwable) {
            player.sendMessage(PREFIX + C + "cGUI failed: " + Text.safeText(Text.rootMessage(throwable)));
        }
    }

    /** Death-sound picker: choose any catalog sound for deathAlertSound. */
    public void openSound(Player player) {
        try {
            Inventory inv = Bukkit.createInventory(null, 54, TITLE_SOUND);
            GuiItems.fill(inv);
            String current = plugin.rules().text("deathAlertSound", "wither").toLowerCase(java.util.Locale.ROOT);
            int slot = 0;
            for (Sounds.SoundOption option : Sounds.DEATH_SOUNDS) {
                if (slot >= 45) break;
                boolean selected = option.key.equals(current);
                List<String> lore = new ArrayList<String>();
                lore.add(C + "7Sets " + C + "fdeathAlertSound " + C + "7= " + C + "e" + option.key);
                lore.add(selected ? C + "aSelected" : C + "8Click to select + preview");
                GuiItems.put(inv, slot, option.icon, (selected ? C + "a" : C + "e") + option.label, lore);
                slot++;
            }
            GuiItems.put(inv, 49, Material.ARROW, C + "eBack", Arrays.asList(C + "7Return to the Rules page."));
            player.openInventory(inv);
        } catch (Throwable throwable) {
            player.sendMessage(PREFIX + C + "cGUI failed: " + Text.safeText(Text.rootMessage(throwable)));
        }
    }

    // ----------------------------------------------------------------- clicks

    @EventHandler
    public void onGuiClick(InventoryClickEvent event) {
        try {
            Object who = event.getWhoClicked();
            if (!(who instanceof Player)) return;
            Player player = (Player) who;

            // The inventory editor has its own listener and its own holder.
            InventoryHolder topHolder = event.getView().getTopInventory().getHolder();
            if (topHolder instanceof InventoryEditor.RugMenuHolder) return;

            String title = String.valueOf(event.getView().getTitle());
            boolean ours = title.equals(TITLE_MAIN) || title.equals(TITLE_RULES) || title.equals(TITLE_PLAYERS)
                    || title.equals(TITLE_DETAIL) || title.equals(TITLE_CLEANUP) || title.equals(TITLE_SKIN)
                    || title.equals(TITLE_SOUND);
            if (!ours) return;
            event.setCancelled(true);
            int slot = event.getRawSlot();

            if (title.equals(TITLE_MAIN)) {
                if (slot == 10) openPlayers(player);
                else if (slot == 12) openRules(player);
                else if (slot == 14) openSkin(player);
                else if (slot == 16) openCleanup(player);
                else if (slot == 22) {
                    player.sendMessage(PREFIX + Text.DISPLAY_NAME + C + "7 " + C + "e" + Rug.VERSION + C + "7 by " + C + "eDawsonCodes" + C + "7.");
                    plugin.command().showMainHelp(player);
                }
                return;
            }

            if (title.equals(TITLE_PLAYERS)) {
                if (slot == 49) {
                    openMain(player);
                    return;
                }
                String name = clickedFakeName(event.getCurrentItem());
                if (name != null && plugin.registry().get(name) != null) openDetail(player, name);
                return;
            }

            if (title.equals(TITLE_DETAIL)) {
                handleDetailClick(player, slot);
                return;
            }

            if (title.equals(TITLE_CLEANUP)) {
                if (slot == 11) {
                    plugin.fakes().purgeFakePlayers(player);
                    openCleanup(player);
                } else if (slot == 13) {
                    plugin.fakes().removeAll(player);
                    openCleanup(player);
                } else if (slot == 15) {
                    openCleanup(player);
                } else if (slot == 22) {
                    openMain(player);
                }
                return;
            }

            if (title.equals(TITLE_SKIN)) {
                if (slot == 11) {
                    SkinResult result = plugin.skins().resolveProfile(player.getName());
                    player.sendMessage(PREFIX + "Skincheck " + C + "e" + player.getName() + C + "7: " + result.statusLine());
                } else if (slot == 13) {
                    plugin.rules().cycle("skinLayers");
                    player.sendMessage(PREFIX + "Skin layers: " + C + "e" + plugin.rules().text("skinLayers", "all") + C + "7.");
                    openSkin(player);
                } else if (slot == 22) {
                    openMain(player);
                }
                return;
            }

            if (title.equals(TITLE_SOUND)) {
                if (slot == 49) {
                    openRules(player);
                    return;
                }
                if (slot >= 0 && slot < Sounds.DEATH_SOUNDS.size() && slot < 45) {
                    Sounds.SoundOption option = Sounds.DEATH_SOUNDS.get(slot);
                    plugin.rules().setRaw("deathAlertSound", option.key);
                    Sounds.previewTo(player, option.key);
                    openSound(player);
                }
                return;
            }

            // Rules page.
            if (slot == 49) {
                openMain(player);
                return;
            }
            String rule = ruleFromSlot(slot);
            if (rule == null) return;
            // The death sound has its own pick-and-choose menu instead of a cycle.
            if ("deathAlertSound".equals(rule)) {
                openSound(player);
                return;
            }
            plugin.rules().cycle(rule);
            player.sendMessage(PREFIX + "Set " + C + "e" + rule + C + "7 to " + C + "e" + plugin.rules().text(rule, "?") + C + "7.");
            openRules(player);
        } catch (Throwable ignored) {
        }
    }

    private void handleDetailClick(Player player, int slot) {
        String name = detailTarget.get(player.getUniqueId());
        if (name == null) {
            openPlayers(player);
            return;
        }
        switch (slot) {
            case 10:
                plugin.fakes().killFake(player, name);
                player.closeInventory();
                break;
            case 11:
                plugin.fakes().removeFake(player, name, true, false, true);
                openPlayers(player);
                break;
            case 12:
                plugin.fakes().refreshFakeHand(player, name);
                break;
            case 13:
                plugin.editor().open(player, name, false);
                break;
            case 14:
                teleportToFake(player, name);
                player.closeInventory();
                break;
            case 15:
                // Silent from the GUI: the woosh is the feedback.
                plugin.fakes().teleportFakeToSender(player, name, false);
                break;
            case 16:
                player.sendMessage(PREFIX + "Use " + C + "f/rug player " + name + " skin <skinName>" + C + "7 to change its skin.");
                break;
            case 22:
                openPlayers(player);
                break;
            default:
                break;
        }
    }

    private void teleportToFake(Player player, String name) {
        FakePlayerHandle fake = plugin.registry().get(name);
        if (fake != null && fake.bukkitPlayer instanceof Entity) {
            try {
                player.teleport(((Entity) fake.bukkitPlayer).getLocation());
                player.sendMessage(PREFIX + "Teleported to " + C + "e" + name + C + "7.");
                return;
            } catch (Throwable ignored) {
            }
        }
        List<Entity> targets = com.dawsoncodes.rug.fakeplayer.FakeTags.findByTag(com.dawsoncodes.rug.fakeplayer.FakeTags.VISUAL_TAG, name);
        if (targets.isEmpty()) {
            targets = com.dawsoncodes.rug.fakeplayer.FakeTags.findByTag(com.dawsoncodes.rug.fakeplayer.FakeTags.HITBOX_TAG, name);
        }
        for (Entity entity : targets) {
            try {
                player.teleport(entity.getLocation());
                player.sendMessage(PREFIX + "Teleported to " + C + "e" + name + C + "7.");
                return;
            } catch (Throwable ignored) {
            }
        }
        player.sendMessage(PREFIX + C + "cCould not locate " + name + ".");
    }

    /**
     * Resolves a clicked fake-player head to a name. Only player heads with a
     * real display name count — filler panes and labels can never resolve to a
     * fake (previously an empty name sanitized into "RugBot").
     */
    private String clickedFakeName(ItemStack item) {
        try {
            if (item == null || item.getType() != Material.PLAYER_HEAD) return null;
            ItemMeta meta = item.getItemMeta();
            if (meta == null || !meta.hasDisplayName()) return null;
            String stripped = Text.stripColor(meta.getDisplayName());
            if (stripped == null || stripped.trim().isEmpty()) return null;
            return Names.sanitize(stripped);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String ruleFromSlot(int slot) {
        switch (slot) {
            case 10:
                return "playerBackend";
            case 11:
                return "skinLayers";
            case 12:
                return "broadcastDeaths";
            case 13:
                return "sendQuitMessage";
            case 14:
                return "allowDuplicateOnlineNames";
            case 15:
                return "punchKnockback";
            case 16:
                return "deathAlertSound";
            case 28:
                return "hitboxEnabled";
            case 29:
                return "hitboxInvisible";
            case 30:
                return "hitboxFireProof";
            case 31:
                return "playerHeadEnabled";
            case 32:
                return "playerVisualEnabled";
            case 33:
                return "keepInventory";
            case 34:
                return "verboseMessages";
            default:
                return null;
        }
    }

    /** Kept for API symmetry with RuleManager-driven pages. */
    public RuleManager rules() {
        return plugin.rules();
    }
}
