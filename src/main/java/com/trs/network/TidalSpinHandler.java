package com.trs.network;

import com.trs.config.TidalSpinConfig;
import com.trs.config.TrsSetConfig;
import com.trs.data.PlayerTidalData;
import com.trs.data.RewardDelivery;
import com.trs.data.TidalAnalytics;
import com.trs.data.SpinSession;
import com.trs.registry.ModItems;
import com.trs.reward.SpinRewardPlan;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.ArrayList;
import java.util.List;
import static com.trs.network.NetworkHandler.getOrCreateData;
import static com.trs.network.NetworkHandler.checkpointPlayerData;
import static com.trs.network.TidalServerSupport.RANDOM;
import static com.trs.network.TidalServerSupport.saturatingAdd;

/** Server-side spin session creation, actions, evaluation, settlement and updates. */
final class TidalSpinHandler {
    private TidalSpinHandler() {}

    private static final int ORB_FULL_REFRESH = 0;
    private static final int ORB_DOUBLE = 1;
    private static final int ORB_TRIPLE = 2;
    private static final int ORB_EDGE = 3;
    private static final int ORB_MIRROR = 4;


    static void handleStartSpin(ServerPlayer player, PlayerTidalData data, int mode) {
        if (data.spinSession != null) {
            sendSpinUpdate(player, data.spinSession);
            return;
        }
        if (!TidalSpinConfig.enabled() || mode < 1 || mode > 3) return;
        if (!TidalSpinConfig.canStartMode(mode, data.tideValue)) {
            NetworkHandler.showActionBar(player, Component.translatable("message.trs.spin_not_enough_progress"));
            return;
        }
        boolean bypass = player.getAbilities().instabuild && TidalSpinConfig.creativeFreeEntry();
        int paid = bypass ? 0 : TidalSpinConfig.modeCost(mode);
        SpinSession session = createSpinSession(player, mode, paid);
        data.tideValue -= paid;
        data.spinSession = session;
        data.activeThisCycle = true;
        checkpointPlayerData(player, data);
        sendSpinUpdate(player, session);
    }

    static void handleSpinActionRequest(ServerPlayer player, TidalSpinActionPayload payload) {
        if (!payload.validArguments()) return;
        PlayerTidalData data = getOrCreateData(player);
        SpinSession session = data.spinSession;
        if (session == null || session.cardIndex != payload.cardIndex()) return;
        switch (payload.action()) {
            case TidalSpinActionPayload.ACTION_LOCK -> tryToggleSpinLock(player, session, payload.arg());
            case TidalSpinActionPayload.ACTION_ORB -> tryUseOrb(player, session, payload.arg(), -1);
            case TidalSpinActionPayload.ACTION_MIRROR -> {
                int mirrorSlot = payload.arg() / 10;
                int targetSlot = payload.arg() % 10;
                if (session.orbs[mirrorSlot] != ORB_MIRROR) return;
                tryUseOrb(player, session, mirrorSlot, targetSlot);
            }
            case TidalSpinActionPayload.ACTION_SETTLE -> settleSpinSession(player, session);
            default -> { return; }
        }
        if (data.spinSession == session) {
            session.cardIndex = SpinSession.newToken();
            checkpointPlayerData(player, data);
            sendSpinUpdate(player, session);
        }
    }

    private static void tryToggleSpinLock(ServerPlayer player, SpinSession session, int slot) {
        if (slot < 0 || slot >= session.symbols.length) return;
        if (session.locked[slot]) {
            session.locked[slot] = false;
            return;
        }
        int cost = lockCost(session);
        boolean creativeCostBypass = player.getAbilities().instabuild && TidalSpinConfig.creativeFreeCosts();
        if (!creativeCostBypass && session.points < cost) return;
        if (!creativeCostBypass) {
            session.points -= cost;
        }
        session.locked[slot] = true;
        session.lockActions = saturatingAdd(session.lockActions, 1);
    }

    private static void tryUseOrb(ServerPlayer player, SpinSession session, int orbSlot, int mirrorTargetSlot) {
        if (orbSlot < 0 || orbSlot >= session.orbs.length) return;
        int op = session.orbs[orbSlot];
        if (op == ORB_MIRROR) {
            if (mirrorTargetSlot < 0 || mirrorTargetSlot >= session.orbs.length || mirrorTargetSlot == orbSlot) return;
            int copied = session.orbs[mirrorTargetSlot];
            if (copied == ORB_MIRROR) return;
            int copiedRange = session.orbRanges[mirrorTargetSlot];
            int cost = orbCost(session, copied);
            boolean creativeCostBypass = player.getAbilities().instabuild && TidalSpinConfig.creativeFreeCosts();
            if ((!creativeCostBypass && session.points < cost) || !canApplyOrb(session, copied, copiedRange)) return;
            if (!creativeCostBypass) {
                session.points -= cost;
            }
            applyOrb(session, copied, copiedRange);
            rollOrb(session, orbSlot);
            return;
        }
        int cost = orbCost(session, op);
        boolean creativeCostBypass = player.getAbilities().instabuild && TidalSpinConfig.creativeFreeCosts();
        if ((!creativeCostBypass && session.points < cost) || !canApplyOrb(session, op, session.orbRanges[orbSlot])) return;
        if (!creativeCostBypass) {
            session.points -= cost;
        }
        applyOrb(session, op, session.orbRanges[orbSlot]);
        rollOrb(session, orbSlot);
    }

