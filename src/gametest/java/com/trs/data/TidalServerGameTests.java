package com.trs.data;

import com.mojang.authlib.GameProfile;
import com.trs.api.currency.TidalCurrencyApi;
import com.trs.currency.CurrencyRef;
import com.trs.network.NetworkHandler;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Real Forge server-side inventory and player-save integration tests; no packet injection. */
@GameTestHolder("trs")
@PrefixGameTestTemplate(false)
public class TidalServerGameTests {
    private static FakePlayer player(GameTestHelper helper, String name) {
        return new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
    }

    private static void release(FakePlayer player) {
        NetworkHandler.onPlayerLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(player));
    }

    private static int diamondCount(FakePlayer player) {
        return PlayerInventoryAccess.countMatching(player, stack -> stack.is(Items.DIAMOND));
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void rewardQueuePartialDeliveryAndIsolation(GameTestHelper helper) {
        FakePlayer first = player(helper, "trs_queue_a");
        FakePlayer second = player(helper, "trs_queue_b");
        try {
            for (int slot = 0; slot < first.getInventory().items.size(); slot++)
                first.getInventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
            first.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 62));
            RewardDelivery.giveOrQueue(first, new ItemStack(Items.DIAMOND, 10));
            var firstData = NetworkHandler.getOrCreateData(first);
            var secondData = NetworkHandler.getOrCreateData(second);
            helper.assertTrue(diamondCount(first) == 64, "Two diamonds should fit in existing stack");
            helper.assertTrue(firstData.pendingItems().size() == 1 && firstData.pendingItems().get(0).getCount() == 8,
                    "Exactly eight undelivered diamonds should be queued");
            helper.assertTrue(secondData.pendingItems().isEmpty() && diamondCount(second) == 0,
                    "Second player's balance and queue must be isolated");
            helper.assertFalse(RewardDelivery.retryPending(first, firstData), "A full inventory must retain pending balance");
            first.getInventory().setItem(1, ItemStack.EMPTY);
            helper.assertTrue(RewardDelivery.retryPending(first, firstData), "Freed slot should accept pending items");
            helper.assertTrue(diamondCount(first) == 72 && firstData.pendingItems().isEmpty(),
                    "Final inventory must contain exactly all original and rewarded diamonds");
            helper.assertFalse(RewardDelivery.retryPending(first, firstData), "Retry with an empty queue must be a no-op");
            helper.succeed();
        } finally {
            release(first);
            release(second);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void nativeCurrencyDebitCommitRollbackAndIsolation(GameTestHelper helper) {
        FakePlayer first = player(helper, "trs_pay_a");
        FakePlayer second = player(helper, "trs_pay_b");
        CurrencyRef emerald = CurrencyRef.item(new ResourceLocation("minecraft", "emerald"));
        try {
            first.getInventory().setItem(0, new ItemStack(Items.EMERALD, 5));
            first.getInventory().offhand.set(0, new ItemStack(Items.EMERALD, 4));
            second.getInventory().setItem(0, new ItemStack(Items.EMERALD, 12));
            helper.assertTrue(TidalCurrencyApi.totalBalance(first, emerald) == 9, "Main and offhand currency must count");
            helper.assertTrue(TidalCurrencyApi.withdrawItemPayment(first, emerald, 10) == null,
                    "Insufficient funds must reject before debit");
            helper.assertTrue(TidalCurrencyApi.totalBalance(first, emerald) == 9, "Failed debit must leave balance unchanged");
            try (PaymentTransaction payment = TidalCurrencyApi.withdrawItemPayment(first, emerald, 7)) {
                helper.assertTrue(payment != null && TidalCurrencyApi.totalBalance(first, emerald) == 2,
                        "Pending payment must remove exactly seven currency items");
            }
            helper.assertTrue(TidalCurrencyApi.totalBalance(first, emerald) == 9, "Rollback must refund the full payment");
            try (PaymentTransaction payment = TidalCurrencyApi.withdrawItemPayment(first, emerald, 4)) {
                helper.assertTrue(payment != null, "Affordable payment should succeed");
                payment.commit();
            }
            helper.assertTrue(TidalCurrencyApi.totalBalance(first, emerald) == 5, "Committed debit must not be refunded");
            helper.assertTrue(TidalCurrencyApi.totalBalance(second, emerald) == 12, "Second player's currency must remain unchanged");
            helper.succeed();
        } finally {
            release(first);
            release(second);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void nativePlayerSaveAndReloadPreserveQueueAndBalances(GameTestHelper helper) {
        FakePlayer first = player(helper, "trs_save_a");
        FakePlayer second = player(helper, "trs_save_b");
        FakePlayer replacement = null;
        CurrencyRef emerald = CurrencyRef.item(new ResourceLocation("minecraft", "emerald"));
        try {
            var data = NetworkHandler.getOrCreateData(first);
            data.tideValue = 123;
            data.passiveObserveOnlineSeconds = 194;
            data.cards[0].state = CardData.State.WHITE;
            data.cards[0].revealedLevel = 3;
            data.cards[0].revealedCount = 6;
            data.cards[0].revealedItem = new ItemStack(Items.DIAMOND);
            data.cards[0].buyPrice = 4;
            data.cards[0].redeemCurrency = emerald;
            data.cards[0].preserved = true;
            ItemStack pending = new ItemStack(Items.GOLD_INGOT, 130);
            pending.getOrCreateTag().putString("test_marker", "keep");
            data.queueItems(pending);
            data.addPendingRefund(emerald, 7);
            first.getInventory().setItem(0, new ItemStack(Items.EMERALD, 9));
            NetworkHandler.checkpointPlayerData(first, data);
            // The dedicated server writes its real playerdata file.
            // Release cache as logout does, then deserialize into a distinct player entity with the same identity.
            release(first);
            replacement = new FakePlayer(helper.getLevel(), first.getGameProfile());
            CompoundTag saved = helper.getLevel().getServer().getPlayerList().load(replacement);
            helper.assertTrue(saved != null && saved.contains("ForgeData"), "Vanilla disk playerdata must contain Forge persistent data");
            var restored = NetworkHandler.getOrCreateData(replacement);
            helper.assertTrue(restored != data && restored.tideValue == 123 && restored.passiveObserveOnlineSeconds == 194,
                    "Restore independent data object and progress");
            helper.assertTrue(restored.cards[0].state == CardData.State.WHITE && restored.cards[0].preserved
                    && restored.cards[0].revealedCount == 6 && restored.cards[0].buyPrice == 4
                    && emerald.equals(restored.cards[0].redeemCurrency), "Restore frozen purchase quote and preservation");
            helper.assertTrue(restored.pendingItems().size() == 1 && restored.pendingItems().get(0).getCount() == 130
                    && "keep".equals(restored.pendingItems().get(0).getTag().getString("test_marker")),
                    "Restore reward counts larger than byte and native item data");
            helper.assertTrue(restored.getPendingRefunds().getOrDefault(emerald, 0L) == 7L
                    && TidalCurrencyApi.totalBalance(replacement, emerald) == 9, "Restore refund and native inventory balances");
            var isolated = NetworkHandler.getOrCreateData(second);
            helper.assertTrue(isolated.tideValue == 0 && isolated.pendingItems().isEmpty()
                    && isolated.getPendingRefunds().isEmpty() && isolated.cards[0].state == CardData.State.GRAY,
                    "Second player data must remain isolated");
            helper.succeed();
        } finally {
            if (replacement != null) release(replacement);
            else release(first);
            release(second);
        }
    }
}
