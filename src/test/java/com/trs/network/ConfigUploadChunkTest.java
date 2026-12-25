package com.trs.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConfigUploadChunkTest {
    @Test
    void validSegmentIsBoundedAndRoundTrips() {
        int length = ConfigUploadChunk.CHUNK_BYTES;
        byte[] bytes = new byte[length];
        bytes[0] = 42;
        bytes[length - 1] = 7;
        ConfigUploadChunk segment = new ConfigUploadChunk(ConfigUploadChunk.FILE, 0, 123L,
                2 * length + 3, 0, bytes);
        assertTrue(segment.validHeader());
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ConfigUploadChunk.CODEC.encode(buf, segment);
            assertTrue(buf.readableBytes() < 32767);
            ConfigUploadChunk decoded = ConfigUploadChunk.CODEC.decodeMessage(buf);
            assertEquals(segment.kind(), decoded.kind());
            assertEquals(segment.file(), decoded.file());
            assertEquals(segment.requestId(), decoded.requestId());
            assertEquals(segment.total(), decoded.total());
            assertEquals(segment.offset(), decoded.offset());
            assertArrayEquals(segment.data(), decoded.data());
        } finally {
            buf.release();
        }
    }

    @Test
    void sizeOffsetAndTypeValidationRejectsInvalidHeaders() {
        int length = ConfigUploadChunk.CHUNK_BYTES;
        byte[] full = new byte[length];
        assertTrue(new ConfigUploadChunk(ConfigUploadChunk.POOL, -1, 3, length + 5, length, new byte[5]).validHeader());
        assertFalse(new ConfigUploadChunk(ConfigUploadChunk.POOL, -1, 3, ConfigUploadChunk.MAX_TOTAL_BYTES + 1, 0, full).validHeader());
        assertFalse(new ConfigUploadChunk(ConfigUploadChunk.POOL, -1, 3, length + 5, 1, full).validHeader());
        assertFalse(new ConfigUploadChunk(ConfigUploadChunk.POOL, -1, 3, length + 5, length, new byte[4]).validHeader());
        assertFalse(new ConfigUploadChunk(ConfigUploadChunk.POOL, -1, 0, length + 5, 0, full).validHeader());
        assertFalse(new ConfigUploadChunk(ConfigUploadChunk.FILE, -1, 3, length + 5, 0, full).validHeader());
        assertFalse(new ConfigUploadChunk(2, -1, 3, length + 5, 0, full).validHeader());
    }
}
