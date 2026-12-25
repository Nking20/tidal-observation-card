package com.trs.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * Payload sent from the server to the client to instruct the client to
 * immediately close the tidal observation screen.
 */
public record CloseScreenPayload()  {


    public static final PayloadCodec<CloseScreenPayload> STREAM_CODEC = new PayloadCodec<>() {
        @Override
        public void encode(FriendlyByteBuf buf, CloseScreenPayload value) {
        }

        @Override
        public CloseScreenPayload decode(FriendlyByteBuf buf) {
            return new CloseScreenPayload();
        }
    };

}
