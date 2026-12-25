package com.trs.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.trs.config.TrsSetConfig;
import com.trs.item.TidalVoucherItem;
import com.trs.network.InteractCardPayload;
import com.trs.registry.ModItems;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.item.ItemColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import com.trs.config.ConfigScope;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import com.trs.network.NetworkHandler;
import org.lwjgl.glfw.GLFW;

public final class ClientKeyHandler {
    private static final KeyMapping TOGGLE_TIDAL_SCREEN = new KeyMapping(
            "key.trs.toggle_tidal_screen",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_G,
            "key.categories.trs"
    );

    private ClientKeyHandler() {}

    public static void init(IEventBus bus) {
        bus.addListener(ClientKeyHandler::onRegisterKeyMappings);
        bus.addListener(ClientKeyHandler::onRegisterItemColors);
        MinecraftForge.EVENT_BUS.addListener(ClientKeyHandler::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(ClientKeyHandler::onLoggedOut);
        MinecraftForge.EVENT_BUS.addListener(InventoryTidalTab::onScreenInit);
    }

    public static boolean matchesToggleKey(int keyCode, int scanCode) {
        return TOGGLE_TIDAL_SCREEN.matches(keyCode, scanCode);
    }

    private static void onLoggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        TidalClientData.clearConnection();
        ConfigScope.clearRemote();
        TidalClientData.refreshJei();
    }

    private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_TIDAL_SCREEN);
    }

    private static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
        ItemColor voucherColor = (stack, tintIndex) -> {
            if (tintIndex != 0 || !(stack.getItem() instanceof TidalVoucherItem voucher)) {
                return -1;
            }
            return TrsSetConfig.getLevelColor(voucher.getLevel());
        };
        event.register(voucherColor, ModItems.getVoucherItems());
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        while (TOGGLE_TIDAL_SCREEN.consumeClick()) {
            if (mc.player == null) {
                continue;
            }
            if (mc.screen instanceof TidalScreen) {
                mc.setScreen(null);
                TidalClientData.clear();
                continue;
            }
            if (mc.screen != null) {
                continue;
            }
            NetworkHandler.sendToServer(new InteractCardPayload(0, 0, 0));
        }
    }
}
