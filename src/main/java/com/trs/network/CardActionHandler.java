package com.trs.network;

import com.mojang.logging.LogUtils;
import com.trs.api.currency.TidalCurrencyApi;
import com.trs.config.TidalLevelsConfig;
import com.trs.config.TidalPoolsConfig;
import com.trs.config.TidalSpinConfig;
import com.trs.config.TrsSetConfig;
import com.trs.currency.CurrencyRef;
import com.trs.data.CardData;
import com.trs.data.PlayerInventoryAccess;
import com.trs.data.PlayerTidalData;
import com.trs.data.PaymentTransaction;
import com.trs.data.RewardDelivery;
import com.trs.data.TidalPayments;
import com.trs.data.TidalAnalytics;
import com.trs.item.TidalVoucherItem;
import com.trs.registry.ModItems;
import com.trs.reward.RewardTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import org.slf4j.Logger;
import java.util.ArrayList;
import java.util.List;
import static com.trs.network.NetworkHandler.savePlayerData;
import static com.trs.network.NetworkHandler.checkpointPlayerData;
import static com.trs.network.NetworkHandler.sendCardUpdate;
import static com.trs.network.NetworkHandler.preserveRemaining;
import static com.trs.network.NetworkHandler.playerHasObservationCard;
import static com.trs.network.TidalServerSupport.RANDOM;
import static com.trs.network.TidalServerSupport.saturatingAdd;

/** Server-authoritative observation, redemption, preservation and passive card actions. */
final class CardActionHandler {
    private CardActionHandler() {}

    private static final Logger LOGGER = LogUtils.getLogger();

    static void handlePreview(ServerPlayer player, PlayerTidalData data, int index, int level) {
        if (!data.isAccessibleCard(index, TrsSetConfig.getTotalCardCount())) return;
        CardData card = data.cards[index];
        if (card.state != CardData.State.GRAY) return;
        if (level <= 0) {
            level = -1;
        } else if (TrsSetConfig.isRandomSingleObserveMode()) {
            level = card.randomLevel;
        } else if (TrsSetConfig.isBlindLevelObserveMode()) {
            level = TrsSetConfig.getBlindLevelCostLevel();
        } else if (!TrsSetConfig.isVisibleLevel(level)) {
            return;
        }
        if (card.previewLevel == level) return;
        card.previewLevel = level;
        sendCardUpdate(player, index, card);
    }

    static void handleConfirmObservation(ServerPlayer player, PlayerTidalData data, int index) {
        if (!data.isAccessibleCard(index, TrsSetConfig.getTotalCardCount())) return;
        CardData card = data.cards[index];
        if (card.state != CardData.State.GRAY || card.previewLevel < 1 || card.previewLevel > 5) return;
        int expectedLevel = TrsSetConfig.isBlindLevelObserveMode() ? TrsSetConfig.getBlindLevelCostLevel()
                : TrsSetConfig.isRandomSingleObserveMode() ? card.randomLevel : card.previewLevel;
        if (card.previewLevel != expectedLevel
                || (!TrsSetConfig.isRandomSingleObserveMode() && !TrsSetConfig.isBlindLevelObserveMode()
                && !TrsSetConfig.isVisibleLevel(expectedLevel))) {
            card.previewLevel = -1;
            sendCardUpdate(player, index, card);
            return;
        }

        TidalLevelsConfig.LevelConfig levelCfg;
        try {
            levelCfg = TidalLevelsConfig.getLevel(card.previewLevel);
        } catch (Exception ex) {
            NetworkHandler.showActionBar(player, Component.translatable("message.trs.config_error"));
            return;
        }
        int cost = levelCfg.observeCost;
        int actualLevel = TrsSetConfig.isBlindLevelObserveMode() ? TrsSetConfig.pickBlindLevel(RANDOM) : card.previewLevel;
        PreparedObservation prepared = prepareObservation(player, index, actualLevel);
        if (prepared == null) return;
        boolean creativeBypass = player.getAbilities().instabuild && TrsSetConfig.creativeFreeObserve();
        if (!consumeObserveRequirement(player, data, card.previewLevel, levelCfg.observeCurrency, cost, creativeBypass)) {
            NetworkHandler.sendToPlayer(player,
                    new TidalActionResultPayload(index, TidalActionResultPayload.OBSERVE_NOT_ENOUGH));
            return;
        }
        assignReward(card, prepared);
        data.activeThisCycle = true;
        addTideValue(data, actualLevel, "observe");
        checkpointPlayerData(player, data);
        TidalAnalytics.recordObserve(player, index, actualLevel, card.revealedItem, card.revealedCount, card.buyPrice);
        sendCardUpdate(player, index, card);
    }

