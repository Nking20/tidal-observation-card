package com.trs.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.CompoundTag;

/** Wire codecs remain explicit and bounded for Forge 1.20.1. */
interface PayloadCodec<T> {
    void encode(FriendlyByteBuf buffer, T message);
    T decode(FriendlyByteBuf buffer);

    default void encodeMessage(T message, FriendlyByteBuf buffer) {
        encode(buffer, message);
    }

    default T decodeMessage(FriendlyByteBuf buffer) {
        T message = decode(buffer);
        if (buffer.isReadable()) throw new IllegalArgumentException("Unexpected trailing TRS packet data");
        return message;
    }

    static CompoundTag readTag(FriendlyByteBuf buffer) {
        CompoundTag tag = buffer.readNbt();
        return tag == null ? new CompoundTag() : tag;
    }
}
