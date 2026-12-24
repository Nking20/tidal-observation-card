package com.trs.api.currency;

import com.trs.compat.VssCurrencyCompat;
import com.trs.compat.FtbCurrencyCompat;
import com.trs.compat.WirelessItemPayment;
import com.trs.currency.CurrencyRef;
import com.trs.data.PaymentTransaction;
import com.trs.data.RewardDelivery;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Registry and common operations for TRS currency integrations. */
public final class TidalCurrencyApi {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String IMC_REGISTER_PROVIDER = "register_currency_provider";
    private static final Map<ResourceLocation, CurrencyProvider> PROVIDERS = new LinkedHashMap<>();
    private static boolean bootstrapped;

    private TidalCurrencyApi() {}

    public static synchronized void bootstrap() {
        if (bootstrapped) return;
        registerProvider(new ItemCurrencyProvider());
        registerProvider(new VssCurrencyProvider());
        registerProvider(new FtbCurrencyProvider());
        bootstrapped = true;
    }

    public static synchronized void registerProvider(CurrencyProvider provider) {
        CurrencyProvider previous = PROVIDERS.putIfAbsent(provider.id(), provider);
        if (previous != null && previous != provider) {
            throw new IllegalStateException("Currency provider already registered: " + provider.id());
        }
    }

    public static Optional<CurrencyProvider> provider(CurrencyRef ref) {
        bootstrap();
        CurrencyProvider provider = PROVIDERS.get(ref.providerId());
        return provider != null && provider.isAvailable() ? Optional.of(provider) : Optional.empty();
    }

    public static int totalBalance(ServerPlayer player, CurrencyRef ref) {
        try {
            return provider(ref).map(value -> Math.max(0, value.balance(player, ref.currencyId()))).orElse(0);
        } catch (RuntimeException ex) {
            LOGGER.error("TRS currency balance lookup failed for {}: {}", player.getUUID(), ref, ex);
            return 0;
        }
    }

    public static boolean consume(ServerPlayer player, CurrencyRef ref, int amount) {
        if (amount < 0) throw new IllegalArgumentException("Negative currency debit");
        try {
            return amount == 0 || provider(ref).map(value -> value.consume(player, ref.currencyId(), amount)).orElse(false);
        } catch (RuntimeException ex) {
            LOGGER.error("TRS currency debit failed for {}: {}", player.getUUID(), ref, ex);
            return false;
        }
    }

    /** Retains the original stacks and payment sources until a redemption succeeds. */
    public static PaymentTransaction withdrawItemPayment(ServerPlayer player, CurrencyRef ref, int amount) {
        if (!ref.isItem() || amount < 0) throw new IllegalArgumentException("Invalid item payment");
        try {
            return ItemCurrencyProvider.withdraw(player, ref.currencyId(), amount);
        } catch (RuntimeException ex) {
            LOGGER.error("TRS item payment failed for {}: {}", player.getUUID(), ref, ex);
            return null;
        }
    }

    public static boolean canGrant(CurrencyRef ref) {
        try {
            return provider(ref).map(value -> value.canGrant(ref.currencyId())).orElse(false);
        } catch (RuntimeException ex) {
            LOGGER.error("TRS currency credit capability lookup failed: {}", ref, ex);
            return false;
        }
    }

    public static boolean grant(ServerPlayer player, CurrencyRef ref, int amount) {
        if (amount < 0) throw new IllegalArgumentException("Negative currency credit");
        try {
            return amount == 0 || provider(ref).map(value -> value.grant(player, ref.currencyId(), amount)).orElse(false);
        } catch (RuntimeException ex) {
            LOGGER.error("TRS currency credit failed for {}: {}", player.getUUID(), ref, ex);
            return false;
        }
    }

    public static ItemStack displayIcon(CurrencyRef ref) {
        return provider(ref).map(value -> value.displayIcon(ref.currencyId()).copy())
                .filter(stack -> !stack.isEmpty()).orElseGet(() -> new ItemStack(Items.GOLD_NUGGET));
    }

    public static String displayTranslationKey(CurrencyRef ref) {
        return provider(ref).map(value -> value.displayTranslationKey(ref.currencyId())).orElse("");
    }

    private static final class ItemCurrencyProvider implements CurrencyProvider {
        @Override
        public ResourceLocation id() {
            return CurrencyRef.ITEM_PROVIDER;
        }

        @Override
        public String displayTranslationKey(ResourceLocation currencyId) {
            Item item = BuiltInRegistries.ITEM.get(currencyId);
            return item == Items.AIR ? "" : item.getDescriptionId();
        }

        @Override
        public int balance(ServerPlayer player, ResourceLocation currencyId) {
            Item item = BuiltInRegistries.ITEM.get(currencyId);
            if (item == Items.AIR) return 0;
            long total = carriedBalance(player, currencyId) + WirelessItemPayment.available(player, item);
            return (int) Math.min(Integer.MAX_VALUE, total);
        }

        private static long carriedBalance(ServerPlayer player, ResourceLocation currencyId) {
            long total = count(player.getInventory().items, currencyId);
            return total + count(player.getInventory().offhand, currencyId);
        }

