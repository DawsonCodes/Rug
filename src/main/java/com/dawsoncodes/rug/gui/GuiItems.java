package com.dawsoncodes.rug.gui;

import com.dawsoncodes.rug.util.Items;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.Collections;
import java.util.List;

/** Shared GUI item builders. Every button hides vanilla stats and is PDC-marked. */
public final class GuiItems {

    private GuiItems() {
    }

    /** Hides vanilla tooltips (attack damage, attributes, enchants, etc.). */
    public static void hideItemDetails(ItemMeta meta) {
        if (meta == null) return;
        try {
            meta.addItemFlags(ItemFlag.values());
        } catch (Throwable ignored) {
        }
    }

    /** A non-editable GUI button marked with the placeholder key (never saved/dropped). */
    public static ItemStack button(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material, 1);
        try {
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(name);
                if (lore != null && !lore.isEmpty()) meta.setLore(lore);
                hideItemDetails(meta);
                try {
                    meta.getPersistentDataContainer().set(Items.placeholderKey(), PersistentDataType.BYTE, (byte) 1);
                } catch (Throwable ignored) {
                }
                item.setItemMeta(meta);
            }
        } catch (Throwable ignored) {
        }
        return item;
    }

    public static void put(Inventory inv, int slot, Material material, String name, List<String> lore) {
        try {
            inv.setItem(slot, button(material, name, lore));
        } catch (Throwable ignored) {
        }
    }

    public static ItemStack filler() {
        return button(Material.GRAY_STAINED_GLASS_PANE, String.valueOf(com.dawsoncodes.rug.util.Text.COLOR) + "8", Collections.<String>emptyList());
    }

    /** Fills every slot of the inventory with filler panes (sized correctly). */
    public static void fill(Inventory inv) {
        try {
            ItemStack pane = filler();
            for (int i = 0; i < inv.getSize(); i++) {
                try {
                    inv.setItem(i, pane);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
