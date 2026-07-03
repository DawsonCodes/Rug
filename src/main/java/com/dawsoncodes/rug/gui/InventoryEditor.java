package com.dawsoncodes.rug.gui;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.nms.NmsPackets;
import com.dawsoncodes.rug.util.Items;
import com.dawsoncodes.rug.util.Names;
import com.dawsoncodes.rug.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The fake-player inventory editor. Runs on a dedicated holder with an explicit
 * editable-slot map: only mapped real slots are ever written back, so GUI
 * buttons/labels can never leak into the fake's inventory or drops.
 *
 * Layout (54 slots): 0-26 main storage, 27-35 hotbar, 36 helmet, 37 chestplate,
 * 38 leggings, 39 boots, 40 off-hand (all EDITABLE, mapped to real slots),
 * 41-52 filler, 53 Back (GUI-ONLY, never saved).
 */
public final class InventoryEditor implements Listener {

    public static final String TITLE = Text.COLOR + "6Rug Inventory";
    private static final char C = Text.COLOR;
    private static final String PREFIX = Text.PREFIX;

    /** Marks an inventory as a Rug editor and remembers which fake it edits. */
    public static final class RugMenuHolder implements InventoryHolder {
        public final String fakeName;
        Inventory inventory;

        RugMenuHolder(String fakeName) {
            this.fakeName = fakeName;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final Rug plugin;
    // Which fake player's inventory each viewer currently has open.
    private final Map<UUID, String> editing = new LinkedHashMap<UUID, String>();

    public InventoryEditor(Rug plugin) {
        this.plugin = plugin;
    }

    private static boolean isContentSlot(int raw) {
        return raw >= 0 && raw <= 35;
    }

    private static boolean isArmorSlot(int raw) {
        return raw >= 36 && raw <= 40;
    }

    private static boolean isEditable(int raw) {
        return raw >= 0 && raw <= 40;
    }

    /** True while any viewer is editing this fake (equipment sync must not fight edits). */
    public boolean isBeingEdited(String fakeName) {
        return editing.containsValue(Names.sanitize(fakeName)) || editing.containsValue(fakeName);
    }

    // -------------------------------------------------------------------- open

    public boolean open(CommandSender sender, String rawName, boolean announce) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(PREFIX + "Run this in-game to open a fake player's inventory.");
            return true;
        }
        Player viewer = (Player) sender;
        String name = Names.sanitize(rawName);
        Player target = plugin.fakes().liveFakePlayer(name);
        if (target == null) {
            sender.sendMessage(PREFIX + C + "cNo live (NMS) fake player named " + C + "e" + name + C + "c to open. Visual-backend bots have no inventory.");
            return true;
        }
        try {
            if (plugin.fakes().isFakeDeadOrRemoving(target)) {
                sender.sendMessage(PREFIX + C + "c" + name + " is dead/removing; nothing to open.");
                return true;
            }
            Inventory editor = build(target, name);
            editing.put(viewer.getUniqueId(), name);
            viewer.openInventory(editor);
            if (announce) {
                sender.sendMessage(PREFIX + "Editing " + C + "e" + name + C + "7's inventory. Close or click Back to apply.");
            }
        } catch (Throwable throwable) {
            sender.sendMessage(PREFIX + C + "cCould not open inventory: " + Text.safeText(Text.rootMessage(throwable)));
        }
        return true;
    }

    private Inventory build(Player target, String name) {
        RugMenuHolder holder = new RugMenuHolder(name);
        Inventory editor = Bukkit.createInventory(holder, 54, TITLE);
        holder.inventory = editor;
        PlayerInventory inv = target.getInventory();
        for (int i = 9; i <= 35; i++) {
            try {
                editor.setItem(i - 9, inv.getItem(i));
            } catch (Throwable ignored) {
            }
        }
        for (int i = 0; i <= 8; i++) {
            try {
                editor.setItem(27 + i, inv.getItem(i));
            } catch (Throwable ignored) {
            }
        }
        editor.setItem(36, itemOrLabel(safeGet(inv, "helmet"), 36));
        editor.setItem(37, itemOrLabel(safeGet(inv, "chestplate"), 37));
        editor.setItem(38, itemOrLabel(safeGet(inv, "leggings"), 38));
        editor.setItem(39, itemOrLabel(safeGet(inv, "boots"), 39));
        editor.setItem(40, itemOrLabel(safeGet(inv, "offhand"), 40));
        ItemStack filler = GuiItems.filler();
        for (int i = 41; i <= 52; i++) editor.setItem(i, filler);
        editor.setItem(53, GuiItems.button(Material.ARROW, C + "eBack", Arrays.asList(C + "7Apply changes and go back.")));
        return editor;
    }

