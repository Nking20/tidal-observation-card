package com.trs.data;

import com.trs.config.TrsSetConfig;
import com.trs.currency.CurrencyRef;
import com.trs.reward.RewardTypes;
import com.trs.reward.SpinRewardPlan;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TidalPersistenceTest {
    @BeforeAll
    static void bootstrap(@TempDir Path config) {
        if (LoadingModList.get() == null) LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        TrsSetConfig.load(config.resolve("trsset.json5"));
    }

    private static RegistryAccess registries() {
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    @Test
    void pendingObservationPreviewIsOnlyAnOpenViewSelection() {
        var card = new CardData();
        card.previewLevel = 3;
        var tag = new CompoundTag();
        card.toTag(tag, registries());
        assertFalse(tag.contains("Preview"));

        tag.putInt("Preview", 4);
        card.fromTag(tag, registries());
        assertEquals(-1, card.previewLevel);
    }

    @Test
    void componentCurrencyAndInterruptedTransferSurviveSave() {
        var data = new PlayerTidalData();
        var id = BuiltInRegistries.ITEM.getKey(Items.EMERALD);
        var ref = new CurrencyRef(CurrencyRef.ITEM_PROVIDER, id, "{\"minecraft:custom_data\":{\"TRSToken\":1}}");
        ItemStack token = ref.itemPrototype(registries());
        assertFalse(token.isEmpty());
        assertTrue(ref.matchesItem(token.copy(), token));
        assertFalse(ref.matchesItem(new ItemStack(Items.EMERALD), token));
        assertTrue(CurrencyRef.item(id).matchesItem(token, new ItemStack(Items.EMERALD)));
        assertEquals(ref, RewardTypes.parseCurrencyTarget(RewardTypes.currencyTarget(ref)));
        var transfer = new PlayerTidalData.ExternalTransfer(ref, 5, true);
        data.setExternalTransfer(transfer);
        data.addPendingRefund(ref, 2);
        var restored = PlayerTidalData.fromTag(save(data), registries());
        assertEquals(transfer, restored.externalTransfer());
        assertEquals(2L, restored.getPendingRefunds().get(ref));
    }

    private static CompoundTag save(PlayerTidalData data) {
        CompoundTag tag = new CompoundTag();
        data.toTag(tag, registries());
        return tag;
    }

    @Test
    void passiveHourSurvivesRefreshAndSaveWithoutBankingAtCycleCap() {
        var data = new PlayerTidalData();
        for (int cycle = 0; cycle < 3; cycle++) {
            for (int second = 0; second < 1200; second++) {
                assertEquals(cycle == 2 && second == 1199, data.tickPassiveClock(3600, 1));
            }
            if (cycle < 2) {
                TidalManager.refreshCards(data);
                data = PlayerTidalData.fromTag(save(data), registries());
            }
        }
        data.passiveObservedThisCycle = 1;
        data.spendPassiveInterval(3600);
        for (int second = 0; second < 1200; second++) assertFalse(data.tickPassiveClock(3600, 1));
        TidalManager.refreshCards(data);
        assertEquals(0, data.passiveObservedThisCycle);
        assertFalse(data.tickPassiveClock(3600, 1));
        assertEquals(1, data.passiveObserveOnlineSeconds);
    }

    @Test
    void restoringPagesKeepsHiddenCardAndItsStoredCurrency() {
        var data = new PlayerTidalData();
        data.ensureCardCount(24);
        var white = data.cards[18];
        white.state = CardData.State.WHITE;
        white.revealedLevel = 2;
        white.revealedItem = new ItemStack(Items.DIAMOND);
        white.revealedCount = 1;
        white.buyPrice = 3;
        white.redeemCurrency = CurrencyRef.vssMoney();
        data.ensureCardCount(12);
        assertEquals(24, data.cards.length);
        assertFalse(data.isAccessibleCard(18, 12));
        var restored = PlayerTidalData.fromTag(save(data), registries());
        assertTrue(restored.isAccessibleCard(18, 24));
        assertEquals(CardData.State.WHITE, restored.cards[18].state);
        assertTrue(restored.cards[18].revealedItem.is(Items.DIAMOND));
        assertEquals(white.redeemCurrency, restored.cards[18].redeemCurrency);
        assertEquals(3, restored.cards[18].buyPrice);
        restored.cards[18].preserved = true;
        TidalManager.refreshCards(restored);
        assertEquals(CardData.State.WHITE, restored.cards[18].state);
        assertFalse(restored.cards[18].preserved);
        TidalManager.refreshCards(restored);
        assertEquals(CardData.State.GRAY, restored.cards[18].state);
    }

    @Test
    void rollbackCannotRevisitSavedCyclesAcrossAnyClock() {
        var data = new PlayerTidalData();
        for (var clock : RefreshProgress.Clock.values()) {
            assertTrue(data.refreshProgress.advance(clock, 100));
            assertTrue(data.refreshProgress.advance(clock, 105));
        }
        data = PlayerTidalData.fromTag(save(data), registries());
        for (var clock : RefreshProgress.Clock.values()) {
            assertFalse(data.refreshProgress.advance(clock, 99));
            assertFalse(data.refreshProgress.advance(clock, 105));
            data.refreshProgress.remember(clock, 101);
            assertEquals(105, data.refreshProgress.boundary(clock));
            assertTrue(data.refreshProgress.advance(clock, 106));
        }
    }

    @Test
    void unfinishedSpinKeepsHiddenRangesAndRewardPlanAndRefundsDamageOnce() {
        var data = new PlayerTidalData();
        data.tideValue = 200;
        var spin = new SpinSession(2, 7, 6, 27, 400,
                new SpinRewardPlan(List.of(0, 2, 2, 3, 3, 4, 4), new Random(54)));
        spin.symbols[4] = 3;
        spin.locked[2] = true;
        spin.orbs[1] = 1;
        spin.orbRanges[1] = 3;
        spin.tripleUses = 2;
        data.spinSession = spin;
        CompoundTag saved = save(data);
        var restored = PlayerTidalData.fromTag(saved, registries());
        assertEquals(spin.toTag(), restored.spinSession.toTag());
        assertEquals(200, restored.tideValue);
        saved.getCompound("SpinSession").remove("Rewards");
        var recovered = PlayerTidalData.fromTag(saved, registries());
        assertTrue(recovered.recoveredSpin);
        assertNull(recovered.spinSession);
        assertEquals(600, recovered.tideValue);
        assertEquals(600, PlayerTidalData.fromTag(save(recovered), registries()).tideValue);
    }

    @Test
    void pendingDeliveryPreservesItemsAndCountsAboveOneStack() {
        var data = new PlayerTidalData();
        data.queueItems(new ItemStack(Items.EMERALD, 250));
        data.addPendingRefund(CurrencyRef.vssMoney(), 4);
        var restored = PlayerTidalData.fromTag(save(data), registries());
        assertTrue(restored.pendingItems().getFirst().is(Items.EMERALD));
        assertEquals(250, restored.pendingItems().getFirst().getCount());
        assertEquals(4L, restored.getPendingRefunds().get(CurrencyRef.vssMoney()));
    }

    @Test
    void legacyCardAndRefreshIndexLoadWithoutNewFields() {
        var old = new CompoundTag();
        old.putLong("LastRefresh", 71);
        var card = new CompoundTag();
        card.putInt("State", 4);
        card.putInt("SpinResult", 3);
        old.put("Card2", card);
        var data = PlayerTidalData.fromTag(old, registries());
        assertEquals(71, data.lastRefreshDayIndex);
        assertEquals(CardData.State.BLACK_SPUN, data.cards[2].state);
        assertEquals(3, data.cards[2].spinResult);
        assertNull(data.cards[2].redeemCurrency);
    }
}
