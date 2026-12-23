package com.dawsoncodes.rug.gui;

import org.bukkit.Bukkit;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/** Marks an inventory as one of Rug's own menus, whatever its title says. */
abstract class RugMenu implements InventoryHolder {

    private final Inventory inventory;

    RugMenu(int size, String title) {
        inventory = Bukkit.createInventory(this, size, title);
    }

    @Override
    public final Inventory getInventory() {
        return inventory;
    }
}
