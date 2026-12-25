package com.trs.compat;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.helpers.WirelessTerminalMenuHost;
import appeng.items.tools.powered.WirelessTerminalItem;
import com.mojang.logging.LogUtils;
import com.trs.data.PaymentTransaction;
import com.trs.data.RewardDelivery;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

import java.util.function.Predicate;

/** Accesses ME storage through the same terminal host as AE2's wireless menu. */
public final class Ae2ItemPayment {
    private static final ResourceLocation TERMINAL = new ResourceLocation("ae2", "wireless_terminal");
    private static final ResourceLocation CRAFTING_TERMINAL = new ResourceLocation("ae2", "wireless_crafting_terminal");

    private Ae2ItemPayment() {}

    public static boolean mayPayFromTerminal(Player player) {
        if (!ModList.get().isLoaded("ae2")) return false;
        return player.getInventory().items.stream().anyMatch(Ae2ItemPayment::isTerminal)
                || isTerminal(player.getOffhandItem());
    }

    public static int available(ServerPlayer player, ItemStack item) {
        return mayPayFromTerminal(player) ? Loaded.available(player, item) : 0;
    }

    static Withdrawal withdraw(ServerPlayer player, ItemStack item, int amount) {
        return mayPayFromTerminal(player) ? Loaded.withdraw(player, item, amount) : Withdrawal.UNAVAILABLE;
    }

    record Withdrawal(PaymentTransaction payment, boolean attemptedDebit) {
        private static final Withdrawal UNAVAILABLE = new Withdrawal(null, false);
    }

    private static boolean isTerminal(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return TERMINAL.equals(id) || CRAFTING_TERMINAL.equals(id);
    }

    // The JVM only loads AE2 types after the optional mod check.
    private static final class Loaded {
        private static int available(ServerPlayer player, ItemStack item) {
            AEItemKey key = AEItemKey.of(item);
            long[] maximum = {0};
            visitTerminals(player, host -> {
                maximum[0] = Math.max(maximum[0], extract(host, key, Integer.MAX_VALUE, Actionable.SIMULATE));
                return maximum[0] == Integer.MAX_VALUE;
            });
            return (int) maximum[0];
        }

        private static Withdrawal withdraw(ServerPlayer player, ItemStack item, int amount) {
            AEItemKey key = AEItemKey.of(item);
            WirelessTerminalMenuHost host = visitTerminals(player,
                    candidate -> extract(candidate, key, amount, Actionable.SIMULATE) == amount);
            if (host == null) return Withdrawal.UNAVAILABLE;
            MEStorage storage = host.getInventory();
            IActionSource source = IActionSource.ofPlayer(player, host);
            long removed = StorageHelper.poweredExtraction(host, storage, key, amount, source);
            if (removed == 0) return Withdrawal.UNAVAILABLE;
            if (removed != amount) {
                refund(player, storage, source, key, removed);
                return new Withdrawal(null, true);
            }
            player.getInventory().setChanged();
            return new Withdrawal(new PaymentTransaction(() -> refund(player, storage, source, key, removed)), true);
        }

        private static long extract(WirelessTerminalMenuHost host, AEItemKey key, int amount, Actionable action) {
            return StorageHelper.poweredExtraction(host, host.getInventory(), key, amount,
                    IActionSource.ofPlayer(host.getPlayer(), host), action);
        }

        private static WirelessTerminalMenuHost visitTerminals(ServerPlayer player, Predicate<WirelessTerminalMenuHost> match) {
            var items = player.getInventory().items;
            for (int slot = 0; slot <= items.size(); slot++) {
                boolean offhand = slot == items.size();
                ItemStack stack = offhand ? player.getOffhandItem() : items.get(slot);
                if (!isTerminal(stack) || !(stack.getItem() instanceof WirelessTerminalItem terminal)) continue;
                int inventorySlot = offhand ? items.size() + player.getInventory().armor.size() : slot;
                if (!terminal.hasPower(player, 0.5, stack)) continue;
                var menuHost = terminal.getMenuHost(player, inventorySlot, stack, null);
                if (menuHost instanceof WirelessTerminalMenuHost host
                        && host.getActionableNode() != null && host.getActionableNode().isActive()
                        && host.getInventory() != null && host.rangeCheck() && match.test(host)) return host;
            }
            return null;
        }

        private static void refund(ServerPlayer player, MEStorage storage, IActionSource source, AEItemKey key, long remaining) {
            if (remaining <= 0) return;
            try {
                remaining -= storage.insert(key, remaining, Actionable.MODULATE, source);
            } catch (RuntimeException ex) {
                LogUtils.getLogger().error("AE2 refund outcome uncertain for {}", player.getUUID(), ex);
                throw new IllegalStateException("AE2 refund outcome uncertain", ex);
            }
            while (remaining > 0) {
                int count = (int) Math.min(remaining, key.getMaxStackSize());
                RewardDelivery.giveOrQueue(player, key.toStack(count));
                remaining -= count;
            }
        }
    }
}
