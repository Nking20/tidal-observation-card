package com.trs.api.currency;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Public integration point for currencies shown and consumed by TRS.
 * Implementations must perform all balance mutations on the server thread.
 */
public interface CurrencyProvider {
    ResourceLocation id();

    default boolean isAvailable() {
        return true;
    }

    String displayTranslationKey(ResourceLocation currencyId);

    int balance(ServerPlayer player, ResourceLocation currencyId);

    /** Returns false or throws without changing the balance if the entire debit cannot succeed. */
    boolean consume(ServerPlayer player, ResourceLocation currencyId, int amount);

    /** Whether this provider can credit balances as a reward. */
    default boolean canGrant(ResourceLocation currencyId) {
        return false;
    }

    /**
     * Credits a player's balance atomically, including failed-action refunds.
     * Returning false or throwing must leave the balance unchanged.
     */
    default boolean grant(ServerPlayer player, ResourceLocation currencyId, int amount) {
        return false;
    }

    /** Item used as the card icon; it is display-only and is never granted. */
    default ItemStack displayIcon(ResourceLocation currencyId) {
        return new ItemStack(Items.GOLD_NUGGET);
    }
}