        @Override
        public boolean consume(ServerPlayer player, ResourceLocation currencyId, int amount) {
            PaymentTransaction payment = withdraw(player, currencyId, amount);
            if (payment == null) return false;
            payment.commit();
            return true;
        }

        private static PaymentTransaction withdraw(ServerPlayer player, ResourceLocation currencyId, int amount) {
            if (amount == 0) return new PaymentTransaction(() -> {});
            Item item = BuiltInRegistries.ITEM.get(currencyId);
            if (item == Items.AIR) return null;
            int carried = (int) Math.min(amount, carriedBalance(player, currencyId));
            PaymentTransaction network = carried == amount ? null : WirelessItemPayment.withdraw(player, item, amount - carried);
            if (carried < amount && network == null) return null;
            List<ItemStack> taken = new ArrayList<>();
            PaymentTransaction payment = new PaymentTransaction(() -> {
                try {
                    if (network != null) network.close();
                } finally {
                    for (ItemStack stack : taken) RewardDelivery.giveOrDrop(player, stack);
                }
            });
            boolean paid = false;
            try {
                int remaining = take(player.getInventory().items, currencyId, carried, taken);
                remaining = take(player.getInventory().offhand, currencyId, remaining, taken);
                player.getInventory().setChanged();
                paid = remaining == 0;
                return paid ? payment : null;
            } finally {
                if (!paid) payment.close();
            }
        }

        @Override
        public boolean canGrant(ResourceLocation currencyId) {
            return BuiltInRegistries.ITEM.get(currencyId) != Items.AIR;
        }

        @Override
        public boolean grant(ServerPlayer player, ResourceLocation currencyId, int amount) {
            Item item = BuiltInRegistries.ITEM.get(currencyId);
            if (amount <= 0) return true;
            if (item == Items.AIR) return false;
            int remaining = amount;
            while (remaining > 0) {
                ItemStack stack = new ItemStack(item, Math.min(remaining, item.getDefaultMaxStackSize()));
                remaining -= stack.getCount();
                RewardDelivery.giveOrDrop(player, stack);
            }
            return true;
        }

        @Override
        public ItemStack displayIcon(ResourceLocation currencyId) {
            Item item = BuiltInRegistries.ITEM.get(currencyId);
            return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
        }

        private static long count(Iterable<ItemStack> stacks, ResourceLocation currencyId) {
            long total = 0L;
            for (ItemStack stack : stacks) {
                if (!stack.isEmpty() && currencyId.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                    total += stack.getCount();
                }
            }
            return total;
        }

        private static int take(Iterable<ItemStack> stacks, ResourceLocation currencyId, int remaining, List<ItemStack> taken) {
            for (ItemStack stack : stacks) {
                if (remaining <= 0) break;
                if (stack.isEmpty() || !currencyId.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) continue;
                int removed = Math.min(stack.getCount(), remaining);
                taken.add(stack.split(removed));
                remaining -= removed;
            }
            return remaining;
        }
    }

    private static final class VssCurrencyProvider implements CurrencyProvider {
        @Override
        public ResourceLocation id() {
            return CurrencyRef.VSS_PROVIDER;
        }

        @Override
        public boolean isAvailable() {
            return VssCurrencyCompat.isAvailable();
        }

        @Override
        public String displayTranslationKey(ResourceLocation currencyId) {
            return "currency.trs.vss_money";
        }

        @Override
        public int balance(ServerPlayer player, ResourceLocation currencyId) {
            return VssCurrencyCompat.getBalance(player);
        }

        @Override
        public boolean consume(ServerPlayer player, ResourceLocation currencyId, int amount) {
            return VssCurrencyCompat.consume(player, amount);
        }

        @Override
        public boolean canGrant(ResourceLocation currencyId) {
            return VssCurrencyCompat.canGrant();
        }

        @Override
        public boolean grant(ServerPlayer player, ResourceLocation currencyId, int amount) {
            return VssCurrencyCompat.grant(player, amount);
        }
    }

    private static final class FtbCurrencyProvider implements CurrencyProvider {
        @Override
        public ResourceLocation id() {
            return CurrencyRef.FTB_PROVIDER;
        }

        @Override
        public boolean isAvailable() {
            return FtbCurrencyCompat.isAvailable();
        }

        @Override
        public String displayTranslationKey(ResourceLocation currencyId) {
            return "currency.trs.ftb_library";
        }

        @Override
        public int balance(ServerPlayer player, ResourceLocation currencyId) {
            return FtbCurrencyCompat.getBalance(player);
        }

        @Override
        public boolean consume(ServerPlayer player, ResourceLocation currencyId, int amount) {
            return FtbCurrencyCompat.consume(player, amount);
        }

        @Override
        public boolean canGrant(ResourceLocation currencyId) {
            return FtbCurrencyCompat.canGrant();
        }

        @Override
        public boolean grant(ServerPlayer player, ResourceLocation currencyId, int amount) {
            return FtbCurrencyCompat.grant(player, amount);
        }
    }
}
