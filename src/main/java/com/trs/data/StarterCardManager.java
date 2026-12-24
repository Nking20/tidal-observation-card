package com.trs.data;

import com.trs.config.TrsSetConfig;
import com.trs.registry.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Grants the starter observation card exactly once per player when enabled.
 */
public final class StarterCardManager {
    private static final String PERSISTENT_KEY = "trs_received_starter_card";
    private static final String TIDAL_DATA_KEY = "trs_tidal";

    private StarterCardManager() {}

    public static boolean ensureStarterCard(ServerPlayer player) {
        if (!TrsSetConfig.grantStarterCardOnFirstJoin()) {
            return false;
        }
        CompoundTag data = player.getPersistentData();
        if (data.getBoolean(PERSISTENT_KEY)) {
            return false;
        }
        // Older players can already have TRS data even if an earlier clone lost
        // the standalone starter marker. Treat them as established players.
        if (data.contains(TIDAL_DATA_KEY, Tag.TAG_COMPOUND)) {
            data.putBoolean(PERSISTENT_KEY, true);
            return false;
        }
        if (PlayerInventoryAccess.hasObservationCard(player)) {
            data.putBoolean(PERSISTENT_KEY, true);
            return false;
        }

        ItemStack starterCard = ModItems.TIDAL_OBSERVATION_CARD.get().getDefaultInstance();
        boolean added = player.getInventory().add(starterCard);
        if (!added) {
            player.spawnAtLocation(starterCard);
        }
        data.putBoolean(PERSISTENT_KEY, true);
        return true;
    }

    public static void copyPersistentState(Player original, Player replacement) {
        CompoundTag originalData = original.getPersistentData();
        if (originalData.getBoolean(PERSISTENT_KEY)
                || originalData.contains(TIDAL_DATA_KEY, Tag.TAG_COMPOUND)) {
            replacement.getPersistentData().putBoolean(PERSISTENT_KEY, true);
        }
    }
}
