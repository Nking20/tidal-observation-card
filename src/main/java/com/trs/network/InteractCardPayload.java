package com.trs.network;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Represents an interaction request from the client to the server. This payload
 * carries the index of the card being interacted with, the action to perform
 * and the level associated with the action (for preview and confirm actions).
 */
public record InteractCardPayload(int cardIndex, int action, int level) implements CustomPacketPayload {

    /** Unique type identifier for this payload. */
    public static final Type<InteractCardPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "interact_card"));

    /** Stream codec describing how to encode and decode this payload. */
    public static final StreamCodec<RegistryFriendlyByteBuf, InteractCardPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, InteractCardPayload::cardIndex,
            ByteBufCodecs.VAR_INT, InteractCardPayload::action,
            ByteBufCodecs.VAR_INT, InteractCardPayload::level,
            InteractCardPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
