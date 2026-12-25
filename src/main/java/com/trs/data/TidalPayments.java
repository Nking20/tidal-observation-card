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
            return new PaymentTransaction(() -> RewardDelivery.giveOrQueue(player, voucher));
        }
        if (currency.isItem()) return TidalCurrencyApi.withdrawItemPayment(player, currency, amount);
        if (requiresRefundSupport && !TidalCurrencyApi.canGrant(currency)) {
            player.sendSystemMessage(Component.translatable("message.trs.payment_not_refundable"));
            return null;
        }
        if (!consume(player, data, currency, amount)) return null;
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

    /** A provider cannot report the outcome of a call interrupted by process death. */
    public static boolean consume(ServerPlayer player, PlayerTidalData data, CurrencyRef currency, int amount) {
        if (amount == 0 || currency.isItem()) return TidalCurrencyApi.consume(player, currency, amount);
        if (data.externalTransfer() != null) return false;
        data.setExternalTransfer(new PlayerTidalData.ExternalTransfer(currency, amount, true));
        NetworkHandler.checkpointPlayerData(player, data);
        boolean charged;
        try {
            charged = TidalCurrencyApi.provider(currency)
                    .map(provider -> provider.consume(player, currency.currencyId(), amount)).orElse(false);
        } catch (RuntimeException unknown) {
            LOGGER.error("TRS external debit needs reconciliation for {}: {}", player.getUUID(), data.externalTransfer(), unknown);
            return false;
        }
        data.setExternalTransfer(null);
        // On success the caller checkpoints the card and clears this receipt in the same save.
        if (!charged) NetworkHandler.checkpointPlayerData(player, data);
        return charged;
    }

    public static void retryRefunds(ServerPlayer player, PlayerTidalData data) {
        if (data.externalTransfer() != null) {
            LOGGER.warn("TRS external transfer requires reconciliation for {}: {}", player.getUUID(), data.externalTransfer());
            return;
        }
        for (var entry : data.getPendingRefunds().entrySet()) {
            int amount = (int) Math.min(TidalPoolsConfig.MAX_PRICE, entry.getValue());
            CurrencyRef currency = entry.getKey();
            data.removePendingRefund(currency, amount);
            if (!currency.isItem()) {
                data.setExternalTransfer(new PlayerTidalData.ExternalTransfer(currency, amount, false));
                NetworkHandler.checkpointPlayerData(player, data);
            }
            boolean credited;
            try {
                credited = currency.isItem() ? TidalCurrencyApi.grant(player, currency, amount)
                        : TidalCurrencyApi.provider(currency)
                                .map(provider -> provider.grant(player, currency.currencyId(), amount)).orElse(false);
            } catch (RuntimeException unknown) {
                LOGGER.error("TRS external credit needs reconciliation for {}: {}", player.getUUID(), data.externalTransfer(), unknown);
                return;
            }
            if (!credited) {
                data.addPendingRefund(currency, amount);
                LOGGER.warn("TRS currency credit pending for {}: {} of {}", player.getUUID(), amount, currency);
            }
            data.setExternalTransfer(null);
            NetworkHandler.checkpointPlayerData(player, data);
        }
    }

    public static void reconcile(ServerPlayer player, PlayerTidalData data, boolean applied) {
        var transfer = data.externalTransfer();
        if (transfer == null) return;
        if (transfer.debit() == applied) data.addPendingRefund(transfer.currency(), transfer.amount());
        data.setExternalTransfer(null);
        NetworkHandler.checkpointPlayerData(player, data);
        retryRefunds(player, data);
    }
}
