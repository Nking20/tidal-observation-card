package com.trs.network;

import net.minecraft.network.FriendlyByteBuf;

/** Segmented uploads are limited to the two authorized configuration save requests. */
record ConfigUploadChunk(int kind, int file, long requestId, int total, int offset, byte[] data) {
    static final int FILE = 0;
    static final int POOL = 1;
    static final int CHUNK_BYTES = 24 * 1024;
    static final int MAX_TOTAL_BYTES = 1024 * 1024;

    static final PayloadCodec<ConfigUploadChunk> CODEC = new PayloadCodec<>() {
        @Override public void encode(FriendlyByteBuf buf, ConfigUploadChunk value) {
            buf.writeVarInt(value.kind());
            buf.writeVarInt(value.file());
            buf.writeLong(value.requestId());
            buf.writeVarInt(value.total());
            buf.writeVarInt(value.offset());
            buf.writeByteArray(value.data());
        }

        @Override public ConfigUploadChunk decode(FriendlyByteBuf buf) {
            return new ConfigUploadChunk(buf.readVarInt(), buf.readVarInt(), buf.readLong(),
                    buf.readVarInt(), buf.readVarInt(), buf.readByteArray(CHUNK_BYTES));
        }
    };

    boolean validHeader() {
        return (kind == FILE || kind == POOL) && requestId > 0
                && (kind == FILE ? file >= 0 && com.trs.config.EditableConfigFile.byId(file) != null : file == -1)
                && total > CHUNK_BYTES && total <= MAX_TOTAL_BYTES
                && offset >= 0 && offset < total && offset % CHUNK_BYTES == 0
                && data.length == Math.min(CHUNK_BYTES, total - offset);
    }
}