    static void handleBatchObservation(ServerPlayer player, PlayerTidalData data, int pageStart, int level) {
        if (!TrsSetConfig.isRandomSingleObserveMode() && !TrsSetConfig.isBlindLevelObserveMode() && !TrsSetConfig.isVisibleLevel(level)) {
            NetworkHandler.showActionBar(player, Component.translatable("message.trs.batch_invalid_level"));
            return;
        }
        int cardsPerPage = TrsSetConfig.getCardsPerPage();
        int start = pageStart;
        int end = Math.min(data.accessibleCardCount(TrsSetConfig.getTotalCardCount()), start + cardsPerPage);
        List<Integer> targets = new ArrayList<>();
        for (int i = start; i < end; i++) {
            if (data.cards[i].state == CardData.State.GRAY) {
                targets.add(i);
            }
        }
        if (targets.isEmpty()) {
            NetworkHandler.showActionBar(player, Component.translatable("message.trs.batch_no_cards"));
            return;
        }

        boolean creativeBypass = player.getAbilities().instabuild && TrsSetConfig.creativeFreeObserve();

        List<PreparedObservation> completed = new ArrayList<>();
        boolean paymentFailed = false;
        try {
            for (int index : targets) {
                CardData card = data.cards[index];
                int costLevel = TrsSetConfig.isBlindLevelObserveMode() ? TrsSetConfig.getBlindLevelCostLevel()
                        : TrsSetConfig.isRandomSingleObserveMode() ? card.randomLevel : level;
                if (costLevel < 1 || costLevel > 5) break;
                int actualLevel = TrsSetConfig.isBlindLevelObserveMode() ? TrsSetConfig.pickBlindLevel(RANDOM) : costLevel;
                PreparedObservation observation = prepareObservation(player, index, actualLevel);
                if (observation == null) break;
                TidalLevelsConfig.LevelConfig costConfig = TidalLevelsConfig.getLevel(costLevel);
                // Commit the affordable prefix, even when a later card or provider fails.
                if (!creativeBypass && !consumeVoucher(player, TidalVoucherItem.VoucherType.OBSERVE, costLevel)
                         && !TidalPayments.consume(player, data, costConfig.observeCurrency, costConfig.observeCost)) {
                    paymentFailed = true;
                    break;
                }
                assignReward(card, observation);
                data.activeThisCycle = true;
                addTideValue(data, actualLevel, "observe");
                completed.add(observation);
            }
        } finally {
            if (!completed.isEmpty()) checkpointPlayerData(player, data);
        }
        for (PreparedObservation observation : completed) {
            CardData card = data.cards[observation.index()];
            TidalAnalytics.recordObserve(player, observation.index(), observation.level(),
                    card.revealedItem, card.revealedCount, card.buyPrice);
            sendCardUpdate(player, observation.index(), card);
        }
        if (paymentFailed) {
            NetworkHandler.showActionBar(player, Component.translatable("message.trs.batch_payment_failed", completed.size()));
        }
    }

