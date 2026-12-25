package com.trs.data;

import com.trs.currency.CurrencyRef;
import com.trs.reward.RewardTypes;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

/**
 * Stores tidal cards and progress for a single player, including hidden card slots.
 */
public class PlayerTidalData {
    public static final int MAX_CARD_COUNT = 108;
    public static final int HISTORY_REDEEM = 0;
    public static final int HISTORY_ABANDON = 1;
    public static final int HISTORY_SPIN = 2;
    /** Legacy refresh index, also retained for readers of older saves. */
    public long lastRefreshDayIndex = Long.MIN_VALUE;
    public final RefreshProgress refreshProgress = new RefreshProgress();
    /** Whether /trs try test refresh mode is enabled for this player. */
    public boolean manualRefreshEnabled = false;
    /** Shared progress used to enter independent Tide Spin modes. */
    public int tideValue = 0;
    public SpinSession spinSession;
    public boolean recoveredSpin;
    /** Number of preserve actions spent during the current refresh cycle. */
    public int preserveUses = 0;
    /** Unused free single-observation charges granted by reward cards. */
    public int freeObserveUses = 0;
    /** Remaining discounted single-observation charges. */
    public int observeDiscountUses = 0;
    /** Percentage removed from the observation price while a discount charge is active. */
    public int observeDiscountPercent = 0;
    /** Extra preserve actions available during the current refresh cycle. */
    public int bonusPreserveUses = 0;
    /** Accumulated online seconds toward the next passive observation. */
    public long passiveObserveOnlineSeconds = 0L;
    /** Back off after a failed attempt without spending the earned interval. */
    public long nextPassiveAttemptTick;
    /** Number of cards revealed passively during the current refresh cycle. */
    public int passiveObservedThisCycle = 0;
    /** Whether the player actively operated a card during the current refresh cycle. */
    public boolean activeThisCycle = false;
    /** Card slots maintained for the player. Defaults to one page and expands with config. */
    public CardData[] cards = new CardData[12];
    /** Most recent player-facing results, newest first. */
    private final List<RecentResult> recentResults = new ArrayList<>();
    private final List<ItemStack> pendingItems = new ArrayList<>();
    private final Map<CurrencyRef, Long> pendingRefunds = new HashMap<>();
    private ExternalTransfer externalTransfer;

    public record ExternalTransfer(CurrencyRef currency, int amount, boolean debit) {}

    public ExternalTransfer externalTransfer() { return externalTransfer; }

    public void setExternalTransfer(ExternalTransfer transfer) { externalTransfer = transfer; }

    public PlayerTidalData() {
        for (int i = 0; i < cards.length; i++) {
            cards[i] = new CardData();
        }
    }

