package com.trs.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TidalSpinActionPayload(int cardIndex, int action, int arg) implements CustomPacketPayload {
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

    public static final Type<TidalSpinActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "tidal_spin_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TidalSpinActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, TidalSpinActionPayload::cardIndex,
            ByteBufCodecs.VAR_INT, TidalSpinActionPayload::action,
            ByteBufCodecs.VAR_INT, TidalSpinActionPayload::arg,
            TidalSpinActionPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
