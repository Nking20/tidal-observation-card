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
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.InterModComms;
import net.minecraftforge.fml.event.lifecycle.InterModProcessEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Main entry point of the mod.
 */
@Mod(TRSMod.MODID)
public class TRSMod {
    public static final String MODID = "trs";

    public TRSMod() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        TidalCurrencyApi.bootstrap();
        ModItems.register(bus);
        ModCreativeTabs.register(bus);
        NetworkHandler.registerPayloads();
        bus.addListener(this::processInterModComms);
        registerClientHooks(bus);
        MinecraftForge.EVENT_BUS.addListener(NetworkHandler::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(NetworkHandler::onPlayerLoggedIn);
        MinecraftForge.EVENT_BUS.addListener(NetworkHandler::onPlayerLoggedOut);
        MinecraftForge.EVENT_BUS.addListener(NetworkHandler::onPlayerClone);
        MinecraftForge.EVENT_BUS.addListener(NetworkHandler::onServerStopping);
        MinecraftForge.EVENT_BUS.addListener(NetworkHandler::onServerStarting);
        MinecraftForge.EVENT_BUS.addListener(NetworkHandler::onServerStopped);
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TagsUpdatedEvent event) -> TidalPoolsConfig.invalidateCaches());
        MinecraftForge.EVENT_BUS.addListener(NetworkHandler::onRegisterCommands);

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