    /**
     * Serializes this player data into a tag. Each card is stored under a
     * numbered key {@code Card0}..{@code Card11}. The last refresh epoch day
     * is stored under {@code LastRefresh}.
     *
     * @param tag the tag to write into
     */
    public void toTag(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        tag.putLong("LastRefreshDay", this.lastRefreshDayIndex);
        CompoundTag refresh = new CompoundTag();
        for (var clock : RefreshProgress.Clock.values()) {
            long boundary = refreshProgress.boundary(clock);
            if (boundary != Long.MIN_VALUE) refresh.putLong(clock.name(), boundary);
        }
        tag.put("RefreshBoundaries", refresh);
        tag.putBoolean("ManualRefreshEnabled", this.manualRefreshEnabled);
        tag.putInt("TideValue", this.tideValue);
        if (spinSession != null) tag.put("SpinSession", spinSession.toTag());
        tag.putInt("PreserveUses", this.preserveUses);
        tag.putInt("FreeObserveUses", this.freeObserveUses);
        tag.putInt("ObserveDiscountUses", this.observeDiscountUses);
        tag.putInt("ObserveDiscountPercent", this.observeDiscountPercent);
        tag.putInt("BonusPreserveUses", this.bonusPreserveUses);
        tag.putLong("PassiveObserveSeconds", this.passiveObserveOnlineSeconds);
        tag.putInt("PassiveObservedThisCycle", this.passiveObservedThisCycle);
        tag.putBoolean("ActiveThisCycle", this.activeThisCycle);
        tag.putInt("CardCount", this.cards.length);
        for (int i = 0; i < cards.length; i++) {
            net.minecraft.nbt.CompoundTag cardTag = new net.minecraft.nbt.CompoundTag();
            cards[i].toTag(cardTag, registries);
            tag.put("Card" + i, cardTag);
        }
        ListTag history = new ListTag();
        for (RecentResult result : recentResults) {
            history.add(result.toTag(registries));
        }
        tag.put("RecentResults", history);
        ListTag refunds = new ListTag();
        pendingRefunds.forEach((currency, amount) -> {
            CompoundTag refund = new CompoundTag();
            refund.putString("Provider", currency.providerId().toString());
            refund.putString("Currency", currency.currencyId().toString());
            if (!currency.components().isEmpty()) refund.putString("Reference", RewardTypes.currencyTarget(currency));
            refund.putLong("Amount", amount);
            refunds.add(refund);
        });
        tag.put("PendingRefunds", refunds);
        if (externalTransfer != null) {
            CompoundTag transfer = new CompoundTag();
            transfer.putString("Currency", RewardTypes.currencyTarget(externalTransfer.currency()));
            transfer.putInt("Amount", externalTransfer.amount());
            transfer.putBoolean("Debit", externalTransfer.debit());
            tag.put("ExternalTransfer", transfer);
        }
        ListTag items = new ListTag();
        for (ItemStack stack : pendingItems) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("Count", stack.getCount());
            entry.put("Item", stack.copyWithCount(1).save(registries));
            items.add(entry);
        }
        tag.put("PendingItems", items);
    }

    /**
     * Deserializes player data from a tag. Expects the same keys written by
     * {@link #toTag}. Missing cards will be reset to defaults.
     *
     * @param tag the tag to read from
     * @return a new {@link PlayerTidalData} instance populated with data from the tag
     */
    public static PlayerTidalData fromTag(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        PlayerTidalData data = new PlayerTidalData();
        int storedCount = tag.contains("CardCount", net.minecraft.nbt.Tag.TAG_INT) ? tag.getInt("CardCount") : 12;
        data.ensureCardCount(storedCount);
        if (tag.contains("LastRefreshDay", net.minecraft.nbt.Tag.TAG_LONG)) {
            data.lastRefreshDayIndex = tag.getLong("LastRefreshDay");
        } else if (tag.contains("LastRefresh", net.minecraft.nbt.Tag.TAG_LONG)) {
            data.lastRefreshDayIndex = tag.getLong("LastRefresh");
        }
        CompoundTag refresh = tag.getCompound("RefreshBoundaries");
        for (var clock : RefreshProgress.Clock.values()) {
            if (refresh.contains(clock.name(), Tag.TAG_LONG)) data.refreshProgress.remember(clock, refresh.getLong(clock.name()));
        }
        data.manualRefreshEnabled = tag.getBoolean("ManualRefreshEnabled");
        data.tideValue = Math.max(0, tag.getInt("TideValue"));
        if (tag.contains("SpinSession", Tag.TAG_COMPOUND)) {
            CompoundTag spin = tag.getCompound("SpinSession");
            try {
                data.spinSession = SpinSession.fromTag(spin);
            } catch (IllegalArgumentException invalid) {
                int refund = SpinSession.recoverableDebit(spin);
                data.tideValue = (int) Math.min(Integer.MAX_VALUE, (long) data.tideValue + refund);
                data.recoveredSpin = true;
                com.mojang.logging.LogUtils.getLogger().warn("Discarded invalid TRS spin session ({}); restored {} tide", invalid.getMessage(), refund);
            }
        }
        data.preserveUses = Math.max(0, tag.getInt("PreserveUses"));
        data.freeObserveUses = Math.max(0, tag.getInt("FreeObserveUses"));
        data.observeDiscountUses = Math.max(0, tag.getInt("ObserveDiscountUses"));
        data.observeDiscountPercent = Math.max(0, Math.min(100, tag.getInt("ObserveDiscountPercent")));
        data.bonusPreserveUses = Math.max(0, tag.getInt("BonusPreserveUses"));
        data.passiveObserveOnlineSeconds = Math.max(0L, tag.getLong("PassiveObserveSeconds"));
        data.passiveObservedThisCycle = Math.max(0, tag.getInt("PassiveObservedThisCycle"));
        data.activeThisCycle = tag.getBoolean("ActiveThisCycle");
        for (int i = 0; i < data.cards.length; i++) {
            String key = "Card" + i;
            if (tag.contains(key, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                net.minecraft.nbt.CompoundTag cardTag = tag.getCompound(key);
                data.cards[i].fromTag(cardTag, registries);
            }
        }
        if (tag.contains("RecentResults", Tag.TAG_LIST)) {
            ListTag history = tag.getList("RecentResults", Tag.TAG_COMPOUND);
            for (int i = 0; i < Math.min(100, history.size()); i++) {
                data.recentResults.add(RecentResult.fromTag(history.getCompound(i), registries));
            }
        }
        ListTag refunds = tag.getList("PendingRefunds", Tag.TAG_COMPOUND);
        for (int i = 0; i < refunds.size(); i++) {
            CompoundTag refund = refunds.getCompound(i);
            ResourceLocation provider = ResourceLocation.tryParse(refund.getString("Provider"));
            ResourceLocation currency = ResourceLocation.tryParse(refund.getString("Currency"));
            long amount = refund.getLong("Amount");
            CurrencyRef ref = refund.contains("Reference", Tag.TAG_STRING)
                    ? RewardTypes.parseCurrencyTarget(refund.getString("Reference"))
                    : provider == null || currency == null ? null : new CurrencyRef(provider, currency);
            if (ref != null && amount > 0L) data.addPendingRefund(ref, amount);
        }
        CompoundTag transfer = tag.getCompound("ExternalTransfer");
        CurrencyRef transferCurrency = RewardTypes.parseCurrencyTarget(transfer.getString("Currency"));
        int transferAmount = transfer.getInt("Amount");
        if (transferCurrency != null && transferAmount > 0) {
            data.externalTransfer = new ExternalTransfer(transferCurrency, transferAmount, transfer.getBoolean("Debit"));
        }
        ListTag items = tag.getList("PendingItems", Tag.TAG_COMPOUND);
        for (int i = 0; i < items.size(); i++) {
            CompoundTag entry = items.getCompound(i);
            ItemStack item = ItemStack.parseOptional(registries, entry.getCompound("Item"));
            int count = entry.getInt("Count");
            if (!item.isEmpty() && count > 0 && count <= com.trs.config.TidalPoolsConfig.MAX_PRICE) {
                data.pendingItems.add(item.copyWithCount(count));
            }
        }
        return data;
    }

    public void addRecentResult(RecentResult result, int limit) {
        if (limit <= 0) {
            recentResults.clear();
            return;
        }
        recentResults.add(0, result);
        while (recentResults.size() > Math.min(100, limit)) {
            recentResults.remove(recentResults.size() - 1);
        }
    }

    public List<RecentResult> getRecentResults(int limit) {
        int size = Math.min(recentResults.size(), Math.max(0, Math.min(100, limit)));
        return List.copyOf(recentResults.subList(0, size));
    }

    public void ensureCardCount(int targetCount) {
        targetCount = Math.max(12, Math.min(MAX_CARD_COUNT, targetCount));
        if (cards.length >= targetCount) {
            return;
        }
        CardData[] resized = new CardData[targetCount];
        for (int i = 0; i < resized.length; i++) {
            resized[i] = i < cards.length ? cards[i] : new CardData();
        }
        cards = resized;
    }

    public int accessibleCardCount(int configuredCount) {
        return Math.min(cards.length, Math.max(0, configuredCount));
    }

    public boolean isAccessibleCard(int index, int configuredCount) {
        return index >= 0 && index < accessibleCardCount(configuredCount);
    }

    public boolean tickPassiveClock(long interval, int cycleLimit) {
        if (cycleLimit <= 0 || passiveObservedThisCycle >= cycleLimit) return false;
        if (passiveObserveOnlineSeconds < interval) passiveObserveOnlineSeconds++;
        return passiveObserveOnlineSeconds >= interval;
    }

    public void spendPassiveInterval(long interval) {
        // A shorter interval after reload must not produce a backlog of instant reveals.
        passiveObserveOnlineSeconds = Math.clamp(passiveObserveOnlineSeconds - interval, 0L, interval - 1L);
    }

    public void queueItems(ItemStack stack) {
        if (!stack.isEmpty()) pendingItems.add(stack.copy());
    }

    List<ItemStack> pendingItems() { return pendingItems; }

    public void addPendingRefund(CurrencyRef currency, long amount) {
        if (amount <= 0) throw new IllegalArgumentException("Refund must be positive");
        pendingRefunds.merge(currency, amount, (left, right) -> left > Long.MAX_VALUE - right ? Long.MAX_VALUE : left + right);
    }

    public Map<CurrencyRef, Long> getPendingRefunds() {
        return Map.copyOf(pendingRefunds);
    }

    public void removePendingRefund(CurrencyRef currency, int amount) {
        long remaining = pendingRefunds.getOrDefault(currency, 0L) - amount;
        if (remaining > 0L) pendingRefunds.put(currency, remaining);
        else pendingRefunds.remove(currency);
    }

    public record RecentResult(int action, long timestamp, int level, ItemStack primary, ItemStack secondary,
                               int detailA, int detailB, String rewardType) {
        public RecentResult(int action, long timestamp, int level, ItemStack primary, ItemStack secondary,
                            int detailA, int detailB) {
            this(action, timestamp, level, primary, secondary, detailA, detailB, RewardTypes.ITEM);
        }

        public RecentResult {
            primary = primary == null ? ItemStack.EMPTY : primary.copy();
            secondary = secondary == null ? ItemStack.EMPTY : secondary.copy();
            rewardType = RewardTypes.normalizeType(rewardType);
        }

        private CompoundTag toTag(HolderLookup.Provider registries) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("Action", action);
            tag.putString("RewardType", rewardType);
            tag.putLong("Time", timestamp);
            tag.putInt("Level", level);
            if (!primary.isEmpty()) {
                tag.put("Primary", saveDisplayPrototype(primary, registries));
                tag.putInt("PrimaryCount", primary.getCount());
            }
            if (!secondary.isEmpty()) {
                tag.put("Secondary", saveDisplayPrototype(secondary, registries));
                tag.putInt("SecondaryCount", secondary.getCount());
            }
            tag.putInt("DetailA", detailA);
            tag.putInt("DetailB", detailB);
            return tag;
        }

        private static RecentResult fromTag(CompoundTag tag, HolderLookup.Provider registries) {
            ItemStack primary = tag.contains("Primary", Tag.TAG_COMPOUND)
                    ? ItemStack.parseOptional(registries, tag.getCompound("Primary")) : ItemStack.EMPTY;
            ItemStack secondary = tag.contains("Secondary", Tag.TAG_COMPOUND)
                    ? ItemStack.parseOptional(registries, tag.getCompound("Secondary")) : ItemStack.EMPTY;
            if (!primary.isEmpty() && tag.contains("PrimaryCount", Tag.TAG_INT)) {
                primary.setCount(Math.max(1, tag.getInt("PrimaryCount")));
            }
            if (!secondary.isEmpty() && tag.contains("SecondaryCount", Tag.TAG_INT)) {
                secondary.setCount(Math.max(1, tag.getInt("SecondaryCount")));
            }
            return new RecentResult(tag.getInt("Action"), tag.getLong("Time"), tag.getInt("Level"),
                    primary, secondary, tag.getInt("DetailA"), tag.getInt("DetailB"),
                    tag.contains("RewardType", Tag.TAG_STRING) ? tag.getString("RewardType") : RewardTypes.ITEM);
        }

        private static Tag saveDisplayPrototype(ItemStack stack, HolderLookup.Provider registries) {
            ItemStack prototype = stack.copy();
            prototype.setCount(1);
            return prototype.saveOptional(registries);
        }
    }
}
