package com.trs.data;

import com.mojang.logging.LogUtils;
import com.trs.network.NetworkHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/** Delivers the original components, retaining any quantity the world declines to spawn. */
public final class RewardDelivery {
    private RewardDelivery() {}

    public static void giveOrDrop(ServerPlayer player, ItemStack reward) {
        if (reward.isEmpty()) return;
        ItemStack remaining = reward.copy();
        deliver(player, remaining);
        if (!remaining.isEmpty()) {
            PlayerTidalData data = NetworkHandler.getOrCreateData(player);
            data.queueItems(remaining);
            NetworkHandler.savePlayerData(player, data);
        }
    }

    public static boolean retryPending(ServerPlayer player, PlayerTidalData data) {
        boolean changed = false;
        var iterator = data.pendingItems().iterator();
        while (iterator.hasNext()) {
            ItemStack stack = iterator.next();
            int before = stack.getCount();
            deliver(player, stack);
            changed |= before != stack.getCount();
            if (stack.isEmpty()) iterator.remove();
        }
        return changed;
    }

    private static void deliver(ServerPlayer player, ItemStack remaining) {
        var inventory = player.getInventory();
        // Inventory.add may discard overflow for players with infinite materials.
        while (!remaining.isEmpty()) {
            int slot = inventory.getSlotWithRemainingSpace(remaining);
            if (slot < 0) slot = inventory.getFreeSlot();
            if (slot < 0) break;
            ItemStack existing = inventory.getItem(slot);
            int max = Math.min(inventory.getMaxStackSize(), remaining.getMaxStackSize());
            int count = Math.min(remaining.getCount(), max - existing.getCount());
            if (existing.isEmpty()) inventory.setItem(slot, remaining.split(count));
            else {
                existing.grow(count);
                remaining.shrink(count);
            }
        }
        inventory.setChanged();
        while (!remaining.isEmpty()) {
            int count = Math.min(remaining.getCount(), remaining.getMaxStackSize());
            var drop = new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(),
                    remaining.copyWithCount(count));
            drop.setDefaultPickUpDelay();
            try {
                if (!player.serverLevel().addFreshEntity(drop)) break;
            } catch (RuntimeException error) {
                LogUtils.getLogger().warn("Could not spawn TRS item delivery for {}", player.getUUID(), error);
                break;
            }
            remaining.shrink(count);
        }
    }
}
