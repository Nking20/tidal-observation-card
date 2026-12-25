package com.trs.network;

import com.trs.config.TidalLevelsConfig;
import com.trs.config.TidalPoolsConfig;
import com.trs.config.TidalSpinConfig;
import com.trs.config.TrsSetConfig;
import com.trs.config.ConfigFingerprint;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public record TrsConfigSyncPayload(String tidalLevelsJson, String tidalPoolsJson, String trsSetJson, String tidalSpinJson, String revision)
         {

    private static final int MAX_CONFIG_LENGTH = 1_048_576;
    private static TrsConfigSyncPayload cached;

    public static final PayloadCodec<TrsConfigSyncPayload> STREAM_CODEC = new PayloadCodec<>() {
        @Override
        public void encode(FriendlyByteBuf buf, TrsConfigSyncPayload value) {
            buf.writeUtf(value.tidalLevelsJson(), MAX_CONFIG_LENGTH);
            buf.writeUtf(value.tidalPoolsJson(), MAX_CONFIG_LENGTH);
            buf.writeUtf(value.trsSetJson(), MAX_CONFIG_LENGTH);
            buf.writeUtf(value.tidalSpinJson(), MAX_CONFIG_LENGTH);
            buf.writeUtf(value.revision(), 64);
        }

        @Override
        public TrsConfigSyncPayload decode(FriendlyByteBuf buf) {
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

}
