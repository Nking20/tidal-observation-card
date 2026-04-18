package com.trs;

import com.trs.config.TidalLevelsConfig;
import com.trs.config.TidalPoolsConfig;
import com.trs.config.TrsSetConfig;
import com.trs.network.NetworkHandler;
import com.trs.registry.ModItems;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Main entry point of the mod.
 */
@Mod(TRSMod.MODID)
public class TRSMod {
    public static final String MODID = "trs";

    public TRSMod(IEventBus bus) {
        ModItems.register(bus);
        bus.addListener(NetworkHandler::registerPayloads);
        bus.addListener(TRSMod::onBuildCreativeTabContents);
        NeoForge.EVENT_BUS.addListener(NetworkHandler::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(NetworkHandler::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(NetworkHandler::onPlayerLoggedOut);
        NeoForge.EVENT_BUS.addListener(NetworkHandler::onServerStopping);
        NeoForge.EVENT_BUS.addListener(NetworkHandler::onRegisterCommands);

        Path configDir = FMLPaths.CONFIGDIR.get().resolve(MODID);
        try {
            Files.createDirectories(configDir);
        } catch (IOException e) {
            throw new RuntimeException("Failed to create config directory for " + MODID, e);
        }
        TidalLevelsConfig.load(preferJson5(configDir, "tidal_levels"));
        TidalPoolsConfig.load(preferJson5(configDir, "tidal_pools"));
        TrsSetConfig.load(preferJson5(configDir, "trsset"));
    }


    private static Path preferJson5(Path configDir, String baseName) {
        Path json5 = configDir.resolve(baseName + ".json5");
        if (Files.exists(json5)) {
            return json5;
        }
        Path legacyJson = configDir.resolve(baseName + ".json");
        if (Files.exists(legacyJson)) {
            return legacyJson;
        }
        return json5;
    }

    private static void onBuildCreativeTabContents(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(ModItems.TIDAL_OBSERVATION_CARD.get());
        }
    }
}
