package com.trs.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * Payload sent from the server to the client to update a single card after
 * observation, purchase or abandonment. It contains the card index and the
 * serialized state for the updated card.
 */
public record UpdateCardPayload(int cardIndex, OpenScreenPayload.CardPayload card, int tideValue, int preserveRemaining,
                                int freeObserveUses, int observeDiscountUses, int observeDiscountPercent)
         {


    public static final PayloadCodec<UpdateCardPayload> STREAM_CODEC = new PayloadCodec<>() {
        @Override
        public void encode(FriendlyByteBuf buf, UpdateCardPayload value) {
            buf.writeVarInt(value.cardIndex());
            OpenScreenPayload.CardPayload c = value.card();
            buf.writeByte(c.state());
            buf.writeVarInt(c.previewLevel());
            buf.writeVarInt(c.revealedLevel());
            buf.writeNbt(c.itemTag());
            buf.writeUtf(c.rewardType());
            buf.writeUtf(c.rewardTarget());
            buf.writeVarInt(c.rewardDuration());
            buf.writeVarInt(c.rewardAmplifier());
            buf.writeVarInt(c.rewardValue());
            buf.writeVarInt(c.revealedCount());
            buf.writeVarInt(c.buyPrice());
            buf.writeVarInt(c.spinResult());
            buf.writeVarInt(c.randomLevel());
            buf.writeBoolean(c.preserved());
            buf.writeUtf(c.redeemCurrency());
            buf.writeVarInt(value.tideValue());
            buf.writeVarInt(value.preserveRemaining());
            buf.writeVarInt(value.freeObserveUses());
            buf.writeVarInt(value.observeDiscountUses());
            buf.writeVarInt(value.observeDiscountPercent());
        }

        @Override
        public UpdateCardPayload decode(FriendlyByteBuf buf) {
            int idx = buf.readVarInt();
            int state = buf.readUnsignedByte();
            int preview = buf.readVarInt();
            int reveal = buf.readVarInt();
            CompoundTag tag = PayloadCodec.readTag(buf);
            String rewardType = buf.readUtf();
            String rewardTarget = buf.readUtf();
            int rewardDuration = buf.readVarInt();
            int rewardAmplifier = buf.readVarInt();
            int rewardValue = buf.readVarInt();
            int count = buf.readVarInt();
            int price = buf.readVarInt();
            int spinResult = buf.readVarInt();
            int randomLevel = buf.readVarInt();
            boolean preserved = buf.readBoolean();
            String redeemCurrency = buf.readUtf();
            int tideValue = buf.readVarInt();
            int preserveRemaining = buf.readVarInt();
            int freeObserveUses = buf.readVarInt();
            int observeDiscountUses = buf.readVarInt();
            int observeDiscountPercent = buf.readVarInt();
            return new UpdateCardPayload(idx, new OpenScreenPayload.CardPayload(state, preview, reveal, tag,
                    rewardType, rewardTarget, rewardDuration, rewardAmplifier, rewardValue,
                    count, price, spinResult, randomLevel, preserved, redeemCurrency), tideValue, preserveRemaining,
                    freeObserveUses, observeDiscountUses, observeDiscountPercent);
        }
    };

}
