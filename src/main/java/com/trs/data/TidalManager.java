package com.trs.data;

import com.trs.config.TrsSetConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Random;

/**
 * Handles tidal refresh timing.
 */
public class TidalManager {
    private static final Random RANDOM = new Random();

    public static long computeTargetTickInDay() {
        int refreshHour = TrsSetConfig.getRefreshHour();
        int refreshMinute = TrsSetConfig.getRefreshMinute();
        long target = ((long) ((refreshHour - 6 + 24) % 24)) * 1000L;
        target += Math.round(refreshMinute * (1000.0 / 60.0));
        return Math.floorMod(target, 24000L);
    }

    private static ServerLevel getTimingLevel(ServerPlayer player) {
        return player.server.getLevel(net.minecraft.world.level.Level.OVERWORLD);
    }

    public static long computeEffectiveRefreshDay(ServerPlayer player) {
        String refreshMode = TrsSetConfig.getRefreshMode();
        if ("manual_only".equals(refreshMode)) {
            return Long.MIN_VALUE;
        }
        if ("interval".equals(refreshMode)) {
            long interval = Math.max(1L, TrsSetConfig.getRefreshIntervalMinutes());
            long nowMinutes = System.currentTimeMillis() / 60_000L;
            return Math.floorDiv(nowMinutes, interval);
        }
        if ("real_daily".equals(refreshMode)) {
            LocalDateTime now = LocalDateTime.now();
            LocalTime refreshTime = LocalTime.of(TrsSetConfig.getRefreshHour(), TrsSetConfig.getRefreshMinute());
            LocalDate refreshDate = now.toLocalDate();
            if (now.toLocalTime().isBefore(refreshTime)) {
                refreshDate = refreshDate.minusDays(1L);
            }
            return refreshDate.toEpochDay();
        }
        ServerLevel level = getTimingLevel(player);
        if (level == null) {
            return Long.MIN_VALUE;
        }
        long dayTime = level.getDayTime();
        long dayIndex = Math.floorDiv(dayTime, 24000L);
        long tickInDay = Math.floorMod(dayTime, 24000L);
        long targetTick = computeTargetTickInDay();
        return tickInDay >= targetTick ? dayIndex : dayIndex - 1L;
    }

    /**
     * @return true if a refresh actually happened.
     */
    public static boolean checkRefresh(ServerPlayer player, PlayerTidalData data) {
        data.ensureCardCount(TrsSetConfig.getTotalCardCount());
        ensureRandomLevels(data);
        if ("manual_only".equals(TrsSetConfig.getRefreshMode())) {
            return false;
        }
        long effectiveDay = computeEffectiveRefreshDay(player);
        if (!recordBoundary(data, effectiveDay)) return false;
        refreshCards(data);
        return true;
    }

    /**
     * Refresh immediately without rewinding the automatic refresh record.
     */
    public static boolean forceRefresh(ServerPlayer player, PlayerTidalData data) {
        data.ensureCardCount(TrsSetConfig.getTotalCardCount());
        recordBoundary(data, computeEffectiveRefreshDay(player));
        refreshCards(data);
        return true;
    }

    private static boolean recordBoundary(PlayerTidalData data, long cycle) {
        if (cycle == Long.MIN_VALUE) return false;
        var clock = switch (TrsSetConfig.getRefreshMode()) {
            case "real_daily" -> RefreshProgress.Clock.REAL_DAY;
            case "interval" -> RefreshProgress.Clock.INTERVAL;
            default -> RefreshProgress.Clock.WORLD;
        };
        long unit = clock == RefreshProgress.Clock.INTERVAL ? TrsSetConfig.getRefreshIntervalMinutes() : 1L;
        // Old saves have only the index. Treat it as belonging to the configured clock on first use.
        if (data.refreshProgress.isEmpty() && data.lastRefreshDayIndex != Long.MIN_VALUE) {
            // Epoch minutes fit comfortably in a long, but a corrupt stored index need not.
            long legacy = data.lastRefreshDayIndex;
            if (legacy >= Long.MIN_VALUE / unit && legacy <= Long.MAX_VALUE / unit) {
                data.refreshProgress.remember(clock, legacy * unit);
            }
        }
        if (!data.refreshProgress.advance(clock, cycle * unit)) return false;
        data.lastRefreshDayIndex = cycle;
        return true;
    }

    static void refreshCards(PlayerTidalData data) {
        for (CardData card : data.cards) {
            refreshCard(card);
        }
        data.preserveUses = 0;
        data.bonusPreserveUses = 0;
        data.passiveObservedThisCycle = 0;
        data.nextPassiveAttemptTick = 0;
        data.activeThisCycle = false;
    }

    private static void refreshCard(CardData card) {
        if (card.preserved && card.state == CardData.State.WHITE) {
            card.preserved = false;
            return;
        }
        resetCard(card);
    }

    public static void resetCard(CardData card) {
        card.state = CardData.State.GRAY;
        card.previewLevel = -1;
        card.revealedLevel = -1;
        card.revealedItem = net.minecraft.world.item.ItemStack.EMPTY;
        card.rewardType = "item";
        card.rewardTarget = "";
        card.rewardDuration = 0;
        card.rewardAmplifier = 0;
        card.rewardValue = 0;
        card.revealedCount = 0;
        card.buyPrice = 0;
        card.redeemCurrency = null;
        card.spinResult = -1;
        card.randomLevel = TrsSetConfig.isRandomSingleObserveMode() ? TrsSetConfig.pickRandomSingleLevel(RANDOM) : -1;
        card.preserved = false;
    }

    private static void ensureRandomLevels(PlayerTidalData data) {
        if (!TrsSetConfig.isRandomSingleObserveMode()) {
            return;
        }
        for (CardData card : data.cards) {
            if (card.state == CardData.State.GRAY && (card.randomLevel < 1 || card.randomLevel > 5)) {
                card.randomLevel = TrsSetConfig.pickRandomSingleLevel(RANDOM);
            }
        }
    }
}