    private ItemStack safeGet(PlayerInventory inv, String what) {
        try {
            switch (what) {
                case "helmet":
                    return inv.getHelmet();
                case "chestplate":
                    return inv.getChestplate();
                case "leggings":
                    return inv.getLeggings();
                case "boots":
                    return inv.getBoots();
                default:
                    return inv.getItemInOffHand();
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    private ItemStack itemOrLabel(ItemStack current, int editorSlot) {
        if (!Items.isEmpty(current)) return current;
        return slotPlaceholder(editorSlot);
    }

    private ItemStack slotPlaceholder(int editorSlot) {
        switch (editorSlot) {
            case 36:
                return GuiItems.button(Material.LEATHER_HELMET, C + "bHelmet slot", Arrays.asList(C + "8Empty — place a helmet here."));
            case 37:
                return GuiItems.button(Material.LEATHER_CHESTPLATE, C + "bChestplate slot", Arrays.asList(C + "8Empty — place a chestplate/elytra here."));
            case 38:
                return GuiItems.button(Material.LEATHER_LEGGINGS, C + "bLeggings slot", Arrays.asList(C + "8Empty — place leggings here."));
            case 39:
                return GuiItems.button(Material.LEATHER_BOOTS, C + "bBoots slot", Arrays.asList(C + "8Empty — place boots here."));
            default:
                return GuiItems.button(Material.SHIELD, C + "bOff-hand slot", Arrays.asList(C + "8Empty — place any off-hand item here (full stacks ok)."));
        }
    }

    /** Validates that an item is allowed in a given editor armor/off-hand slot. */
    private boolean validForSlot(ItemStack item, int editorSlot) {
        if (Items.isEmpty(item) || Items.isPlaceholder(item)) return true;
        String type = item.getType().name();
        switch (editorSlot) {
            case 36:
                return type.endsWith("_HELMET") || type.equals("PLAYER_HEAD") || type.equals("CARVED_PUMPKIN") || type.equals("TURTLE_HELMET");
            case 37:
                return type.endsWith("_CHESTPLATE") || type.equals("ELYTRA");
            case 38:
                return type.endsWith("_LEGGINGS");
            case 39:
                return type.endsWith("_BOOTS");
            default:
                return true; // off-hand accepts anything
        }
    }

    // ------------------------------------------------------------------- save

    /**
     * Writes editor contents back into the fake's real inventory. Reads ONLY the
     * mapped editable slots (0-40) and skips every GUI placeholder.
     */
    private void apply(Player target, Inventory editor) {
        if (target == null || editor == null) return;
        try {
            PlayerInventory inv = target.getInventory();
            for (int i = 0; i <= 26; i++) {
                try {
                    inv.setItem(9 + i, Items.contentOrNull(editor.getItem(i)));
                } catch (Throwable ignored) {
                }
            }
            for (int i = 0; i <= 8; i++) {
                try {
                    inv.setItem(i, Items.contentOrNull(editor.getItem(27 + i)));
                } catch (Throwable ignored) {
                }
            }
            try {
                inv.setHelmet(Items.contentOrNull(editor.getItem(36)));
            } catch (Throwable ignored) {
            }
            try {
                inv.setChestplate(Items.contentOrNull(editor.getItem(37)));
            } catch (Throwable ignored) {
            }
            try {
                inv.setLeggings(Items.contentOrNull(editor.getItem(38)));
            } catch (Throwable ignored) {
            }
            try {
                inv.setBoots(Items.contentOrNull(editor.getItem(39)));
            } catch (Throwable ignored) {
            }
            try {
                inv.setItemInOffHand(Items.contentOrNull(editor.getItem(40)));
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
    }

    /** Applies edits, refreshes equipment/appearance, and optionally navigates back. */
    private void applyAndClose(Player viewer, boolean openDetail) {
        String name = editing.remove(viewer.getUniqueId());
        if (name != null) {
            Player target = plugin.fakes().liveFakePlayer(name);
            if (target != null && !plugin.fakes().isFakeDeadOrRemoving(target)) {
                apply(target, viewer.getOpenInventory().getTopInventory());
                plugin.fakeInventory().refreshFakePlayerEquipment(target);
                NmsPackets.broadcastAllEquipment(target);
            }
        }
        if (openDetail && name != null) {
            plugin.gui().openDetail(viewer, name);
        } else if (openDetail) {
            plugin.gui().openPlayers(viewer);
        }
    }

    // ------------------------------------------------------------------ events

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        try {
            InventoryHolder topHolder = event.getView().getTopInventory().getHolder();
            if (!(topHolder instanceof RugMenuHolder)) return;
            Object who = event.getWhoClicked();
            if (!(who instanceof Player)) return;
            handleClick(event, (Player) who, (RugMenuHolder) topHolder);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Handles every editor click type so GUI buttons can never be taken and armor
     * slots only accept valid items. Filler/Back cancelled; armor/off-hand manual
     * with validation; content slots stay normally editable.
     */
    private void handleClick(InventoryClickEvent event, Player player, RugMenuHolder holder) {
        int topSize = event.getView().getTopInventory().getSize();
        int raw = event.getRawSlot();
        InventoryAction action = event.getAction();

        // Double-click collect can rake items across GUI-only slots — disable it.
        if (action == InventoryAction.COLLECT_TO_CURSOR) {
            event.setCancelled(true);
            return;
        }

        boolean clickTop = raw >= 0 && raw < topSize;

        // Number-key / off-hand-key swap targets the clicked slot.
        if (action == InventoryAction.HOTBAR_SWAP || action == InventoryAction.HOTBAR_MOVE_AND_READD) {
            if (clickTop && !isEditable(raw)) {
                event.setCancelled(true);
                return;
            }
            if (clickTop && isArmorSlot(raw)) {
                event.setCancelled(true);
                int button = event.getHotbarButton();
                if (button < 0) return;
                ItemStack incoming = player.getInventory().getItem(button);
                if (!Items.isEmpty(incoming) && validForSlot(incoming, raw)) {
                    Inventory top = event.getView().getTopInventory();
                    ItemStack cur = top.getItem(raw);
                    boolean curReal = !Items.isEmpty(cur) && !Items.isPlaceholder(cur);
                    top.setItem(raw, incoming.clone());
                    player.getInventory().setItem(button, curReal ? cur : null);
                    liveApplySlot(holder, raw, incoming);
                }
                return;
            }
            return; // content slot swap: fine
        }

        // Shift-click (move to other inventory).
        if (event.isShiftClick()) {
            if (clickTop) {
                if (!isEditable(raw)) {
                    event.setCancelled(true);
                    return;
                }
                if (isArmorSlot(raw)) {
                    if (Items.isPlaceholder(event.getCurrentItem())) {
                        event.setCancelled(true);
                        return;
                    }
                    // Move armor/off-hand out manually so the label comes back.
                    event.setCancelled(true);
                    Inventory top = event.getView().getTopInventory();
                    ItemStack cur = top.getItem(raw);
                    if (!Items.isEmpty(cur)) {
                        Map<Integer, ItemStack> left = player.getInventory().addItem(cur);
                        top.setItem(raw, left.isEmpty() ? slotPlaceholder(raw) : left.values().iterator().next());
                        liveApplySlot(holder, raw, top.getItem(raw));
                    }
                    return;
                }
                return; // real item leaving a content slot: fine
            }
            // Bottom -> top: armor/GUI slots are occupied (placeholders/filler) so
            // vanilla only fills empty content slots. Safe.
            return;
        }

        // GUI-only top slots: cancel; the Back button navigates.
        if (clickTop && !isEditable(raw)) {
            event.setCancelled(true);
            if (raw == 53) applyAndClose(player, true);
            return;
        }

        // Armor / off-hand: manual + validated, with full-stack off-hand support.
        if (clickTop && isArmorSlot(raw)) {
            handleArmorSlotClick(event, player, holder, raw);
            return;
        }

        // Content slots (main/hotbar) and the player's own inventory: normal editing.
    }

    private void handleArmorSlotClick(InventoryClickEvent event, Player player, RugMenuHolder holder, int raw) {
        event.setCancelled(true);
        Inventory top = event.getView().getTopInventory();
        ItemStack cur = top.getItem(raw);
        boolean curReal = !Items.isEmpty(cur) && !Items.isPlaceholder(cur);
        ItemStack cursor = event.getCursor();

        if (Items.isEmpty(cursor)) {
            if (curReal) {
                player.setItemOnCursor(cur);
                top.setItem(raw, slotPlaceholder(raw)); // restore label
            }
        } else {
            if (!validForSlot(cursor, raw)) {
                return; // reject invalid item; it stays on the cursor untouched
            }
            if (raw == 40) {
                // Off-hand holds full stacks up to the item's own max stack size.
                int max = Math.max(1, cursor.getMaxStackSize());
                ItemStack place = cursor.clone();
                place.setAmount(Math.min(cursor.getAmount(), max));
                int leftover = cursor.getAmount() - place.getAmount();
                if (curReal) {
                    if (leftover > 0) return; // can't swap with a split stack
                    player.setItemOnCursor(cur);
                } else {
                    ItemStack left = cursor.clone();
                    left.setAmount(leftover);
                    player.setItemOnCursor(leftover <= 0 ? null : left);
                }
                top.setItem(raw, place);
            } else {
                // Armor pieces are single items.
                ItemStack place = cursor.clone();
                place.setAmount(1);
                if (curReal) {
                    if (cursor.getAmount() > 1) return; // no clean swap possible
                    player.setItemOnCursor(cur);
                } else {
                    ItemStack left = cursor.clone();
                    left.setAmount(cursor.getAmount() - 1);
                    player.setItemOnCursor(left.getAmount() <= 0 ? null : left);
                }
                top.setItem(raw, place);
            }
        }
        liveApplySlot(holder, raw, top.getItem(raw));
    }

    /** Immediately applies one armor/off-hand slot so the change shows on the fake. */
    private void liveApplySlot(RugMenuHolder holder, int editorSlot, ItemStack item) {
        try {
            Player target = plugin.fakes().liveFakePlayer(holder.fakeName);
            if (target == null || plugin.fakes().isFakeDeadOrRemoving(target)) return;
            ItemStack real = Items.contentOrNull(item);
            PlayerInventory inv = target.getInventory();
            switch (editorSlot) {
                case 36:
                    inv.setHelmet(real);
                    break;
                case 37:
                    inv.setChestplate(real);
                    break;
                case 38:
                    inv.setLeggings(real);
                    break;
                case 39:
                    inv.setBoots(real);
                    break;
                default:
                    inv.setItemInOffHand(real);
                    break;
            }
            plugin.fakeInventory().refreshFakePlayerEquipment(target);
            NmsPackets.broadcastAllEquipment(target);
        } catch (Throwable ignored) {
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        try {
            if (!(event.getInventory().getHolder() instanceof RugMenuHolder)) return;
            int topSize = event.getView().getTopInventory().getSize();
            for (Integer slotObj : event.getRawSlots()) {
                int raw = slotObj.intValue();
                if (raw < topSize && !isContentSlot(raw)) {
                    // Drag touched a GUI-only or armor slot: block it entirely.
                    event.setCancelled(true);
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        try {
            Object who = event.getPlayer();
            if (!(who instanceof Player)) return;
            Player viewer = (Player) who;
            if (!(event.getInventory().getHolder() instanceof RugMenuHolder)) return;
            String name = editing.remove(viewer.getUniqueId());
            if (name == null) return;
            Player target = plugin.fakes().liveFakePlayer(name);
            if (target != null && !plugin.fakes().isFakeDeadOrRemoving(target)) {
                apply(target, event.getInventory());
                plugin.fakeInventory().refreshFakePlayerEquipment(target);
                NmsPackets.broadcastAllEquipment(target);
            }
        } catch (Throwable ignored) {
        }
    }
}
