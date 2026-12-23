package com.dawsoncodes.rug.gui;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.fakeplayer.FakePlayerHandle;
import com.dawsoncodes.rug.util.Items;
import com.dawsoncodes.rug.util.Names;
import com.dawsoncodes.rug.util.Scheduler;
import com.dawsoncodes.rug.util.Text;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * A live view of a fake player's inventory. Each bot has one shared editor, and
 * it is synced with the bot in both directions every tick, so items are never
 * lost or doubled when the bot picks something up, dies, or has two viewers.
 *
 * Layout (54 slots): 0-26 main storage, 27-35 hotbar, 36 helmet, 37 chestplate,
 * 38 leggings, 39 boots, 40 off-hand, 41-52 filler, 53 Back.
 */
public final class InventoryEditor implements Listener {

    private static final char C = Text.COLOR;
    private static final String TITLE = C + "6Rug Inventory";
    private static final int FIRST_ARMOR_SLOT = 36;
    private static final int OFF_HAND_SLOT = 40;
    private static final int EDITABLE_SLOTS = 41;
    private static final int BACK_SLOT = 53;

    private static final class Editor extends RugMenu {
        final FakePlayerHandle handle;
        /** What both sides held after the last sync; whoever differs has changed. */
        final ItemStack[] synced = new ItemStack[EDITABLE_SLOTS];

        Editor(FakePlayerHandle handle) {
            super(54, TITLE);
            this.handle = handle;
        }
    }

    private final Rug plugin;
    private final Map<String, Editor> open = new HashMap<>();

    public InventoryEditor(Rug plugin) {
        this.plugin = plugin;
    }

    public void open(CommandSender sender, String rawName) {
        if (!(sender instanceof Player viewer)) {
            sender.sendMessage(Text.PREFIX + "Run this in-game to open a fake player's inventory.");
            return;
        }
        FakePlayerHandle handle = plugin.fakes().requireAlive(sender, rawName);
        if (handle == null) return;
        if (!handle.isNms()) {
            sender.sendMessage(Text.PREFIX + C + "cVisual-backend bots have no inventory.");
            return;
        }
        Editor editor = open.computeIfAbsent(Names.key(handle.name), key -> build(handle));
        viewer.openInventory(editor.getInventory());
    }

    private Editor build(FakePlayerHandle handle) {
        Editor editor = new Editor(handle);
        Inventory view = editor.getInventory();
        for (int slot = 0; slot < EDITABLE_SLOTS; slot++) {
            ItemStack item = Items.contentOrNull(handle.player.getInventory().getItem(botSlot(slot)));
            editor.synced[slot] = copy(item);
            view.setItem(slot, itemOrLabel(item, slot));
        }
        ItemStack filler = GuiItems.filler();
        for (int slot = EDITABLE_SLOTS; slot < BACK_SLOT; slot++) view.setItem(slot, filler);
        view.setItem(BACK_SLOT, GuiItems.button(Material.ARROW, C + "eBack", C + "7Changes apply as you make them."));
        return editor;
    }

    // ------------------------------------------------------------------- sync

    /** Exchanges changes between the bot and its open editor, if it has one. */
    public void sync(FakePlayerHandle handle) {
        if (open.isEmpty()) return;
        Editor editor = open.get(Names.key(handle.name));
        if (editor == null || editor.handle != handle || !handle.isAlive()) return;
        Inventory view = editor.getInventory();
        PlayerInventory real = handle.player.getInventory();
        for (int slot = 0; slot < EDITABLE_SLOTS; slot++) {
            ItemStack edited = Items.contentOrNull(view.getItem(slot));
            ItemStack held = Items.contentOrNull(real.getItem(botSlot(slot)));
            if (!Objects.equals(edited, editor.synced[slot])) {
                real.setItem(botSlot(slot), copy(edited));
                editor.synced[slot] = copy(edited);
                if (edited == null) view.setItem(slot, itemOrLabel(null, slot));
            } else if (!Objects.equals(held, editor.synced[slot])) {
                view.setItem(slot, itemOrLabel(copy(held), slot));
                editor.synced[slot] = copy(held);
            }
        }
    }

    /** Shuts the editor for everyone, e.g. because the bot died or left. */
    public void close(FakePlayerHandle handle) {
        Editor editor = open.get(Names.key(handle.name));
        if (editor == null || editor.handle != handle) return;
        open.remove(Names.key(handle.name));
        for (HumanEntity viewer : new ArrayList<>(editor.getInventory().getViewers())) viewer.closeInventory();
    }

    private static ItemStack copy(ItemStack item) {
        return item == null ? null : item.clone();
    }

    /** Editor slot to PlayerInventory slot. */
    private static int botSlot(int slot) {
        if (slot < 27) return slot + 9;
        if (slot < FIRST_ARMOR_SLOT) return slot - 27;
        if (slot < OFF_HAND_SLOT) return 75 - slot; // helmet..boots are 39..36
        return 40;
    }

    private static boolean isGearSlot(int slot) {
        return slot >= FIRST_ARMOR_SLOT && slot <= OFF_HAND_SLOT;
    }

    private static ItemStack itemOrLabel(ItemStack item, int slot) {
        if (item != null || !isGearSlot(slot)) return item;
        return switch (slot) {
            case 36 -> GuiItems.button(Material.LEATHER_HELMET, C + "bHelmet slot", C + "8Empty - place a helmet here.");
            case 37 -> GuiItems.button(Material.LEATHER_CHESTPLATE, C + "bChestplate slot", C + "8Empty - place a chestplate or elytra here.");
            case 38 -> GuiItems.button(Material.LEATHER_LEGGINGS, C + "bLeggings slot", C + "8Empty - place leggings here.");
            case 39 -> GuiItems.button(Material.LEATHER_BOOTS, C + "bBoots slot", C + "8Empty - place boots here.");
            default -> GuiItems.button(Material.SHIELD, C + "bOff-hand slot", C + "8Empty - place any item here.");
        };
    }

