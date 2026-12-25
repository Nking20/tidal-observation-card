package com.trs.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Server-authoritative feedback for card actions. */
public record TidalActionResultPayload(int cardIndex, int result)  {
    public static final int ACTION_COMPLETE = 0;
    public static final int REDEEM_NOT_ENOUGH = 1;
    public static final int OBSERVE_NOT_ENOUGH = 2;
    public static final int ABANDON_COMPLETE = 3;


    public static final PayloadCodec<TidalActionResultPayload> STREAM_CODEC = new PayloadCodec<>() {
        @Override
        public void encode(FriendlyByteBuf buf, TidalActionResultPayload value) {
            buf.writeVarInt(value.cardIndex());
            buf.writeVarInt(value.result());
        }

        @Override
        public TidalActionResultPayload decode(FriendlyByteBuf buf) {
            return new TidalActionResultPayload(buf.readVarInt(), buf.readVarInt());
        }
    };

}
