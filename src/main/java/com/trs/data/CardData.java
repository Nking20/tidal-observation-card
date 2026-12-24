package com.trs.data;

import com.trs.currency.CurrencyRef;
import com.trs.reward.RewardTypes;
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
        BLACK_ABANDONED,
        /** Legacy ordinal kept for saves containing a completed white-card spin. */
        BLACK_SPUN
    }

    /** Current state of this card. */
    public State state = State.GRAY;
    /** Last level previewed. */
    public int previewLevel = -1;
    /** Final level revealed after observation. */
    public int revealedLevel = -1;
    /** The item stack revealed on observation. */
    public ItemStack revealedItem = ItemStack.EMPTY;
    /** Built-in reward type. Legacy saves default to item. */
    public String rewardType = "item";
    /** Type-specific target such as an effect id, currency pair or modifier id. */
    public String rewardTarget = "";
    /** Effect duration in ticks, when applicable. */
    public int rewardDuration = 0;
    /** Zero-based effect amplifier, when applicable. */
    public int rewardAmplifier = 0;
    /** Optional type-specific value, such as a discount percentage. */
    public int rewardValue = 0;
    /** The number of items revealed. */
    public int revealedCount = 0;
    /** Purchase price for the revealed reward. */
    public int buyPrice = 0;
    /** Redemption currency at reveal time, absent on old saves. */
    public CurrencyRef redeemCurrency;
    /** Tidal spin hand result ordinal for BLACK_SPUN cards. */
    public int spinResult = -1;
    /** Fixed random level used by random_single observe mode. */
    public int randomLevel = -1;
    /** Whether this white card will survive the next refresh. */
    public boolean preserved = false;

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
        this.rewardType = tag.contains("RewardType", net.minecraft.nbt.Tag.TAG_STRING) ? tag.getString("RewardType") : "item";
        this.rewardTarget = tag.getString("RewardTarget");
        this.rewardDuration = Math.max(0, tag.getInt("RewardDuration"));
        this.rewardAmplifier = Math.max(0, tag.getInt("RewardAmplifier"));
        this.rewardValue = Math.max(0, tag.getInt("RewardValue"));
        this.revealedCount = tag.getInt("Count");
        this.buyPrice = tag.getInt("Price");
        this.redeemCurrency = RewardTypes.parseCurrencyTarget(tag.getString("RedeemCurrency"));
        this.spinResult = tag.getInt("SpinResult");
        this.randomLevel = tag.contains("RandomLevel", net.minecraft.nbt.Tag.TAG_INT) ? tag.getInt("RandomLevel") : -1;
        this.preserved = tag.getBoolean("Preserved");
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
            ItemStack displayPrototype = this.revealedItem.copy();
            displayPrototype.setCount(1);
            tag.put("Item", displayPrototype.saveOptional(registries));
        }
        tag.putString("RewardType", this.rewardType == null || this.rewardType.isBlank() ? "item" : this.rewardType);
        if (this.rewardTarget != null && !this.rewardTarget.isBlank()) tag.putString("RewardTarget", this.rewardTarget);
        if (this.rewardDuration > 0) tag.putInt("RewardDuration", this.rewardDuration);
        if (this.rewardAmplifier > 0) tag.putInt("RewardAmplifier", this.rewardAmplifier);
        if (this.rewardValue > 0) tag.putInt("RewardValue", this.rewardValue);
        tag.putInt("Count", this.revealedCount);
        tag.putInt("Price", this.buyPrice);
        if (redeemCurrency != null) tag.putString("RedeemCurrency", RewardTypes.currencyTarget(redeemCurrency));
        tag.putInt("SpinResult", this.spinResult);
        tag.putInt("RandomLevel", this.randomLevel);
        tag.putBoolean("Preserved", this.preserved);
    }
}
