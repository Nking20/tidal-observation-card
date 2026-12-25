package com.trs.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server-authoritative feedback for card actions. */
public record TidalActionResultPayload(int cardIndex, int result) implements CustomPacketPayload {
    public static final int ACTION_COMPLETE = 0;
    public static final int REDEEM_NOT_ENOUGH = 1;
    public static final int OBSERVE_NOT_ENOUGH = 2;
    public static final int ABANDON_COMPLETE = 3;

    public static final Type<TidalActionResultPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "tidal_action_result"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TidalActionResultPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public void encode(RegistryFriendlyByteBuf buf, TidalActionResultPayload value) {
            VarInt.write(buf, value.cardIndex());
            VarInt.write(buf, value.result());
        }

        @Override
        public TidalActionResultPayload decode(RegistryFriendlyByteBuf buf) {
            return new TidalActionResultPayload(VarInt.read(buf), VarInt.read(buf));
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
