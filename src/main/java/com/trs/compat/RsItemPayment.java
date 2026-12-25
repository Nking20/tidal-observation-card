package com.trs.compat;

import com.mojang.logging.LogUtils;
import com.refinedmods.refinedstorage.RS;
import com.refinedmods.refinedstorage.api.network.INetwork;
import com.refinedmods.refinedstorage.api.network.IWirelessTransmitter;
import com.refinedmods.refinedstorage.api.network.security.Permission;
import com.refinedmods.refinedstorage.api.util.Action;
import com.refinedmods.refinedstorage.item.WirelessGridItem;
import com.trs.data.PaymentTransaction;
import com.trs.data.RewardDelivery;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fml.ModList;

/** Refined Storage 1.12.x wireless network payment. No UI or network session is opened. */
public final class RsItemPayment {
    private static final String MOD_ID = "refinedstorage";
    private static final ResourceLocation GRID = new ResourceLocation(MOD_ID, "wireless_grid");
    private static final ResourceLocation CREATIVE_GRID = new ResourceLocation(MOD_ID, "creative_wireless_grid");

    private RsItemPayment() {}
    public static boolean mayPayFromTerminal(Player player) {
        if (!ModList.get().isLoaded(MOD_ID)) return false;
        return player.getInventory().items.stream().anyMatch(RsItemPayment::isGrid) || isGrid(player.getOffhandItem());
    }
    private static boolean isGrid(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return GRID.equals(id) || CREATIVE_GRID.equals(id);
    }
    public static int available(ServerPlayer player, ItemStack item) {
        return mayPayFromTerminal(player) ? Loaded.quote(player, item, Integer.MAX_VALUE).available() : 0;
    }
    public static PaymentTransaction withdraw(ServerPlayer player, ItemStack item, int amount) {
        return mayPayFromTerminal(player) ? Loaded.withdraw(player, item, amount) : null;
    }

    private static final class Loaded {
        private record Quote(INetwork network, IEnergyStorage energy, int energyCost, int available) {}
        private static Quote quote(ServerPlayer player, ItemStack item, int amount) {
            Quote[] best = {new Quote(null, null, 0, 0)};
            var items = player.getInventory().items;
            for (int i = 0; i <= items.size(); i++) {
                ItemStack stack = i == items.size() ? player.getOffhandItem() : items.get(i);
                if (!isGrid(stack) || !(stack.getItem() instanceof WirelessGridItem grid)) continue;
                boolean usesEnergy = RS.SERVER_CONFIG.getWirelessGrid().getUseEnergy()
                        && grid.getType() != WirelessGridItem.Type.CREATIVE;
                int cost = usesEnergy ? RS.SERVER_CONFIG.getWirelessGrid().getExtractUsage() : 0;
                IEnergyStorage energy = usesEnergy ? stack.getCapability(ForgeCapabilities.ENERGY).orElse(null) : null;
                if (usesEnergy && (energy == null || energy.getEnergyStored() <= RS.SERVER_CONFIG.getWirelessGrid().getOpenUsage()
                        || energy.extractEnergy(cost, true) != cost)) continue;
                grid.applyNetwork(player.server, stack, network -> {
                    if (!canExtract(player, network)) return;
                    int available = network.extractItem(item, amount, Action.SIMULATE).getCount();
                    if (available > best[0].available()) best[0] = new Quote(network, energy, cost, available);
                }, error -> {});
                if (best[0].available() >= amount) break;
            }
            return best[0];
        }

        private static boolean canExtract(ServerPlayer player, INetwork network) {
            if (!network.canRun() || !network.getSecurityManager().hasPermission(Permission.MODIFY, player)
                    || !network.getSecurityManager().hasPermission(Permission.EXTRACT, player)) return false;
            // Same active-transmitter, dimension and spherical-range rule as NetworkItemManager.open.
            for (var entry : network.getNodeGraph().all()) {
                var node = entry.getNode();
                if (node instanceof IWirelessTransmitter transmitter && node.isActive()
                        && transmitter.getDimension().equals(player.level().dimension())) {
                    var origin = transmitter.getOrigin();
                    double dx = origin.getX() - player.getX();
                    double dy = origin.getY() - player.getY();
                    double dz = origin.getZ() - player.getZ();
                    if (Math.sqrt(dx * dx + dy * dy + dz * dz) < transmitter.getRange()) return true;
                }
            }
            return false;
        }

        private static PaymentTransaction withdraw(ServerPlayer player, ItemStack item, int amount) {
            Quote quote = quote(player, item, amount);
            if (quote.network() == null || quote.available() < amount || !canExtract(player, quote.network())) return null;
            ItemStack removed = quote.network().extractItem(item, amount, Action.PERFORM);
            if (removed.isEmpty()) return null;
            PaymentTransaction payment = new PaymentTransaction(() -> refund(player, quote.network(), removed));
            boolean paid = false;
            try {
                if (removed.getCount() != amount || !ItemStack.isSameItemSameTags(item, removed)) return null;
                if (quote.energyCost() > 0 && quote.energy().extractEnergy(quote.energyCost(), false) != quote.energyCost()) return null;
                player.getInventory().setChanged();
                paid = true;
                return payment;
            } finally {
                if (!paid) payment.close();
            }
        }

        private static void refund(ServerPlayer player, INetwork network, ItemStack removed) {
            ItemStack remaining = removed.copy();
            try {
                if (network.canRun() && network.getSecurityManager().hasPermission(Permission.INSERT, player)) {
                    remaining = network.insertItem(remaining, remaining.getCount(), Action.PERFORM);
                }
            } catch (RuntimeException ex) {
                LogUtils.getLogger().error("RS refund outcome uncertain for {}", player.getUUID(), ex);
                // Do not duplicate a potentially successful partial insert.
                throw new IllegalStateException("RS refund outcome uncertain", ex);
            }
            if (!remaining.isEmpty()) RewardDelivery.giveOrQueue(player, remaining);
        }
    }
}
