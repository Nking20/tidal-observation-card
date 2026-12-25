package com.trs.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Payload sent from the server to the client when opening the tidal screen. It
 * contains the serialized state for all cards so that the client can
 * reconstruct its UI. Card data is encoded sequentially using a compact
 * representation.
 */
public record OpenScreenPayload(List<CardPayload> cards, int tideValue, int preserveRemaining,
                                int freeObserveUses, int observeDiscountUses, int observeDiscountPercent, long viewToken)
         {


    /** Stream codec for encoding/decoding the entire payload. */
    public static final PayloadCodec<OpenScreenPayload> STREAM_CODEC = new PayloadCodec<>() {
        @Override
        public void encode(FriendlyByteBuf buf, OpenScreenPayload value) {
            List<CardPayload> list = value.cards();
            buf.writeVarInt(list.size());
            for (CardPayload card : list) {
                buf.writeByte(card.state());
                buf.writeVarInt(card.previewLevel());
                buf.writeVarInt(card.revealedLevel());
                buf.writeNbt(card.itemTag());
                buf.writeUtf(card.rewardType());
                buf.writeUtf(card.rewardTarget());
                buf.writeVarInt(card.rewardDuration());
                buf.writeVarInt(card.rewardAmplifier());
                buf.writeVarInt(card.rewardValue());
                buf.writeVarInt(card.revealedCount());
                buf.writeVarInt(card.buyPrice());
                buf.writeVarInt(card.spinResult());
                buf.writeVarInt(card.randomLevel());
                buf.writeBoolean(card.preserved());
                buf.writeUtf(card.redeemCurrency());
            }
            buf.writeVarInt(value.tideValue());
            buf.writeVarInt(value.preserveRemaining());
            buf.writeVarInt(value.freeObserveUses());
            buf.writeVarInt(value.observeDiscountUses());
            buf.writeVarInt(value.observeDiscountPercent());
            buf.writeLong(value.viewToken());
        }

        @Override
        public OpenScreenPayload decode(FriendlyByteBuf buf) {
            int size = buf.readVarInt();
            if (size < 0 || size > com.trs.data.PlayerTidalData.MAX_CARD_COUNT) {
                throw new IllegalArgumentException("Invalid card count: " + size);
            }
            List<CardPayload> list = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                int state = buf.readUnsignedByte();
                int previewLevel = buf.readVarInt();
                int revealedLevel = buf.readVarInt();
                CompoundTag tag = PayloadCodec.readTag(buf);
                String rewardType = buf.readUtf();
                String rewardTarget = buf.readUtf();
                int rewardDuration = buf.readVarInt();
                int rewardAmplifier = buf.readVarInt();
                int rewardValue = buf.readVarInt();
                int revealedCount = buf.readVarInt();
                int buyPrice = buf.readVarInt();
                int spinResult = buf.readVarInt();
                int randomLevel = buf.readVarInt();
                boolean preserved = buf.readBoolean();
                list.add(new CardPayload(state, previewLevel, revealedLevel, tag, rewardType, rewardTarget,
                        rewardDuration, rewardAmplifier, rewardValue, revealedCount, buyPrice, spinResult, randomLevel, preserved, buf.readUtf()));
            }
            int tideValue = buf.readVarInt();
            int preserveRemaining = buf.readVarInt();
            int freeObserveUses = buf.readVarInt();
            int observeDiscountUses = buf.readVarInt();
            int observeDiscountPercent = buf.readVarInt();
            return new OpenScreenPayload(list, tideValue, preserveRemaining,
                    freeObserveUses, observeDiscountUses, observeDiscountPercent, buf.readLong());
        }
    };


    public record CardPayload(int state, int previewLevel, int revealedLevel, CompoundTag itemTag,
                              String rewardType, String rewardTarget, int rewardDuration, int rewardAmplifier, int rewardValue,
                              int revealedCount,
                              int buyPrice, int spinResult, int randomLevel, boolean preserved, String redeemCurrency) {
    }
}
