package com.trs.data;

/**
 * Stores all tidal card data for a single player. The refresh timestamp and
 * twelve card slots are persisted per player. When the epoch day changes,
 * all cards are reset to their initial state.
 */
public class PlayerTidalData {
    /** The last effective in-game refresh day this data was refreshed. */
    public long lastRefreshDayIndex = Long.MIN_VALUE;
    /** Whether /trs try test refresh mode is enabled for this player. */
    public boolean manualRefreshEnabled = false;
    /** Array of twelve cards maintained for the player. */
    public final CardData[] cards = new CardData[12];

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
        tag.putBoolean("ManualRefreshEnabled", this.manualRefreshEnabled);
        for (int i = 0; i < cards.length; i++) {
            net.minecraft.nbt.CompoundTag cardTag = new net.minecraft.nbt.CompoundTag();
            cards[i].toTag(cardTag, registries);
            tag.put("Card" + i, cardTag);
        }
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
        if (tag.contains("LastRefreshDay", net.minecraft.nbt.Tag.TAG_LONG)) {
            data.lastRefreshDayIndex = tag.getLong("LastRefreshDay");
        } else if (tag.contains("LastRefresh", net.minecraft.nbt.Tag.TAG_LONG)) {
            data.lastRefreshDayIndex = tag.getLong("LastRefresh");
        }
        data.manualRefreshEnabled = tag.getBoolean("ManualRefreshEnabled");
        for (int i = 0; i < data.cards.length; i++) {
            String key = "Card" + i;
            if (tag.contains(key, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                net.minecraft.nbt.CompoundTag cardTag = tag.getCompound(key);
                data.cards[i].fromTag(cardTag, registries);
            }
        }
        return data;
    }
}