package com.trs.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Payload sent from the server to the client to instruct the client to
 * immediately close the tidal observation screen.
 */
public record CloseScreenPayload() implements CustomPacketPayload {

    public static final Type<CloseScreenPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "close_screen"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CloseScreenPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public void encode(RegistryFriendlyByteBuf buf, CloseScreenPayload value) {
        }

        @Override
        public CloseScreenPayload decode(RegistryFriendlyByteBuf buf) {
            return new CloseScreenPayload();
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
