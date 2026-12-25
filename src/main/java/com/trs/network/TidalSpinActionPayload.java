package com.trs.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public record TidalSpinActionPayload(int cardIndex, int action, int arg)  {
    public static final int ACTION_LOCK = 1;
    public static final int ACTION_ORB = 2;
    public static final int ACTION_MIRROR = 3;
    public static final int ACTION_SETTLE = 4;

    public boolean validArguments() {
        if (cardIndex <= 0) return false;
        return switch (action) {
            case ACTION_LOCK -> arg >= 0 && arg < 5;
            case ACTION_ORB -> arg >= 0 && arg < 4;
            case ACTION_MIRROR -> arg >= 0 && arg / 10 < 4 && arg % 10 < 4 && arg / 10 != arg % 10;
            case ACTION_SETTLE -> arg == 0;
            default -> false;
        };
    }


    public static final PayloadCodec<TidalSpinActionPayload> STREAM_CODEC = new PayloadCodec<>() {
        public void encode(FriendlyByteBuf buf, TidalSpinActionPayload value) {
            buf.writeVarInt(value.cardIndex());
            buf.writeVarInt(value.action());
            buf.writeVarInt(value.arg());
        }
        public TidalSpinActionPayload decode(FriendlyByteBuf buf) {
            return new TidalSpinActionPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
        }
    };

}
