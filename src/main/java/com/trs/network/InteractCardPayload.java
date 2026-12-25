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
public record InteractCardPayload(int cardIndex, int action, int level, long viewToken, long requestId) implements CustomPacketPayload {
    public static final int ACTION_CLOSE = 8;

    public InteractCardPayload(int cardIndex, int action, int level) {
        this(cardIndex, action, level, 0, 0);
    }

    public boolean validFor(int accessibleCards, int pageSize) {
        boolean accessible = cardIndex >= 0 && cardIndex < accessibleCards;
        return switch (action) {
            case 0 -> cardIndex == 0 && level == 0;
            case 1 -> accessible && level >= 0 && level <= 5;
            case 2, 3, 4, 7 -> accessible && level == 0;
            case 5 -> accessible && pageSize > 0 && cardIndex % pageSize == 0 && level >= 1 && level <= 5;
            case 6 -> cardIndex == -1 && level >= 1 && level <= 3;
            case ACTION_CLOSE -> cardIndex == -1 && level == 0 && viewToken > 0 && requestId > 0;
            default -> false;
        };
    }

    /** Unique type identifier for this payload. */
    public static final Type<InteractCardPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "interact_card"));

    /** Stream codec describing how to encode and decode this payload. */
    public static final StreamCodec<RegistryFriendlyByteBuf, InteractCardPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, InteractCardPayload::cardIndex,
            ByteBufCodecs.VAR_INT, InteractCardPayload::action,
            ByteBufCodecs.VAR_INT, InteractCardPayload::level,
            ByteBufCodecs.VAR_LONG, InteractCardPayload::viewToken,
            ByteBufCodecs.VAR_LONG, InteractCardPayload::requestId,
            InteractCardPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
