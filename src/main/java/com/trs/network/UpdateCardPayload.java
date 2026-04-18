package com.trs.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Payload sent from the server to the client to update a single card after
 * observation, purchase or abandonment. It contains the card index and the
 * serialized state for the updated card.
 */
public record UpdateCardPayload(int cardIndex, OpenScreenPayload.CardPayload card) implements CustomPacketPayload {

    public static final Type<UpdateCardPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "update_card"));

    public static final StreamCodec<RegistryFriendlyByteBuf, UpdateCardPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public void encode(RegistryFriendlyByteBuf buf, UpdateCardPayload value) {
            VarInt.write(buf, value.cardIndex());
            OpenScreenPayload.CardPayload c = value.card();
            buf.writeByte(c.state());
            VarInt.write(buf, c.previewLevel());
            VarInt.write(buf, c.revealedLevel());
            ByteBufCodecs.COMPOUND_TAG.encode(buf, c.itemTag());
            VarInt.write(buf, c.revealedCount());
            VarInt.write(buf, c.buyPrice());
        }

        @Override
        public UpdateCardPayload decode(RegistryFriendlyByteBuf buf) {
            int idx = VarInt.read(buf);
            int state = buf.readUnsignedByte();
            int preview = VarInt.read(buf);
            int reveal = VarInt.read(buf);
            CompoundTag tag = ByteBufCodecs.COMPOUND_TAG.decode(buf);
            int count = VarInt.read(buf);
            int price = VarInt.read(buf);
            return new UpdateCardPayload(idx, new OpenScreenPayload.CardPayload(state, preview, reveal, tag, count, price));
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
