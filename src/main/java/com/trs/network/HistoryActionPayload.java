package com.trs.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public record HistoryActionPayload(int action)  {
    public static final int OPEN = 0;

    public static final PayloadCodec<HistoryActionPayload> STREAM_CODEC = new PayloadCodec<>() {
        public void encode(FriendlyByteBuf buf, HistoryActionPayload value) {
            buf.writeVarInt(value.action());
        }
        public HistoryActionPayload decode(FriendlyByteBuf buf) {
            return new HistoryActionPayload(buf.readVarInt());
        }
    };

}
