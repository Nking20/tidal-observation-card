package com.trs.config;

import net.neoforged.fml.LogicalSide;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.util.thread.EffectiveSide;

public final class ConfigScope {
    private ConfigScope() {}

    public static boolean useRemoteView() {
        return FMLEnvironment.dist == net.neoforged.api.distmarker.Dist.CLIENT
                && EffectiveSide.get() == LogicalSide.CLIENT;
    }

    public static void clearRemote() {
        TrsSetConfig.clearSynced();
        TidalSpinConfig.clearSynced();
        TidalLevelsConfig.clearSynced();
        TidalPoolsConfig.clearSynced();
    }
}
