package com.trs.registry;

import com.trs.TRSMod;
import com.trs.item.TidalObservationCardItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Handles the registration of items for the mod. All items are registered via a
 * deferred register bound to the mod id.
 */
public final class ModItems {
    /** Deferred register for items. Uses the BuiltInRegistries.ITEM registry and the mod id. */
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(BuiltInRegistries.ITEM, TRSMod.MODID);

    /** The only item in this mod – the Tidal Observation Card. */
    public static final DeferredHolder<Item, TidalObservationCardItem> TIDAL_OBSERVATION_CARD = ITEMS.register(
            "tidal_observation_card",
            TidalObservationCardItem::new
    );

    private ModItems() {}

    /** Registers the deferred register on the provided event bus. */
    public static void register(IEventBus bus) {
        ITEMS.register(bus);
    }
}
