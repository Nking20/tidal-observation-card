package com.trs.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Acknowledges exactly one draft; failures never replace the client's draft. */
public record ConfigPoolSaveResultPayload(long requestId, boolean success, String status,
                                          OpenConfigScreenPayload snapshot) implements CustomPacketPayload {
    public static final Type<ConfigPoolSaveResultPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "config_pool_save_result"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ConfigPoolSaveResultPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public void encode(RegistryFriendlyByteBuf buf, ConfigPoolSaveResultPayload value) {
            buf.writeLong(value.requestId());
            buf.writeBoolean(value.success());
            buf.writeUtf(value.status());
            if (value.success()) OpenConfigScreenPayload.STREAM_CODEC.encode(buf, value.snapshot());
        }

        @Override
        public ConfigPoolSaveResultPayload decode(RegistryFriendlyByteBuf buf) {
            long requestId = buf.readLong();
            boolean success = buf.readBoolean();
            String status = buf.readUtf();
            return new ConfigPoolSaveResultPayload(requestId, success, status,
                    success ? OpenConfigScreenPayload.STREAM_CODEC.decode(buf) : null);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
