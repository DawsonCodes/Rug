package com.dawsoncodes.rug.fakeplayer;

import com.dawsoncodes.rug.Rug;
import com.dawsoncodes.rug.nms.NmsMovement;
import com.dawsoncodes.rug.nms.NmsPackets;
import com.dawsoncodes.rug.nms.ReflectionUtil;
import com.dawsoncodes.rug.util.Items;
import com.dawsoncodes.rug.util.Sounds;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;

import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;

/**
 * Fake-player inventory/equipment behaviour: keeping the held item synced to
 * viewers and the manual item-pickup loop (a clientless player never picks up
 * items by itself).
 */
public final class FakePlayerInventory {

    private final Rug plugin;

    public FakePlayerInventory(Rug plugin) {
        this.plugin = plugin;
    }

    /** Periodic upkeep for one living NMS fake: pickup + equipment refresh. */
    public void tick(FakePlayerHandle handle) {
        if (!(handle.bukkitPlayer instanceof Player)) return;
        Player player = (Player) handle.bukkitPlayer;
        // Never fight the inventory editor while a viewer has this fake open.
        if (plugin.editor().isBeingEdited(handle.name)) return;
        manuallyPickupNearbyItems(player);
        syncFakeEquipment(handle);
        // Applies armor attribute modifiers + queues vanilla equipment packets;
        // a clientless player never runs the aiStep that normally does this.
        NmsMovement.detectEquipmentUpdates(player);
    }

    public void syncFakeEquipment(FakePlayerHandle handle) {
        if (handle == null) return;
        syncFakeEquipmentObjects(handle.bukkitPlayer, handle.nmsPlayer);
    }

    public void refreshFakePlayerEquipment(Player player) {
        if (player == null) return;
        Object nms = ReflectionUtil.invokeFirst(player, new String[]{"getHandle"}, new Class[]{}, new Object[]{});
        syncFakeEquipmentObjects(player, nms);
        NmsMovement.detectEquipmentUpdates(player);
    }

