package com.dawsoncodes.rug.util;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;

/** Item helpers, including the GUI marker that must never be saved or dropped. */
public final class Items {

    public static final NamespacedKey PLACEHOLDER_KEY = new NamespacedKey("rug", "slot_placeholder");

    private Items() {
    }

    public static boolean isEmpty(ItemStack item) {
        return item == null || item.isEmpty();
    }

    /** True for Rug GUI buttons/labels/filler; these never enter a fake's inventory. */
    public static boolean isPlaceholder(ItemStack item) {
        return !isEmpty(item) && item.getPersistentDataContainer().has(PLACEHOLDER_KEY);
    }

    /** Returns the item if it is real content, or null for empty/placeholder items. */
    public static ItemStack contentOrNull(ItemStack item) {
        return isEmpty(item) || isPlaceholder(item) ? null : item;
    }
}
