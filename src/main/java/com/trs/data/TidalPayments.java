package com.trs.data;

import com.mojang.logging.LogUtils;
import com.trs.api.currency.TidalCurrencyApi;
import com.trs.currency.CurrencyRef;
import com.trs.registry.ModItems;
import com.trs.config.TidalPoolsConfig;
import com.trs.network.NetworkHandler;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

/** Redemption receipts and durable recovery of temporarily unavailable refunds. */
public final class TidalPayments {
    private static final Logger LOGGER = LogUtils.getLogger();

    private TidalPayments() {}

    public static PaymentTransaction redeem(ServerPlayer player, PlayerTidalData data, int level,
                                            CurrencyRef currency, int amount, boolean free,
                                            boolean requiresRefundSupport) {
        if (amount < 0) throw new IllegalArgumentException("Negative redemption price");
        if (free || amount == 0) return new PaymentTransaction(() -> {});
        ItemStack voucher = PlayerInventoryAccess.takeOne(player,
                stack -> stack.is(ModItems.getRedeemVoucher(level).asItem()));
        if (!voucher.isEmpty()) {
            return new PaymentTransaction(() -> RewardDelivery.giveOrDrop(player, voucher));
        }
        if (currency.isItem()) return TidalCurrencyApi.withdrawItemPayment(player, currency, amount);
        if (requiresRefundSupport && !TidalCurrencyApi.canGrant(currency)) {
            player.sendSystemMessage(Component.translatable("message.trs.payment_not_refundable"));
            return null;
        }
        if (!TidalCurrencyApi.consume(player, currency, amount)) return null;
        return new PaymentTransaction(() -> {
            // Persist the debt before trying an external provider. Never silently discard a refund.
            data.addPendingRefund(currency, amount);
            NetworkHandler.checkpointPlayerData(player, data);
            retryRefunds(player, data);
            if (data.getPendingRefunds().containsKey(currency)) {
                player.sendSystemMessage(Component.translatable("message.trs.payment_refund_pending"));
            }
        });
    }

    public static void retryRefunds(ServerPlayer player, PlayerTidalData data) {
        for (var entry : data.getPendingRefunds().entrySet()) {
            int amount = (int) Math.min(TidalPoolsConfig.MAX_PRICE, entry.getValue());
            if (TidalCurrencyApi.grant(player, entry.getKey(), amount)) {
                data.removePendingRefund(entry.getKey(), amount);
                NetworkHandler.checkpointPlayerData(player, data);
            } else {
                LOGGER.warn("TRS refund pending for {}: {} of {}", player.getUUID(), amount, entry.getKey());
            }
        }
    }
}
