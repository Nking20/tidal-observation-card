package com.trs.network;

import com.trs.config.TidalLevelsConfig;
import com.trs.config.TidalPoolsConfig;
import com.trs.config.TidalSpinConfig;
import com.trs.config.TrsSetConfig;
import com.trs.config.ConfigFingerprint;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TrsConfigSyncPayload(String tidalLevelsJson, String tidalPoolsJson, String trsSetJson, String tidalSpinJson, String revision)
        implements CustomPacketPayload {
    public static final Type<TrsConfigSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("trs", "config_sync"));
    private static final int MAX_CONFIG_LENGTH = 1_048_576;
    private static TrsConfigSyncPayload cached;

    public static final StreamCodec<RegistryFriendlyByteBuf, TrsConfigSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public void encode(RegistryFriendlyByteBuf buf, TrsConfigSyncPayload value) {
            buf.writeUtf(value.tidalLevelsJson(), MAX_CONFIG_LENGTH);
            buf.writeUtf(value.tidalPoolsJson(), MAX_CONFIG_LENGTH);
            buf.writeUtf(value.trsSetJson(), MAX_CONFIG_LENGTH);
            buf.writeUtf(value.tidalSpinJson(), MAX_CONFIG_LENGTH);
            buf.writeUtf(value.revision(), 64);
        }

        @Override
        public TrsConfigSyncPayload decode(RegistryFriendlyByteBuf buf) {
            return new TrsConfigSyncPayload(
                    buf.readUtf(MAX_CONFIG_LENGTH),
                    buf.readUtf(MAX_CONFIG_LENGTH),
                    buf.readUtf(MAX_CONFIG_LENGTH),
                    buf.readUtf(MAX_CONFIG_LENGTH),
                    buf.readUtf(64)
            );
        }
    };

    public static synchronized TrsConfigSyncPayload fromServerConfig() {
        String levels = TidalLevelsConfig.getConfiguredRawText();
        String pools = TidalPoolsConfig.getConfiguredRawText();
        String settings = TrsSetConfig.getConfiguredRawText();
        String spin = TidalSpinConfig.getConfiguredRawText();
        if (cached == null || !cached.tidalLevelsJson().equals(levels) || !cached.tidalPoolsJson().equals(pools)
                || !cached.trsSetJson().equals(settings) || !cached.tidalSpinJson().equals(spin)) {
            cached = new TrsConfigSyncPayload(levels, pools, settings, spin, ConfigFingerprint.of(levels, pools, settings, spin));
        }
        return cached;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
