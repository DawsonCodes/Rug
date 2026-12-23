package com.dawsoncodes.rug.fakeplayer;

import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.EnumMap;
import java.util.Map;

/** Held-item behaviour. Pickup, armor, and equipment updates are plain vanilla. */
public final class FakePlayerInventory {

    private static final EquipmentSlot[] VISIBLE_SLOTS = {
            EquipmentSlot.HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD,
            EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private FakePlayerInventory() {
    }

    /** With an empty hand, a bot holds its first hotbar item so you can see it. */
    public static void holdSomething(Player fake) {
        PlayerInventory inventory = fake.getInventory();
        if (!inventory.getItemInMainHand().isEmpty()) return;
        for (int slot = 0; slot < 9; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item != null && !item.isEmpty()) {
                inventory.setHeldItemSlot(slot);
                return;
            }
        }
    }

    /** Sends the bot's current equipment to everyone who can see it. */
    public static void resendEquipment(Player fake) {
        Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
        for (EquipmentSlot slot : VISIBLE_SLOTS) equipment.put(slot, fake.getInventory().getItem(slot));
        for (Player viewer : fake.getTrackedBy()) viewer.sendEquipmentChange(fake, equipment);
    }
}