    static void handlePurchase(ServerPlayer player, PlayerTidalData data, int index) {
        if (!data.isAccessibleCard(index, TrsSetConfig.getTotalCardCount())) return;
        CardData card = data.cards[index];
        if (card.state != CardData.State.WHITE || card.revealedLevel < 1 || card.revealedLevel > 5) return;

        CurrencyRef redeemCurrency = card.redeemCurrency != null ? card.redeemCurrency
                : TidalLevelsConfig.getLevel(card.revealedLevel).redeemCurrency;
        int price = card.buyPrice;
        if (!canGrantReward(card, player)) {
            NetworkHandler.showActionBar(player, Component.translatable("message.trs.reward_unavailable"));
            return;
        }
        List<PreparedObservation> extraReveals = prepareExtraReveals(player, data, index, card);
        if (extraReveals == null) return;
        boolean creativeBypass = player.getAbilities().instabuild && TrsSetConfig.creativeFreeRedeem();
        PaymentTransaction payment = TidalPayments.redeem(player, data, card.revealedLevel,
                redeemCurrency, price, creativeBypass,
                 RewardTypes.EFFECT.equals(card.rewardType)
                        || RewardTypes.EXPERIENCE.equals(card.rewardType));
        if (payment == null) {
            NetworkHandler.sendToPlayer(player,
                    new TidalActionResultPayload(index, TidalActionResultPayload.REDEEM_NOT_ENOUGH));
            return;
        }
        try (payment) {
            if (!grantReward(player, data, card, extraReveals)) {
                NetworkHandler.showActionBar(player, Component.translatable("message.trs.reward_unavailable"));
                payment.close();
                checkpointPlayerData(player, data);
                return;
            }
            payment.commit();
        }
        ItemStack reward = card.revealedItem.copy();
        reward.setCount(card.revealedCount);
        card.state = CardData.State.BLACK_REDEEMED;
        card.preserved = false;
        data.activeThisCycle = true;
        data.addRecentResult(new PlayerTidalData.RecentResult(PlayerTidalData.HISTORY_REDEEM,
                System.currentTimeMillis(), card.revealedLevel, reward, ItemStack.EMPTY, price, 0, card.rewardType),
                TrsSetConfig.getHistoryLimit());
        addTideValue(data, card.revealedLevel, "redeem");
        checkpointPlayerData(player, data);
        if (RewardDelivery.retryPending(player, data)) {
            checkpointPlayerData(player, data);
        }
        if (RewardTypes.CURRENCY.equals(card.rewardType) && !data.getPendingRefunds().isEmpty()) {
            TidalPayments.retryRefunds(player, data);
        }
        TidalAnalytics.recordRedeem(player, index, card.revealedLevel, reward, reward.getCount(), price);
        for (PreparedObservation extra : extraReveals) {
            CardData revealed = data.cards[extra.index()];
            TidalAnalytics.recordObserve(player, extra.index(), extra.level(), revealed.revealedItem,
                    revealed.revealedCount, revealed.buyPrice);
            sendCardUpdate(player, extra.index(), revealed);
        }
        sendCardUpdate(player, index, card);
    }

    static void handleAbandon(ServerPlayer player, PlayerTidalData data, int index) {
        if (!data.isAccessibleCard(index, TrsSetConfig.getTotalCardCount())) return;
        CardData card = data.cards[index];
        if (card.state != CardData.State.WHITE || card.revealedLevel <= 0) return;

        ItemStack abandoned = card.revealedItem.copy();
        abandoned.setCount(card.revealedCount);
        ItemStack comp = TidalPoolsConfig.rollAbandon(card.revealedLevel, RANDOM, player.level().registryAccess());
        data.queueItems(comp);
        card.state = CardData.State.BLACK_ABANDONED;
        card.preserved = false;
        data.activeThisCycle = true;
        data.addRecentResult(new PlayerTidalData.RecentResult(PlayerTidalData.HISTORY_ABANDON,
                System.currentTimeMillis(), card.revealedLevel, abandoned, comp, 0, 0, card.rewardType),
                TrsSetConfig.getHistoryLimit());
        addTideValue(data, card.revealedLevel, "abandon");
        checkpointPlayerData(player, data);
        if (!comp.isEmpty() && RewardDelivery.retryPending(player, data)) checkpointPlayerData(player, data);
        TidalAnalytics.recordAbandon(player, index, card.revealedLevel, comp, comp.getCount());
        sendCardUpdate(player, index, card);
        // The ordinary ACTION_COMPLETE acknowledgement already unlocks the UI.
        // Report the exact server-selected compensation once, including rewards queued for a full inventory.
        NetworkHandler.showActionBar(player, comp.isEmpty()
                ? Component.translatable("screen.trs.hint_abandoned_result")
                : Component.translatable("message.trs.abandon_compensation", comp.getHoverName(), comp.getCount()));
    }

