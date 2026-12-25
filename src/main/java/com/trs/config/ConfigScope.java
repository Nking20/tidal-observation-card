package com.trs.config;

import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.util.thread.EffectiveSide;

public final class ConfigScope {
    private ConfigScope() {}

    public static boolean useRemoteView() {
        return FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT
                && EffectiveSide.get() == LogicalSide.CLIENT;
    }

    public static void clearRemote() {
        TrsSetConfig.clearSynced();
        TidalSpinConfig.clearSynced();
        TidalLevelsConfig.clearSynced();
        TidalPoolsConfig.clearSynced();
    }
}
