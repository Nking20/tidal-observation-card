package com.trs.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record HistoryActionPayload(int action) implements CustomPacketPayload {
    public static final int OPEN = 0;
    public static final Type<HistoryActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "history_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HistoryActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, HistoryActionPayload::action,
            HistoryActionPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
