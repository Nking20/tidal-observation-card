package com.trs.data;

import com.trs.config.TidalLevelsConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;

/**
 * Handles tidal refresh timing using Minecraft world time instead of real time.
 */
public class TidalManager {

    public static long computeTargetTickInDay() {
        int refreshHour = TidalLevelsConfig.getRefreshHour();
        int refreshMinute = TidalLevelsConfig.getRefreshMinute();
        long target = ((long) ((refreshHour - 6 + 24) % 24)) * 1000L;
        target += Math.round(refreshMinute * (1000.0 / 60.0));
        return Math.floorMod(target, 24000L);
    }

    private static ServerLevel getTimingLevel(ServerPlayer player) {
        return player.server.getLevel(net.minecraft.world.level.Level.OVERWORLD);
    }

    public static long computeEffectiveRefreshDay(ServerPlayer player) {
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
        long effectiveDay = computeEffectiveRefreshDay(player);
        if (data.lastRefreshDayIndex != effectiveDay) {
            data.lastRefreshDayIndex = effectiveDay;
            for (CardData card : data.cards) {
                resetCard(card);
            }
            return true;
        }
        return false;
    }

    /**
     * Development/testing hook: force the next refresh check to rebuild all cards.
     */
    public static boolean forceRefresh(ServerPlayer player, PlayerTidalData data) {
        data.lastRefreshDayIndex = Long.MIN_VALUE;
        return checkRefresh(player, data);
    }

    public static void resetCard(CardData card) {
        card.state = CardData.State.GRAY;
        card.previewLevel = -1;
        card.revealedLevel = -1;
        card.revealedItem = net.minecraft.world.item.ItemStack.EMPTY;
        card.revealedCount = 0;
        card.buyPrice = 0;
        card.menuOpen = false;
    }
}