    private static boolean canApplyOrb(SpinSession session, int op, int rangeId) {
        return switch (op) {
            case ORB_FULL_REFRESH -> true;
            case ORB_DOUBLE -> hasUnlockedInRange(session, spinRange(op, rangeId));
            case ORB_TRIPLE -> hasUnlockedInRange(session, spinRange(op, rangeId));
            case ORB_EDGE -> hasUnlockedInRange(session, spinRange(op, rangeId));
            case ORB_MIRROR -> false;
            default -> false;
        };
    }

    private static boolean hasUnlockedInRange(SpinSession session, int[] range) {
        for (int slot : range) {
            if (slot >= 0 && slot < session.locked.length && !session.locked[slot]) {
                return true;
            }
        }
        return false;
    }

    private static void applyOrb(SpinSession session, int op, int rangeId) {
        clearRollingSlots(session);
        switch (op) {
            case ORB_FULL_REFRESH -> {
                for (int i = 0; i < session.symbols.length; i++) {
                    if (!session.locked[i]) {
                        session.symbols[i] = randomSymbol(session.symbolCount);
                        session.rollingSlots[i] = true;
                    }
                }
                session.fullRefreshUses = saturatingAdd(session.fullRefreshUses, 1);
            }
            case ORB_DOUBLE -> {
                refreshRange(session, spinRange(op, rangeId));
                session.doubleUses = saturatingAdd(session.doubleUses, 1);
            }
            case ORB_TRIPLE -> {
                refreshRange(session, spinRange(op, rangeId));
                session.tripleUses = saturatingAdd(session.tripleUses, 1);
            }
            case ORB_EDGE -> {
                refreshRange(session, spinRange(op, rangeId));
                session.edgeUses = saturatingAdd(session.edgeUses, 1);
            }
            default -> {
            }
        }
    }

    private static void refreshRange(SpinSession session, int[] range) {
        for (int slot : range) {
            if (slot >= 0 && slot < session.symbols.length && !session.locked[slot]) {
                session.symbols[slot] = randomSymbol(session.symbolCount);
                session.rollingSlots[slot] = true;
            }
        }
    }

    private static void clearRollingSlots(SpinSession session) {
        for (int i = 0; i < session.rollingSlots.length; i++) {
            session.rollingSlots[i] = false;
        }
    }

    static void settleSpinSession(ServerPlayer player, SpinSession session) {
        PlayerTidalData data = getOrCreateData(player);
        if (data.spinSession != session) return;
        int hand = evaluateSpinHand(session);
        ItemStack reward = spinRewardStack(session, hand);
        data.queueItems(reward);
        data.spinSession = null;
        data.addRecentResult(new PlayerTidalData.RecentResult(PlayerTidalData.HISTORY_SPIN,
                System.currentTimeMillis(), session.rewardPlan.reward(hand).level(), reward, ItemStack.EMPTY,
                session.spinMode, hand), TrsSetConfig.getHistoryLimit());
        checkpointPlayerData(player, data);
        if (RewardDelivery.retryPending(player, data)) checkpointPlayerData(player, data);
        TidalAnalytics.recordSpin(player, -1, session.rewardPlan.reward(hand).level(), reward, reward.getCount(), hand);
    }

    private static ItemStack spinRewardStack(SpinSession session, int hand) {
        SpinRewardPlan.Reward reward = session.rewardPlan.reward(hand);
        if (reward.amount() <= 0) {
            return ItemStack.EMPTY;
        }
        ItemLike item = reward.redeem() ? ModItems.getRedeemVoucher(reward.level()) : ModItems.getObserveVoucher(reward.level());
        return new ItemStack(item.asItem(), reward.amount());
    }

