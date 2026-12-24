package com.trs.compat;

import com.mojang.logging.LogUtils;
import com.refinedmods.refinedstorage.api.core.Action;
import com.refinedmods.refinedstorage.api.network.Network;
import com.refinedmods.refinedstorage.api.network.energy.EnergyNetworkComponent;
import com.refinedmods.refinedstorage.api.network.storage.StorageNetworkComponent;
import com.refinedmods.refinedstorage.api.resource.ResourceKey;
import com.refinedmods.refinedstorage.common.Platform;
import com.refinedmods.refinedstorage.common.api.RefinedStorageApi;
import com.refinedmods.refinedstorage.common.api.security.SecurityHelper;
import com.refinedmods.refinedstorage.common.api.storage.PlayerActor;
import com.refinedmods.refinedstorage.common.api.support.network.item.NetworkItemContext;
import com.refinedmods.refinedstorage.common.security.BuiltinPermission;
import com.refinedmods.refinedstorage.common.support.slotreference.InventorySlotReferenceProvider;
import com.trs.data.PaymentTransaction;
import com.trs.data.RewardDelivery;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;

import java.util.HashSet;
import java.util.Set;

public final class RsItemPayment {
    private static final String MOD_ID = "refinedstorage";
    private static final ResourceLocation GRID = ResourceLocation.fromNamespaceAndPath(MOD_ID, "wireless_grid");
    private static final ResourceLocation CREATIVE_GRID = ResourceLocation.fromNamespaceAndPath(MOD_ID, "creative_wireless_grid");

    private RsItemPayment() {}

    public static boolean mayPayFromTerminal(Player player) {
        if (!ModList.get().isLoaded(MOD_ID)) return false;
        return player.getInventory().items.stream().anyMatch(RsItemPayment::isGrid)
                || isGrid(player.getOffhandItem());
    }

    private static boolean isGrid(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return GRID.equals(id) || CREATIVE_GRID.equals(id);
    }

    public static int available(ServerPlayer player, Item item) {
        return mayPayFromTerminal(player) ? Loaded.available(player, item) : 0;
    }

    public static PaymentTransaction withdraw(ServerPlayer player, Item item, int amount) {
        return mayPayFromTerminal(player) ? Loaded.withdraw(player, item, amount) : null;
    }

    private static final class Loaded {
        private static final RefinedStorageApi API = RefinedStorageApi.INSTANCE;
        private static final InventorySlotReferenceProvider SLOTS = new InventorySlotReferenceProvider();

        private static int available(ServerPlayer player, Item item) {
            var resource = API.getItemResourceFactory().create(item.getDefaultInstance()).orElse(null);
            if (resource == null) return 0;
            return (int) findPayment(player, resource.resource(), Integer.MAX_VALUE, false).available();
        }

        private static PaymentTransaction withdraw(ServerPlayer player, Item item, int amount) {
            var resource = API.getItemResourceFactory().create(item.getDefaultInstance()).orElse(null);
            if (resource == null) return null;
            Quote quote = findPayment(player, resource.resource(), amount, true);
            if (quote.available() < amount) return null;
            PlayerActor actor = new PlayerActor(player);
            ResourceKey key = resource.resource();
            long removed = quote.storage().extract(key, amount, Action.EXECUTE, actor);
            PaymentTransaction payment = new PaymentTransaction(() -> refund(player, item, key, quote, actor, removed));
            boolean paid = false;
            try {
                if (removed != amount) return null;
                quote.context().drainEnergy(Platform.INSTANCE.getConfig().getWirelessGrid().getExtractEnergyUsage());
                player.getInventory().setChanged();
                paid = true;
                return payment;
            } finally {
                if (!paid) payment.close();
            }
        }

        private static Quote findPayment(ServerPlayer player, ResourceKey key, int amount, boolean exact) {
            Set<Item> terminals = new HashSet<>();
            terminals.add(BuiltInRegistries.ITEM.get(GRID));
            terminals.add(BuiltInRegistries.ITEM.get(CREATIVE_GRID));
            terminals.remove(Items.AIR);
            var actor = new PlayerActor(player);
            Quote best = new Quote(null, null, null, 0);
            for (var slot : SLOTS.find(player, terminals)) {
                ItemStack stack = slot.resolve(player).orElse(ItemStack.EMPTY);
                if (!isGrid(stack)) continue;
                NetworkItemContext context = API.getNetworkItemHelper().createContext(stack, player, slot);
                if (!context.isActive()) continue;
                // The standard resolver enforces binding, loaded chunks and transmitter coverage.
                Network network = context.resolveNetwork().orElse(null);
                if (network == null || !isPowered(network)
                        || !SecurityHelper.isAllowed(player, BuiltinPermission.OPEN, network)
                        || !SecurityHelper.isAllowed(player, BuiltinPermission.EXTRACT, network)) continue;
                var storage = network.getComponent(StorageNetworkComponent.class);
                long available = storage.extract(key, amount, Action.SIMULATE, actor);
                if (available >= amount && exact) return new Quote(network, storage, context, available);
                if (available > best.available()) best = new Quote(network, storage, context, available);
            }
            return best;
        }

        private static boolean isPowered(Network network) {
            return !API.isEnergyRequired() || network.getComponent(EnergyNetworkComponent.class).getStored() > 0;
        }

        private static void refund(ServerPlayer player, Item item, ResourceKey key, Quote quote,
                                   PlayerActor actor, long remaining) {
            if (remaining <= 0) return;
            try {
                if (quote.context().resolveNetwork().orElse(null) == quote.network()
                        && SecurityHelper.isAllowed(player, BuiltinPermission.INSERT, quote.network())) {
                    remaining -= quote.storage().insert(key, remaining, Action.EXECUTE, actor);
                }
            } catch (RuntimeException ex) {
                LogUtils.getLogger().warn("Unable to return TRS payment to RS for {}", player.getUUID(), ex);
            }
            if (remaining > 0) RewardDelivery.giveOrDrop(player, new ItemStack(item, (int) remaining));
        }

        private record Quote(Network network, StorageNetworkComponent storage,
                             NetworkItemContext context, long available) {}
    }
}