    static void handlePreserve(ServerPlayer player, PlayerTidalData data, int index) {
        if (!data.isAccessibleCard(index, TrsSetConfig.getTotalCardCount())) return;
        CardData card = data.cards[index];
        if (card.state != CardData.State.WHITE || card.revealedLevel <= 0 || card.preserved) return;
        if (preserveRemaining(data) <= 0) {
            NetworkHandler.showActionBar(player, Component.translatable("message.trs.preserve_no_uses"));
            return;
        }
        int cost = TrsSetConfig.getPreserveCost(card.revealedLevel);
        boolean creativeBypass = player.getAbilities().instabuild;
        if (!creativeBypass && data.tideValue < cost) {
            NetworkHandler.showActionBar(player, Component.translatable("message.trs.preserve_not_enough_tide", cost));
            return;
        }
        if (!creativeBypass) {
            data.tideValue -= cost;
        }
        data.preserveUses = saturatingAdd(data.preserveUses, 1);
        card.preserved = true;
        data.activeThisCycle = true;
        sendCardUpdate(player, index, card);
        savePlayerData(player, data);
    }

    private static void addTideValue(PlayerTidalData data, int level, String action) {
        int gain = TidalSpinConfig.gainForAction(action, level);
        if (gain <= 0 || level <= 0) {
            return;
        }
        int cap = TidalSpinConfig.stageCapForLevel(level);
        if (data.tideValue >= cap) {
            return;
        }
        data.tideValue = Math.max(0, Math.min(cap, data.tideValue + gain));
    }

    private record PreparedObservation(int index, int level, TidalPoolsConfig.RewardResult reward, CurrencyRef redeemCurrency) {}

    private static PreparedObservation prepareObservation(ServerPlayer player, int index, int level) {
        try {
            return new PreparedObservation(index, level, TidalPoolsConfig.rollReward(level, RANDOM, player.level().registryAccess()),
                    TidalLevelsConfig.getLevel(level).redeemCurrency);
        } catch (RuntimeException ex) {
            LOGGER.error("Cannot prepare TRS reward for level {}", level, ex);
            NetworkHandler.showActionBar(player, Component.translatable("message.trs.config_error"));
            return null;
        }
    }

    private static List<PreparedObservation> prepareExtraReveals(ServerPlayer player, PlayerTidalData data,
                                                                 int sourceIndex, CardData card) {
        if (!RewardTypes.MODIFIER.equals(card.rewardType) || !RewardTypes.EXTRA_REVEAL.equals(card.rewardTarget)) {
            return List.of();
        }
        List<Integer> candidates = new ArrayList<>();
        for (int i = 0; i < data.accessibleCardCount(TrsSetConfig.getTotalCardCount()); i++) {
            if (i != sourceIndex && data.cards[i].state == CardData.State.GRAY) candidates.add(i);
        }
        List<PreparedObservation> prepared = new ArrayList<>();
        int count = Math.min(Math.max(0, card.revealedCount), candidates.size());
        for (int i = 0; i < count; i++) {
            int index = candidates.remove(RANDOM.nextInt(candidates.size()));
            PreparedObservation observation = prepareObservation(player, index, card.revealedLevel);
            if (observation == null) return null;
            prepared.add(observation);
        }
        return prepared;
    }

    private static void assignReward(CardData card, PreparedObservation observation) {
        var result = observation.reward();
        card.state = CardData.State.WHITE;
        card.revealedLevel = observation.level();
        card.redeemCurrency = observation.redeemCurrency();
        card.revealedItem = result.stack.copy();
        card.rewardType = result.rewardType;
        card.rewardTarget = result.target;
        card.rewardDuration = RewardTypes.EFFECT.equals(result.rewardType) ? Math.max(20, result.count * 20) : 0;
        card.rewardAmplifier = result.amplifier;
        card.rewardValue = result.value;
        card.revealedCount = result.count;
        card.buyPrice = result.price;
        card.previewLevel = -1;
    }

