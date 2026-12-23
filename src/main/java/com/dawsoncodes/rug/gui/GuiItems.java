package com.dawsoncodes.rug.gui;

import com.dawsoncodes.rug.util.Items;
import com.dawsoncodes.rug.util.Text;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/** Shared GUI item builders. Every button hides vanilla stats and is marked as a placeholder. */
final class GuiItems {

    private GuiItems() {
    }

    /** A GUI button or label; the marker keeps it from ever being saved or dropped. */
    static ItemStack button(Material material, String name, String... lore) {
        return button(material, name, List.of(lore));
    }

    static ItemStack button(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> {
            meta.setDisplayName(name);
            meta.setLore(lore);
            meta.addItemFlags(ItemFlag.values());
            meta.getPersistentDataContainer().set(Items.PLACEHOLDER_KEY, PersistentDataType.BYTE, (byte) 1);
        });
        return item;
    }

    static ItemStack filler() {
        ItemStack pane = button(Material.GRAY_STAINED_GLASS_PANE, Text.COLOR + "8");
        pane.editMeta(meta -> meta.setHideTooltip(true));
        return pane;
    }

    static void fill(Inventory inventory) {
        ItemStack pane = filler();
        for (int slot = 0; slot < inventory.getSize(); slot++) inventory.setItem(slot, pane);
    }
}
