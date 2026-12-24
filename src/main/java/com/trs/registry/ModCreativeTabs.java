package com.trs.registry;

import com.trs.TRSMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers the dedicated creative tab for the mod.
 */
public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, TRSMod.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TIDAL_OBSERVATION_TAB =
            CREATIVE_MODE_TABS.register("tidal_observation_card", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.trs"))
                    .icon(() -> ModItems.TIDAL_OBSERVATION_CARD.get().getDefaultInstance())
                    .withTabsBefore(CreativeModeTabs.TOOLS_AND_UTILITIES)
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.TIDAL_OBSERVATION_CARD.get());
                        output.accept(ModItems.OBSERVE_VOUCHER_1.get());
                        output.accept(ModItems.OBSERVE_VOUCHER_2.get());
                        output.accept(ModItems.OBSERVE_VOUCHER_3.get());
                        output.accept(ModItems.OBSERVE_VOUCHER_4.get());
                        output.accept(ModItems.OBSERVE_VOUCHER_5.get());
                        output.accept(ModItems.REDEEM_VOUCHER_1.get());
                        output.accept(ModItems.REDEEM_VOUCHER_2.get());
                        output.accept(ModItems.REDEEM_VOUCHER_3.get());
                        output.accept(ModItems.REDEEM_VOUCHER_4.get());
                        output.accept(ModItems.REDEEM_VOUCHER_5.get());
                    })
                    .build());

    private ModCreativeTabs() {}

    public static void register(IEventBus bus) {
        CREATIVE_MODE_TABS.register(bus);
    }
}