    private static int evaluateSpinHand(SpinSession session) {
        int[] counts = new int[session.symbolCount];
        for (int symbol : session.symbols) {
            if (symbol >= 0 && symbol < counts.length) {
                counts[symbol]++;
            }
        }
        int pairs = 0;
        boolean three = false;
        for (int count : counts) {
            if (count == 5) return 6;
            if (count == 4) return 5;
            if (count == 3) three = true;
            if (count == 2) pairs++;
        }
        if (three && pairs == 1) return 4;
        if (three) return 3;
        if (pairs == 2) return 2;
        if (pairs == 1) return 1;
        return 0;
    }

    private static int lockCost(SpinSession session) {
        return TidalSpinConfig.lockCost(countLocked(session), session.lockActions, session.moonPhase);
    }

    private static int countLocked(SpinSession session) {
        int locked = 0;
        for (boolean value : session.locked) {
            if (value) locked++;
        }
        return locked;
    }

    private static int orbCost(SpinSession session, int op) {
        return TidalSpinConfig.orbCost(op, session.fullRefreshUses, session.doubleUses, session.tripleUses, session.edgeUses, session.moonPhase);
    }

    static void sendSpinUpdate(ServerPlayer player, SpinSession session) {
        int[] costs = new int[session.orbs.length];
        int[] displayRanges = new int[session.orbs.length];
        for (int i = 0; i < costs.length; i++) {
            costs[i] = session.orbs[i] == ORB_MIRROR ? 0 : orbCost(session, session.orbs[i]);
            displayRanges[i] = session.orbRangeVisible[i] ? session.orbRanges[i] : -1;
        }
        int hand = evaluateSpinHand(session);
        ItemStack reward = spinRewardStack(session, hand);
        ResourceLocation rewardId = reward.isEmpty() ? ResourceLocation.fromNamespaceAndPath("minecraft", "air")
                : BuiltInRegistries.ITEM.getKey(reward.getItem());
        PacketDistributor.sendToPlayer(player, new TidalSpinPayload(session.cardIndex, session.spinMode, getOrCreateData(player).tideValue, session.points, session.moonPhase,
                session.symbols.clone(), session.locked.clone(), session.rollingSlots.clone(), session.orbs.clone(), displayRanges, costs,
                session.lockActions, hand, rewardId, reward.getCount()));
        clearRollingSlots(session);
    }

    private static int randomSymbol(int symbolCount) {
        return RANDOM.nextInt(Math.max(3, symbolCount));
    }

    private static int randomOrb() {
        int roll = RANDOM.nextInt(100);
        if (roll < 27) return ORB_FULL_REFRESH;
        if (roll < 55) return ORB_DOUBLE;
        if (roll < 78) return ORB_TRIPLE;
        if (roll < 90) return ORB_EDGE;
        return ORB_MIRROR;
    }

    private static void rollOrb(SpinSession session, int slot) {
        int op = randomOrb();
        session.orbs[slot] = op;
        session.orbRanges[slot] = randomOrbRange(op);
        session.orbRangeVisible[slot] = op == ORB_FULL_REFRESH || op == ORB_MIRROR
                || RANDOM.nextInt(100) < TidalSpinConfig.orbRangeHintChance();
    }

    private static int randomOrbRange(int op) {
        return switch (op) {
            case ORB_DOUBLE -> RANDOM.nextInt(4);
            case ORB_TRIPLE -> RANDOM.nextInt(3);
            case ORB_EDGE -> RANDOM.nextInt(2);
            default -> 0;
        };
    }

    private static int[] spinRange(int op, int rangeId) {
        return switch (op) {
            case ORB_DOUBLE -> {
                int start = Math.max(0, Math.min(3, rangeId));
                yield new int[]{start, start + 1};
            }
            case ORB_TRIPLE -> {
                int start = Math.max(0, Math.min(2, rangeId));
                yield new int[]{start, start + 1, start + 2};
            }
            case ORB_EDGE -> rangeId == 0 ? new int[]{0, 1} : new int[]{3, 4};
            default -> new int[0];
        };
    }

    private static int currentMoonPhase(ServerPlayer player) {
        long day = Math.floorDiv(player.serverLevel().getDayTime(), 24000L);
        return (int) Math.floorMod(day, 8L);
    }

    private static SpinSession createSpinSession(ServerPlayer player, int mode, int paid) {
        int moon = currentMoonPhase(player);
        List<Integer> levels = new ArrayList<>(7);
        for (int hand = 0; hand < 7; hand++) levels.add(TidalSpinConfig.rewardLevel(mode, hand));
        SpinSession session = new SpinSession(mode, moon, TidalSpinConfig.symbolCount(mode),
                TidalSpinConfig.startingPoints(mode, moon), paid, new SpinRewardPlan(levels, RANDOM));
        for (int i = 0; i < session.symbols.length; i++) session.symbols[i] = randomSymbol(session.symbolCount);
        for (int i = 0; i < session.orbs.length; i++) rollOrb(session, i);
        return session;
    }
}
