package com.trs.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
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
        implements CustomPacketPayload {

    public static final Type<OpenScreenPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "open_screen"));

    /** Stream codec for encoding/decoding the entire payload. */
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenScreenPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public void encode(RegistryFriendlyByteBuf buf, OpenScreenPayload value) {
            List<CardPayload> list = value.cards();
            VarInt.write(buf, list.size());
            for (CardPayload card : list) {
                buf.writeByte(card.state());
                VarInt.write(buf, card.previewLevel());
                VarInt.write(buf, card.revealedLevel());
                ByteBufCodecs.COMPOUND_TAG.encode(buf, card.itemTag());
                buf.writeUtf(card.rewardType());
                buf.writeUtf(card.rewardTarget());
                VarInt.write(buf, card.rewardDuration());
                VarInt.write(buf, card.rewardAmplifier());
                VarInt.write(buf, card.rewardValue());
                VarInt.write(buf, card.revealedCount());
                VarInt.write(buf, card.buyPrice());
                VarInt.write(buf, card.spinResult());
                VarInt.write(buf, card.randomLevel());
                buf.writeBoolean(card.preserved());
                buf.writeUtf(card.redeemCurrency());
            }
            VarInt.write(buf, value.tideValue());
            VarInt.write(buf, value.preserveRemaining());
            VarInt.write(buf, value.freeObserveUses());
            VarInt.write(buf, value.observeDiscountUses());
            VarInt.write(buf, value.observeDiscountPercent());
            buf.writeLong(value.viewToken());
        }

        @Override
        public OpenScreenPayload decode(RegistryFriendlyByteBuf buf) {
            int size = VarInt.read(buf);
            if (size < 0 || size > com.trs.data.PlayerTidalData.MAX_CARD_COUNT) {
                throw new IllegalArgumentException("Invalid card count: " + size);
            }
            List<CardPayload> list = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                int state = buf.readUnsignedByte();
                int previewLevel = VarInt.read(buf);
                int revealedLevel = VarInt.read(buf);
                CompoundTag tag = ByteBufCodecs.COMPOUND_TAG.decode(buf);
                String rewardType = buf.readUtf();
                String rewardTarget = buf.readUtf();
                int rewardDuration = VarInt.read(buf);
                int rewardAmplifier = VarInt.read(buf);
                int rewardValue = VarInt.read(buf);
                int revealedCount = VarInt.read(buf);
                int buyPrice = VarInt.read(buf);
                int spinResult = VarInt.read(buf);
                int randomLevel = VarInt.read(buf);
                boolean preserved = buf.readBoolean();
                list.add(new CardPayload(state, previewLevel, revealedLevel, tag, rewardType, rewardTarget,
                        rewardDuration, rewardAmplifier, rewardValue, revealedCount, buyPrice, spinResult, randomLevel, preserved, buf.readUtf()));
            }
            int tideValue = VarInt.read(buf);
            int preserveRemaining = VarInt.read(buf);
            int freeObserveUses = VarInt.read(buf);
            int observeDiscountUses = VarInt.read(buf);
            int observeDiscountPercent = VarInt.read(buf);
            return new OpenScreenPayload(list, tideValue, preserveRemaining,
                    freeObserveUses, observeDiscountUses, observeDiscountPercent, buf.readLong());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record CardPayload(int state, int previewLevel, int revealedLevel, CompoundTag itemTag,
                              String rewardType, String rewardTarget, int rewardDuration, int rewardAmplifier, int rewardValue,
                              int revealedCount,
                              int buyPrice, int spinResult, int randomLevel, boolean preserved, String redeemCurrency) {
    }
}
