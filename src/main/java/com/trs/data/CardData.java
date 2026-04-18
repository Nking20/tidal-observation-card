package com.trs.data;

import net.minecraft.world.item.ItemStack;

/**
 * Holds the per‑card state for a player's tidal observation data. Each card
 * progresses through Gray → White → Black states and stores associated
 * information such as the selected level, revealed item and cost.
 */
public class CardData {
    /**
     * Possible states of a card within the tidal system.
     */
    public enum State {
        /** The card has not been observed yet. */
        GRAY,
        /** The card has been observed and awaits purchase or abandonment. */
        WHITE,
        /** The card has been redeemed – the reward was purchased. */
        BLACK_REDEEMED,
        /** The card has been abandoned – a compensation was paid. */
        BLACK_ABANDONED
    }

    /** Current state of this card. */
    public State state = State.GRAY;
    /** Last level previewed. */
    public int previewLevel = -1;
    /** Final level revealed after observation. */
    public int revealedLevel = -1;
    /** The item stack revealed on observation. */
    public ItemStack revealedItem = ItemStack.EMPTY;
    /** The number of items revealed. */
    public int revealedCount = 0;
    /** Purchase price for the revealed reward. */
    public int buyPrice = 0;
    /** Whether the menu is currently open for this card. */
    public boolean menuOpen = false;

    /**
     * Deserializes the card data from NBT. Unknown fields are ignored.
     *
     * @param tag the tag to read from
     */
    public void fromTag(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        if (tag.contains("State", net.minecraft.nbt.Tag.TAG_INT)) {
            int ordinal = tag.getInt("State");
            this.state = State.values()[Math.min(Math.max(0, ordinal), State.values().length - 1)];
        }
        this.previewLevel = tag.getInt("Preview");
        this.revealedLevel = tag.getInt("RevealedLevel");
        if (tag.contains("Item", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            this.revealedItem = net.minecraft.world.item.ItemStack.parseOptional(registries, tag.getCompound("Item"));
        } else {
            this.revealedItem = net.minecraft.world.item.ItemStack.EMPTY;
        }
        this.revealedCount = tag.getInt("Count");
        this.buyPrice = tag.getInt("Price");
        // menuOpen is not persisted
        this.menuOpen = false;
    }

    /**
     * Serializes this card into NBT. Only relevant fields are written.
     *
     * @param tag the tag to write into
     */
    public void toTag(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        tag.putInt("State", this.state.ordinal());
        tag.putInt("Preview", this.previewLevel);
        tag.putInt("RevealedLevel", this.revealedLevel);
        if (!this.revealedItem.isEmpty()) {
            tag.put("Item", this.revealedItem.saveOptional(registries));
        }
        tag.putInt("Count", this.revealedCount);
        tag.putInt("Price", this.buyPrice);
    }
}