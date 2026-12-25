package com.trs.network;

import com.mojang.authlib.GameProfile;
import com.trs.api.currency.TidalCurrencyApi;
import com.trs.config.TidalLevelsConfig;
import com.trs.config.TidalSpinConfig;
import com.trs.data.CardData;
import com.trs.data.PlayerInventoryAccess;
import com.trs.data.PlayerTidalData;
import com.trs.data.TidalManager;
import com.trs.data.SpinSession;
import com.trs.registry.ModItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import java.util.UUID;

@GameTestHolder("trs")
@PrefixGameTestTemplate(false)
public class TidalCardFlowGameTests {
    private static FakePlayer player(GameTestHelper helper, String name) {
        FakePlayer p = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        p.getInventory().setItem(1, new ItemStack(ModItems.TIDAL_OBSERVATION_CARD.get()));
        return p;
    }

    private static void release(FakePlayer p) {
        NetworkHandler.onPlayerLoggedOut(new PlayerEvent.PlayerLoggedOutEvent(p));
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void observeAndRedeemUseAuthoritativePrice(GameTestHelper helper) {
        FakePlayer first = player(helper, "trs_card_a");
        FakePlayer second = player(helper, "trs_card_b");
        try {
            var data = NetworkHandler.getOrCreateData(first);
            var otherData = NetworkHandler.getOrCreateData(second);
            TidalManager.checkRefresh(first, data);
            var cfg = TidalLevelsConfig.getLevel(1);
            first.getInventory().setItem(0, new ItemStack(Items.GOLD_INGOT, 32));
            second.getInventory().setItem(0, new ItemStack(Items.GOLD_INGOT, 32));
            int before = TidalCurrencyApi.totalBalance(first, cfg.observeCurrency);
            CardActionHandler.handlePreview(first, data, 0, 1);
            helper.assertTrue(data.cards[0].state == CardData.State.GRAY &&
                    TidalCurrencyApi.totalBalance(first, cfg.observeCurrency) == before, "Preview must not charge");
            CardActionHandler.handleConfirmObservation(first, data, 0);
            var card = data.cards[0];
            helper.assertTrue(card.state == CardData.State.WHITE && card.revealedCount > 0
                    && TidalCurrencyApi.totalBalance(first, cfg.observeCurrency) == before - cfg.observeCost,
                    "Observation must charge one server price and reveal an offer");
            int buyBefore = TidalCurrencyApi.totalBalance(first, card.redeemCurrency);
            int price = card.buyPrice;
            CardActionHandler.handlePurchase(first, data, 0);
            helper.assertTrue(card.state == CardData.State.BLACK_REDEEMED &&
                    TidalCurrencyApi.totalBalance(first, card.redeemCurrency) == buyBefore - price,
                    "Successful redemption must charge the frozen quote once");
            helper.assertTrue(otherData.cards[0].state == CardData.State.GRAY &&
                    TidalCurrencyApi.totalBalance(second, cfg.observeCurrency) == 32,
                    "Other player inventory and card must remain independent");
            helper.succeed();
        } finally { release(first); release(second); }
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void spinEntryAndSettlementPersist(GameTestHelper helper) {
        FakePlayer first = player(helper, "trs_spin_a");
        FakePlayer second = player(helper, "trs_spin_b");
        try {
            PlayerTidalData data = NetworkHandler.getOrCreateData(first);
            PlayerTidalData other = NetworkHandler.getOrCreateData(second);
            int entry = TidalSpinConfig.modeCost(1);
            data.tideValue = entry + 1;
            TidalSpinHandler.handleStartSpin(first, data, 1);
            SpinSession session = data.spinSession;
            helper.assertTrue(session != null && session.entryPaid == entry && data.tideValue == 1,
                    "One shallow spin must debit the server's entry cost");
            var stored = first.getPersistentData().getCompound("trs_tidal");
            helper.assertTrue(stored.contains("SpinSession") && stored.getInt("TideValue") == 1,
                    "Paid spin and tide must share checkpoint");
            TidalSpinHandler.settleSpinSession(first, session);
            helper.assertTrue(data.spinSession == null && data.tideValue == 1,
                    "Settlement must close the paid session");
            helper.assertTrue(!first.getPersistentData().getCompound("trs_tidal").contains("SpinSession"),
                    "Completed session must be removed from persistent data");
            helper.assertTrue(other.spinSession == null && other.tideValue == 0,
                    "Other player must not inherit spin state");
            helper.succeed();
        } finally { release(first); release(second); }
    }
}
