package com.trs;

import com.trs.api.currency.TidalCurrencyApi;
import com.trs.config.ConfigJson5;
import com.trs.config.TidalLevelsConfig;
import com.trs.config.TidalPoolsConfig;
import com.trs.config.TidalSpinConfig;
import com.trs.config.TrsSetConfig;
import com.trs.data.TidalAnalytics;
import com.trs.network.NetworkHandler;
import com.trs.registry.ModCreativeTabs;
import com.trs.registry.ModItems;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.InterModComms;
import net.neoforged.fml.event.lifecycle.InterModProcessEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;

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
        TidalCurrencyApi.bootstrap();
        ModItems.register(bus);
        ModCreativeTabs.register(bus);
        bus.addListener(NetworkHandler::registerPayloads);
        bus.addListener(this::processInterModComms);
        registerClientHooks(bus);
        NeoForge.EVENT_BUS.addListener(NetworkHandler::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(NetworkHandler::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(NetworkHandler::onPlayerLoggedOut);
        NeoForge.EVENT_BUS.addListener(NetworkHandler::onPlayerClone);
        NeoForge.EVENT_BUS.addListener(NetworkHandler::onServerStopping);
        NeoForge.EVENT_BUS.addListener(NetworkHandler::onServerStarting);
        NeoForge.EVENT_BUS.addListener(NetworkHandler::onServerStopped);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.TagsUpdatedEvent event) -> TidalPoolsConfig.invalidateCaches());
        NeoForge.EVENT_BUS.addListener(NetworkHandler::onRegisterCommands);

        Path configDir = FMLPaths.CONFIGDIR.get().resolve(MODID);
        try {
            Files.createDirectories(configDir);
        } catch (IOException e) {
            throw new RuntimeException("Failed to create config directory for " + MODID, e);
        }
        TidalLevelsConfig.load(ConfigJson5.configPath(configDir, "tidal_levels"));
        TidalPoolsConfig.load(ConfigJson5.configPath(configDir, "tidal_pools"));
        TidalSpinConfig.load(ConfigJson5.configPath(configDir, "tidal_spin"));
        TrsSetConfig.load(ConfigJson5.configPath(configDir, "trsset"));
    }

    private void processInterModComms(InterModProcessEvent event) {
        event.enqueueWork(() -> InterModComms.getMessages(MODID,
                        TidalCurrencyApi.IMC_REGISTER_PROVIDER::equals)
                .forEach(message -> {
                    Object value = message.getMessageSupplier().get();
                    if (value instanceof com.trs.api.currency.CurrencyProvider provider) {
                        TidalCurrencyApi.registerProvider(provider);
                    }
                }));
    }

    private static void registerClientHooks(IEventBus bus) {
        if (!FMLEnvironment.dist.isClient()) {
            return;
        }
        try {
            Class<?> hooksClass = Class.forName("com.trs.client.ClientKeyHandler");
            hooksClass.getMethod("init", IEventBus.class).invoke(null, bus);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to initialize client key handler", e);
        }
    }
}
