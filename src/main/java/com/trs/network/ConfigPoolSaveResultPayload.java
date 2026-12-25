package com.trs.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Acknowledges exactly one draft; failures never replace the client's draft. */
public record ConfigPoolSaveResultPayload(long requestId, boolean success, String status,
                                          OpenConfigScreenPayload snapshot)  {

    public static final PayloadCodec<ConfigPoolSaveResultPayload> STREAM_CODEC = new PayloadCodec<>() {
        @Override
        public void encode(FriendlyByteBuf buf, ConfigPoolSaveResultPayload value) {
            buf.writeLong(value.requestId());
            buf.writeBoolean(value.success());
            buf.writeUtf(value.status());
            if (value.success()) OpenConfigScreenPayload.STREAM_CODEC.encode(buf, value.snapshot());
        }

        @Override
        public ConfigPoolSaveResultPayload decode(FriendlyByteBuf buf) {
            long requestId = buf.readLong();
            boolean success = buf.readBoolean();
            String status = buf.readUtf();
            return new ConfigPoolSaveResultPayload(requestId, success, status,
                    success ? OpenConfigScreenPayload.STREAM_CODEC.decode(buf) : null);
        }
    };

}