    private static boolean fits(ItemStack item, int slot) {
        EquipmentSlot wanted = switch (slot) {
            case 36 -> EquipmentSlot.HEAD;
            case 37 -> EquipmentSlot.CHEST;
            case 38 -> EquipmentSlot.LEGS;
            case 39 -> EquipmentSlot.FEET;
            default -> null; // the off-hand takes anything
        };
        return wanted == null || item.getType().getEquipmentSlot() == wanted;
    }

    // ----------------------------------------------------------------- clicks

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Editor editor)) return;
        Player player = (Player) event.getWhoClicked();
        int slot = event.getRawSlot();
        boolean inEditor = slot >= 0 && slot < editor.getInventory().getSize();

        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            // Double-click would also rake items out of the armor slots.
            event.setCancelled(true);
        } else if (inEditor && isGearSlot(slot)) {
            event.setCancelled(true);
            clickGearSlot(event, player, editor.getInventory(), slot);
        } else if (inEditor && slot >= EDITABLE_SLOTS) {
            event.setCancelled(true);
            if (slot == BACK_SLOT) Scheduler.later(() -> plugin.gui().openDetail(player, editor.handle.name), 1L);
        } else if (!inEditor && event.isShiftClick()) {
            shiftIntoGear(event, editor.getInventory());
        }
        // Storage, hotbar, and the viewer's own inventory behave normally.
    }

    /** Armor and off-hand slots hold a label when empty, so clicks are handled by hand. */
    private void clickGearSlot(InventoryClickEvent event, Player player, Inventory view, int slot) {
        ItemStack current = Items.contentOrNull(view.getItem(slot));
        ClickType click = event.getClick();
        if (event.isShiftClick()) {
            if (current != null) {
                Map<Integer, ItemStack> rest = player.getInventory().addItem(current.clone());
                setGear(view, slot, rest.isEmpty() ? null : rest.values().iterator().next());
            }
        } else if (click == ClickType.NUMBER_KEY || click == ClickType.SWAP_OFFHAND) {
            int from = click == ClickType.SWAP_OFFHAND ? 40 : event.getHotbarButton();
            ItemStack incoming = Items.contentOrNull(player.getInventory().getItem(from));
            if (incoming != null && (!fits(incoming, slot) || incoming.getAmount() > limit(incoming, slot))) return;
            setGear(view, slot, copy(incoming));
            player.getInventory().setItem(from, copy(current));
        } else if (click == ClickType.LEFT || click == ClickType.RIGHT) {
            clickWithCursor(event, player, view, slot, current);
        }
        // Dropping (Q) and other click types do nothing here.
    }

    private void clickWithCursor(InventoryClickEvent event, Player player, Inventory view, int slot, ItemStack current) {
        ItemStack cursor = Items.contentOrNull(event.getCursor());
        if (cursor == null) {
            if (current == null) return;
            int take = event.getClick() == ClickType.RIGHT ? (current.getAmount() + 1) / 2 : current.getAmount();
            player.setItemOnCursor(current.asQuantity(take));
            setGear(view, slot, take == current.getAmount() ? null : current.asQuantity(current.getAmount() - take));
            return;
        }
        if (!fits(cursor, slot)) return; // stays on the cursor, untouched
        int limit = limit(cursor, slot);
        if (current == null || current.isSimilar(cursor)) {
            int held = current == null ? 0 : current.getAmount();
            int offered = event.getClick() == ClickType.RIGHT ? 1 : cursor.getAmount();
            int moved = Math.min(offered, limit - held);
            if (moved <= 0) return;
            setGear(view, slot, cursor.asQuantity(held + moved));
            player.setItemOnCursor(moved == cursor.getAmount() ? null : cursor.asQuantity(cursor.getAmount() - moved));
        } else if (cursor.getAmount() <= limit) {
            setGear(view, slot, cursor.clone());
            player.setItemOnCursor(current);
        }
    }

    /** Shift-clicked armor goes straight to its slot when that slot is free. */
    private void shiftIntoGear(InventoryClickEvent event, Inventory view) {
        ItemStack item = Items.contentOrNull(event.getCurrentItem());
        if (item == null || event.getClickedInventory() == null) return;
        for (int slot = FIRST_ARMOR_SLOT; slot < OFF_HAND_SLOT; slot++) {
            if (!fits(item, slot) || Items.contentOrNull(view.getItem(slot)) != null) continue;
            event.setCancelled(true);
            setGear(view, slot, item.asOne());
            event.setCurrentItem(item.getAmount() == 1 ? null : item.asQuantity(item.getAmount() - 1));
            return;
        }
    }

    /** Armor slots hold one item; the off-hand holds a full stack. */
    private static int limit(ItemStack item, int slot) {
        return slot == OFF_HAND_SLOT ? item.getMaxStackSize() : 1;
    }

    private static void setGear(Inventory view, int slot, ItemStack item) {
        view.setItem(slot, itemOrLabel(item, slot));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Editor editor)) return;
        for (int slot : event.getRawSlots()) {
            if (slot >= FIRST_ARMOR_SLOT && slot < editor.getInventory().getSize()) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof Editor editor)) return;
        sync(editor.handle);
        // The closing viewer still counts as one here.
        if (event.getInventory().getViewers().size() <= 1) open.remove(Names.key(editor.handle.name), editor);
    }
}