    private static boolean canGrantReward(CardData card, ServerPlayer player) {
        if (card.revealedCount <= 0 || card.revealedCount > TidalPoolsConfig.MAX_COUNT
                || card.buyPrice <= 0 || card.buyPrice > TidalPoolsConfig.MAX_PRICE
                || !RewardTypes.EDITOR_TYPES.contains(card.rewardType)) return false;
        return switch (RewardTypes.normalizeType(card.rewardType)) {
            case RewardTypes.ITEM -> !card.revealedItem.isEmpty();
            case RewardTypes.EXPERIENCE -> card.revealedCount <= Integer.MAX_VALUE - player.totalExperience;
            case RewardTypes.TIDE -> true;
            case RewardTypes.EFFECT -> {
                ResourceLocation id = ResourceLocation.tryParse(card.rewardTarget);
                yield id != null && BuiltInRegistries.MOB_EFFECT.containsKey(id);
            }
            case RewardTypes.CURRENCY -> {
                CurrencyRef ref = RewardTypes.parseCurrencyTarget(card.rewardTarget);
                yield ref != null && (ref.isItem() ? !ref.itemPrototype(player.level().registryAccess()).isEmpty()
                        : TidalCurrencyApi.canGrant(ref));
            }
            case RewardTypes.MODIFIER -> RewardTypes.isKnownModifier(card.rewardTarget);
            default -> false;
        };
    }

    private static boolean grantReward(ServerPlayer player, PlayerTidalData data, CardData card,
                                       List<PreparedObservation> extraReveals) {
        int amount = Math.max(1, card.revealedCount);
        return switch (RewardTypes.normalizeType(card.rewardType)) {
            case RewardTypes.ITEM -> {
                ItemStack reward = card.revealedItem.copy();
                reward.setCount(amount);
                data.queueItems(reward);
                yield true;
            }
            case RewardTypes.EXPERIENCE -> {
                int before = player.totalExperience;
                player.giveExperiencePoints(amount);
                yield player.totalExperience > before;
            }
            case RewardTypes.EFFECT -> {
                ResourceLocation id = ResourceLocation.tryParse(card.rewardTarget);
                var holder = id == null ? null : BuiltInRegistries.MOB_EFFECT.get(id);
                if (holder == null) yield false;
                yield player.addEffect(new MobEffectInstance(holder, Math.max(20, Math.min(TidalPoolsConfig.MAX_COUNT * 20, card.rewardDuration)),
                        Math.max(0, Math.min(255, card.rewardAmplifier))));
            }
            case RewardTypes.CURRENCY -> {
                CurrencyRef ref = RewardTypes.parseCurrencyTarget(card.rewardTarget);
                if (ref == null) yield false;
                if (!ref.isItem()) {
                    data.addPendingRefund(ref, amount);
                    yield true;
                }
                ItemStack currency = ref.itemPrototype(player.level().registryAccess());
                if (currency.isEmpty()) yield false;
                currency = currency.copy();
                currency.setCount(amount);
                data.queueItems(currency);
                yield true;
            }
            case RewardTypes.TIDE -> {
                data.tideValue = (int) Math.min(Integer.MAX_VALUE, (long) data.tideValue + amount);
                yield true;
            }
            case RewardTypes.MODIFIER -> grantModifier(data, card.rewardTarget, amount, card.rewardValue, extraReveals);
            default -> false;
        };
    }