    /**
     * Keeps the visible held item honest. If the hand is empty, selects the first
     * non-empty hotbar slot (without shuffling storage around, so it never fights
     * inventory edits), then broadcasts the hand to viewers.
     */
    public void syncFakeEquipmentObjects(Object bukkitPlayer, Object nmsPlayer) {
        if (!(bukkitPlayer instanceof Player)) return;
        try {
            Player player = (Player) bukkitPlayer;
            ReflectionUtil.invokeIfExists(player, "setCanPickupItems", new Class[]{boolean.class}, true);
            Object inv = ReflectionUtil.invokeFlexible(player, "getInventory");
            if (inv == null) return;
            Object main = null;
            try {
                main = ReflectionUtil.invokeFlexible(inv, "getItemInMainHand");
            } catch (Throwable ignored) {
            }
            if (Items.isEmpty(main)) {
                for (int i = 0; i < 9; i++) {
                    Object item = null;
                    try {
                        item = ReflectionUtil.invokeFlexible(inv, "getItem", Integer.valueOf(i));
                    } catch (Throwable ignored) {
                    }
                    if (!Items.isEmpty(item)) {
                        try {
                            ReflectionUtil.invokeFlexible(inv, "setHeldItemSlot", Integer.valueOf(i));
                        } catch (Throwable ignored) {
                        }
                        main = item;
                        break;
                    }
                }
            }
            if (main != null && !Items.isEmpty(main)) {
                setNmsMainHand(nmsPlayer, main);
                NmsPackets.broadcastMainHandPacket(player, nmsPlayer, main);
            }
            try {
                ReflectionUtil.invokeFlexible(player, "updateInventory");
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
    }

    private void setNmsMainHand(Object nmsPlayer, Object bukkitItem) {
        if (nmsPlayer == null || bukkitItem == null) return;
        try {
            Object nmsItem = bukkitItem;
            try {
                Class<?> craftItem = Class.forName("org.bukkit.craftbukkit.inventory.CraftItemStack");
                Class<?> itemStackClass = Class.forName("org.bukkit.inventory.ItemStack");
                nmsItem = craftItem.getMethod("asNMSCopy", itemStackClass).invoke(null, bukkitItem);
            } catch (Throwable ignored) {
            }
            Object slot = NmsPackets.equipmentSlotMainHand();
            if (slot == null || nmsItem == null) return;
            for (Method method : ReflectionUtil.allMethods(nmsPlayer.getClass())) {
                Class<?>[] types = method.getParameterTypes();
                if (types.length == 2 && types[0].isInstance(slot) && types[1].isInstance(nmsItem)) {
                    method.setAccessible(true);
                    method.invoke(nmsPlayer, slot, nmsItem);
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ pickup

    public void manuallyPickupNearbyItems(Player fake) {
        if (fake == null || !FakeTags.isNmsFakeEntity(fake)) return;
        if (FakeTags.hasTag(fake, FakeTags.REMOVING_TAG)) return;
        try {
            // Tighter, roughly vanilla pickup reach so items aren't vacuumed from
            // a wide area. Real players only grab items about a block away.
            Object nearby = ReflectionUtil.invokeFlexible(fake, "getNearbyEntities",
                    Double.valueOf(1.0d), Double.valueOf(0.8d), Double.valueOf(1.0d));
            if (!(nearby instanceof Iterable)) return;
            boolean changed = false;
            for (Object entity : new ArrayList<Object>((Collection<?>) nearby)) {
                if (entity == null) continue;
                boolean isItem = false;
                try {
                    Class<?> itemClass = Class.forName("org.bukkit.entity.Item");
                    isItem = itemClass.isInstance(entity);
                } catch (Throwable ignored) {
                    String typeName = String.valueOf(safeType(entity));
                    isItem = "DROPPED_ITEM".equalsIgnoreCase(typeName) || "ITEM".equalsIgnoreCase(typeName);
                }
                if (!isItem) continue;
                // Respect the item's pickup delay so freshly dropped/thrown items
                // aren't snatched instantly; this is what makes pickup feel normal.
                try {
                    Object delay = ReflectionUtil.invokeFlexible(entity, "getPickupDelay");
                    if (delay instanceof Number && ((Number) delay).intValue() > 0) continue;
                } catch (Throwable ignored) {
                }
                Object stack = null;
                try {
                    stack = ReflectionUtil.invokeFlexible(entity, "getItemStack");
                } catch (Throwable ignored) {
                }
                if (stack == null || Items.isEmpty(stack)) continue;
                if (storeItemInFakeInventory(fake, stack)) {
                    try {
                        ReflectionUtil.invokeFlexible(entity, "remove");
                    } catch (Throwable ignored) {
                    }
                    changed = true;
                }
                // If the inventory is full, storeItemInFakeInventory returns false
                // and the item stays in the world.
            }
            if (changed) {
                playPickupSound(fake);
                refreshFakePlayerEquipment(fake);
            }
        } catch (Throwable ignored) {
        }
    }

    private Object safeType(Object entity) {
        try {
            return ReflectionUtil.invokeFlexible(entity, "getType");
        } catch (Throwable ignored) {
            return null;
        }
    }

    public boolean storeItemInFakeInventory(Player fake, Object itemStack) {
        try {
            Object inv = ReflectionUtil.invokeFlexible(fake, "getInventory");
            if (inv == null || itemStack == null) return false;
            try {
                Class<?> itemStackClass = Class.forName("org.bukkit.inventory.ItemStack");
                Object array = Array.newInstance(itemStackClass, 1);
                Array.set(array, 0, itemStack);
                Object result = ReflectionUtil.invokeFlexible(inv, "addItem", array);
                if (result instanceof Map) return ((Map<?, ?>) result).isEmpty();
                return true;
            } catch (Throwable ignored) {
            }
            try {
                Object firstEmpty = ReflectionUtil.invokeFlexible(inv, "firstEmpty");
                int slot = ((Number) firstEmpty).intValue();
                if (slot >= 0) {
                    ReflectionUtil.invokeFlexible(inv, "setItem", Integer.valueOf(slot), itemStack);
                    return true;
                }
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private void playPickupSound(Player fake) {
        try {
            Sound sound = Sounds.resolve(new String[]{"ENTITY_ITEM_PICKUP", "ITEM_PICKUP"});
            if (sound == null) return;
            Location loc = fake.getLocation();
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                if (FakeTags.isLikelyFakeOnlinePlayer(viewer)) continue;
                try {
                    viewer.playSound(loc, sound, SoundCategory.PLAYERS, 0.3f, 1.6f);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
