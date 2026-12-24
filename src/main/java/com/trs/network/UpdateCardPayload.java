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
public record UpdateCardPayload(int cardIndex, OpenScreenPayload.CardPayload card, int tideValue, int preserveRemaining,
                                int freeObserveUses, int observeDiscountUses, int observeDiscountPercent)
        implements CustomPacketPayload {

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
            buf.writeUtf(c.rewardType());
            buf.writeUtf(c.rewardTarget());
            VarInt.write(buf, c.rewardDuration());
            VarInt.write(buf, c.rewardAmplifier());
            VarInt.write(buf, c.rewardValue());
            VarInt.write(buf, c.revealedCount());
            VarInt.write(buf, c.buyPrice());
            VarInt.write(buf, c.spinResult());
            VarInt.write(buf, c.randomLevel());
            buf.writeBoolean(c.preserved());
            buf.writeUtf(c.redeemCurrency());
            VarInt.write(buf, value.tideValue());
            VarInt.write(buf, value.preserveRemaining());
            VarInt.write(buf, value.freeObserveUses());
            VarInt.write(buf, value.observeDiscountUses());
            VarInt.write(buf, value.observeDiscountPercent());
        }

        @Override
        public UpdateCardPayload decode(RegistryFriendlyByteBuf buf) {
            int idx = VarInt.read(buf);
            int state = buf.readUnsignedByte();
            int preview = VarInt.read(buf);
            int reveal = VarInt.read(buf);
            CompoundTag tag = ByteBufCodecs.COMPOUND_TAG.decode(buf);
            String rewardType = buf.readUtf();
            String rewardTarget = buf.readUtf();
            int rewardDuration = VarInt.read(buf);
            int rewardAmplifier = VarInt.read(buf);
            int rewardValue = VarInt.read(buf);
            int count = VarInt.read(buf);
            int price = VarInt.read(buf);
            int spinResult = VarInt.read(buf);
            int randomLevel = VarInt.read(buf);
            boolean preserved = buf.readBoolean();
            String redeemCurrency = buf.readUtf();
            int tideValue = VarInt.read(buf);
            int preserveRemaining = VarInt.read(buf);
            int freeObserveUses = VarInt.read(buf);
            int observeDiscountUses = VarInt.read(buf);
            int observeDiscountPercent = VarInt.read(buf);
            return new UpdateCardPayload(idx, new OpenScreenPayload.CardPayload(state, preview, reveal, tag,
                    rewardType, rewardTarget, rewardDuration, rewardAmplifier, rewardValue,
                    count, price, spinResult, randomLevel, preserved, redeemCurrency), tideValue, preserveRemaining,
                    freeObserveUses, observeDiscountUses, observeDiscountPercent);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