    private static boolean grantModifier(PlayerTidalData data, String modifier, int amount, int value,
                                         List<PreparedObservation> extraReveals) {
        switch (modifier) {
            case RewardTypes.FREE_OBSERVE -> data.freeObserveUses = saturatingAdd(data.freeObserveUses, amount);
            case RewardTypes.OBSERVE_DISCOUNT -> {
                data.observeDiscountUses = saturatingAdd(data.observeDiscountUses, amount);
                data.observeDiscountPercent = Math.max(data.observeDiscountPercent, Math.max(1, Math.min(100, value)));
            }
            case RewardTypes.PRESERVE_CHARGE -> data.bonusPreserveUses = saturatingAdd(data.bonusPreserveUses, amount);
            case RewardTypes.EXTRA_REVEAL -> {
                for (PreparedObservation extra : extraReveals) {
                    assignReward(data.cards[extra.index()], extra);
                }
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private static boolean consumeObserveRequirement(ServerPlayer player, PlayerTidalData data, int level,
                                                     CurrencyRef currency, int amount, boolean creativeBypass) {
        if (creativeBypass || amount == 0) return true;
        if (data.freeObserveUses > 0) {
            data.freeObserveUses--;
            return true;
        }
        boolean discounted = data.observeDiscountUses > 0 && data.observeDiscountPercent > 0;
        int adjusted = discounted ? (int) (((long) amount * (100 - data.observeDiscountPercent) + 99) / 100) : amount;
        if (adjusted > 0 && consumeVoucher(player, TidalVoucherItem.VoucherType.OBSERVE, level)) return true;
        if (!TidalPayments.consume(player, data, currency, adjusted)) return false;
        if (discounted) consumeObserveDiscountUse(data);
        return true;
    }

    private static void consumeObserveDiscountUse(PlayerTidalData data) {
        data.observeDiscountUses--;
        if (data.observeDiscountUses <= 0) {
            data.observeDiscountUses = 0;
            data.observeDiscountPercent = 0;
        }
    }

    private static boolean consumeVoucher(ServerPlayer player, TidalVoucherItem.VoucherType voucherType, int level) {
        ItemLike voucher = switch (voucherType) {
            case OBSERVE -> ModItems.getObserveVoucher(level);
            case REDEEM -> ModItems.getRedeemVoucher(level);
            case SPIN -> ModItems.SPIN_VOUCHER.get();
        };
        return PlayerInventoryAccess.consumeOne(player, stack -> stack.is(voucher.asItem()));
    }

    static void tickPassiveObservation(ServerPlayer player, PlayerTidalData data) {
        if (!TrsSetConfig.passiveObserveEnabled() || !playerHasObservationCard(player)) {
            return;
        }
        int cycleLimit = TrsSetConfig.getPassiveObserveLimitPerRefresh();
        long intervalSeconds = TrsSetConfig.getPassiveObserveIntervalMinutes() * 60L;
        long previous = data.passiveObserveOnlineSeconds;
        boolean ready = data.tickPassiveClock(intervalSeconds, cycleLimit);
        if (previous != data.passiveObserveOnlineSeconds) {
            var persistent = player.getPersistentData();
            if (persistent.contains("trs_tidal", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                persistent.getCompound("trs_tidal").putLong("PassiveObserveSeconds", data.passiveObserveOnlineSeconds);
            } else {
                savePlayerData(player, data);
            }
        }
        if (!ready) return;

        long tick = player.serverLevel().getGameTime();
        if (tick < data.nextPassiveAttemptTick) return;
        int revealed = performPassiveObservation(player, data, cycleLimit - data.passiveObservedThisCycle);
        if (revealed > 0) data.spendPassiveInterval(intervalSeconds);
        else data.nextPassiveAttemptTick = tick + 20L * 60L;
        savePlayerData(player, data);
        if (revealed > 0) {
            NetworkHandler.showActionBar(player, Component.translatable("message.trs.passive_observe", revealed));
        }
    }

    private static int performPassiveObservation(ServerPlayer player, PlayerTidalData data, int remainingLimit) {
        List<Integer> grayCards = new ArrayList<>();
        for (int i = 0; i < data.accessibleCardCount(TrsSetConfig.getTotalCardCount()); i++) {
            if (data.cards[i] != null && data.cards[i].state == CardData.State.GRAY) {
                grayCards.add(i);
            }
        }
        if (grayCards.isEmpty() || remainingLimit <= 0) {
            return 0;
        }

        int min = TrsSetConfig.getPassiveObserveCountMin();
        int max = Math.max(min, TrsSetConfig.getPassiveObserveCountMax());
        int requested = min + RANDOM.nextInt(max - min + 1);
        int targetCount = Math.min(requested, Math.min(remainingLimit, grayCards.size()));
        int maxLevel = TrsSetConfig.getPassiveObserveMaxLevel();
        int higherChance = TrsSetConfig.getPassiveObserveHigherLevelChancePercent();

        int revealed = 0;
        for (int n = 0; n < targetCount; n++) {
            int listIndex = RANDOM.nextInt(grayCards.size());
            int cardIndex = grayCards.remove(listIndex);
            int level = 1;
            if (maxLevel > 1 && RANDOM.nextInt(100) < higherChance) {
                level = 2 + RANDOM.nextInt(maxLevel - 1);
            }
            PreparedObservation observation = prepareObservation(player, cardIndex, level);
            if (observation == null) break;
            CardData card = data.cards[cardIndex];
            assignReward(card, observation);
            card.spinResult = -1;
            card.preserved = false;
            data.passiveObservedThisCycle++;
            sendCardUpdate(player, cardIndex, card);
            revealed++;
        }
        return revealed;
    }
}
