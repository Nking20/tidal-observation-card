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
 * contains the serialized state for all 12 cards so that the client can
 * reconstruct its UI. Card data is encoded sequentially using a compact
 * representation.
 */
public record OpenScreenPayload(List<CardPayload> cards) implements CustomPacketPayload {

    public static final Type<OpenScreenPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "open_screen"));

    /** Stream codec for encoding/decoding the entire payload. */
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenScreenPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public void encode(RegistryFriendlyByteBuf buf, OpenScreenPayload value) {
            List<CardPayload> list = value.cards();
            if (list.size() != 12) {
                throw new IllegalStateException("Expected 12 cards, got " + list.size());
            }
            for (CardPayload card : list) {
                buf.writeByte(card.state());
                VarInt.write(buf, card.previewLevel());
                VarInt.write(buf, card.revealedLevel());
                ByteBufCodecs.COMPOUND_TAG.encode(buf, card.itemTag());
                VarInt.write(buf, card.revealedCount());
                VarInt.write(buf, card.buyPrice());
            }
        }

        @Override
        public OpenScreenPayload decode(RegistryFriendlyByteBuf buf) {
            List<CardPayload> list = new ArrayList<>(12);
            for (int i = 0; i < 12; i++) {
                int state = buf.readUnsignedByte();
                int previewLevel = VarInt.read(buf);
                int revealedLevel = VarInt.read(buf);
                CompoundTag tag = ByteBufCodecs.COMPOUND_TAG.decode(buf);
                int revealedCount = VarInt.read(buf);
                int buyPrice = VarInt.read(buf);
                list.add(new CardPayload(state, previewLevel, revealedLevel, tag, revealedCount, buyPrice));
            }
            return new OpenScreenPayload(list);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record CardPayload(int state, int previewLevel, int revealedLevel, CompoundTag itemTag, int revealedCount,
                              int buyPrice) {
    }
}
