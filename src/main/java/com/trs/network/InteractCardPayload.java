package com.trs.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * Represents an interaction request from the client to the server. This payload
 * carries the index of the card being interacted with, the action to perform
 * and the level associated with the action (for preview and confirm actions).
 */
public record InteractCardPayload(int cardIndex, int action, int level, long viewToken, long requestId)  {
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


    /** Stream codec describing how to encode and decode this payload. */
    public static final PayloadCodec<InteractCardPayload> STREAM_CODEC = new PayloadCodec<>() {
        public void encode(FriendlyByteBuf buf, InteractCardPayload value) {
            buf.writeVarInt(value.cardIndex());
            buf.writeVarInt(value.action());
            buf.writeVarInt(value.level());
            buf.writeVarLong(value.viewToken());
            buf.writeVarLong(value.requestId());
        }
        public InteractCardPayload decode(FriendlyByteBuf buf) {
            return new InteractCardPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarLong(), buf.readVarLong());
        }
    };

}
