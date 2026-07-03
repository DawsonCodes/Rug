package com.dawsoncodes.rug.util;

import com.dawsoncodes.rug.nms.ReflectionUtil;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Constructor;

/** Item helpers, including the GUI-placeholder marker that must never be saved or dropped. */
public final class Items {

    private static NamespacedKey placeholderKey;

    private Items() {
    }

    public static void init(Plugin plugin) {
        placeholderKey = new NamespacedKey(plugin, "slot_placeholder");
    }

    public static NamespacedKey placeholderKey() {
        return placeholderKey;
    }

    public static boolean isEmpty(ItemStack item) {
        if (item == null) return true;
        try {
            String name = item.getType().name();
            return name.equals("AIR") || name.equals("CAVE_AIR") || name.equals("VOID_AIR") || item.getAmount() <= 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Reflective variant for objects obtained through reflection. */
    public static boolean isEmpty(Object item) {
        if (item == null) return true;
        if (item instanceof ItemStack) return isEmpty((ItemStack) item);
        try {
            Object type = ReflectionUtil.invokeFlexible(item, "getType");
            String name = String.valueOf(type);
            return name.equalsIgnoreCase("AIR") || name.equalsIgnoreCase("CAVE_AIR") || name.equalsIgnoreCase("VOID_AIR");
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** True for Rug GUI buttons/labels/filler; these never enter a fake's inventory. */
    public static boolean isPlaceholder(ItemStack item) {
        if (item == null || placeholderKey == null) return false;
        try {
            ItemMeta meta = item.getItemMeta();
            return meta != null && meta.getPersistentDataContainer().has(placeholderKey, PersistentDataType.BYTE);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Returns the item if it is real content, or null for empty/placeholder items. */
    public static ItemStack contentOrNull(ItemStack item) {
        if (isEmpty(item) || isPlaceholder(item)) return null;
        return item;
    }

    /** Reflective ItemStack builder used by the visual backend. */
    public static Object makeItem(String materialName) {
        try {
            Class<?> materialClass = Class.forName("org.bukkit.Material");
            Object material = Enum.valueOf(materialClass.asSubclass(Enum.class), materialName);
            Class<?> itemStackClass = Class.forName("org.bukkit.inventory.ItemStack");
            Constructor<?> constructor = itemStackClass.getConstructor(materialClass, int.class);
            return constructor.newInstance(material, 1);
        } catch (Throwable throwable) {
            return null;
        }
    }
}
