package com.trs.registry;

import com.trs.TRSMod;
import com.trs.item.TidalObservationCardItem;
import com.trs.item.TidalVoucherItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ItemLike;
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
    public static final DeferredHolder<Item, TidalVoucherItem> OBSERVE_VOUCHER_1 = registerVoucher("observe_voucher_1", TidalVoucherItem.VoucherType.OBSERVE, 1);
    public static final DeferredHolder<Item, TidalVoucherItem> OBSERVE_VOUCHER_2 = registerVoucher("observe_voucher_2", TidalVoucherItem.VoucherType.OBSERVE, 2);
    public static final DeferredHolder<Item, TidalVoucherItem> OBSERVE_VOUCHER_3 = registerVoucher("observe_voucher_3", TidalVoucherItem.VoucherType.OBSERVE, 3);
    public static final DeferredHolder<Item, TidalVoucherItem> OBSERVE_VOUCHER_4 = registerVoucher("observe_voucher_4", TidalVoucherItem.VoucherType.OBSERVE, 4);
    public static final DeferredHolder<Item, TidalVoucherItem> OBSERVE_VOUCHER_5 = registerVoucher("observe_voucher_5", TidalVoucherItem.VoucherType.OBSERVE, 5);
    public static final DeferredHolder<Item, TidalVoucherItem> REDEEM_VOUCHER_1 = registerVoucher("redeem_voucher_1", TidalVoucherItem.VoucherType.REDEEM, 1);
    public static final DeferredHolder<Item, TidalVoucherItem> REDEEM_VOUCHER_2 = registerVoucher("redeem_voucher_2", TidalVoucherItem.VoucherType.REDEEM, 2);
    public static final DeferredHolder<Item, TidalVoucherItem> REDEEM_VOUCHER_3 = registerVoucher("redeem_voucher_3", TidalVoucherItem.VoucherType.REDEEM, 3);
    public static final DeferredHolder<Item, TidalVoucherItem> REDEEM_VOUCHER_4 = registerVoucher("redeem_voucher_4", TidalVoucherItem.VoucherType.REDEEM, 4);
    public static final DeferredHolder<Item, TidalVoucherItem> REDEEM_VOUCHER_5 = registerVoucher("redeem_voucher_5", TidalVoucherItem.VoucherType.REDEEM, 5);
    public static final DeferredHolder<Item, TidalVoucherItem> SPIN_VOUCHER = registerVoucher("spin_voucher", TidalVoucherItem.VoucherType.SPIN, 0);

    private ModItems() {}

    private static DeferredHolder<Item, TidalVoucherItem> registerVoucher(String name, TidalVoucherItem.VoucherType type, int level) {
        return ITEMS.register(name, () -> new TidalVoucherItem(type, level));
    }

    public static ItemLike getObserveVoucher(int level) {
        return switch (level) {
            case 1 -> OBSERVE_VOUCHER_1.get();
            case 2 -> OBSERVE_VOUCHER_2.get();
            case 3 -> OBSERVE_VOUCHER_3.get();
            case 4 -> OBSERVE_VOUCHER_4.get();
            case 5 -> OBSERVE_VOUCHER_5.get();
            default -> throw new IllegalArgumentException("Unsupported observe voucher level: " + level);
        };
    }

    public static ItemLike getRedeemVoucher(int level) {
        return switch (level) {
            case 1 -> REDEEM_VOUCHER_1.get();
            case 2 -> REDEEM_VOUCHER_2.get();
            case 3 -> REDEEM_VOUCHER_3.get();
            case 4 -> REDEEM_VOUCHER_4.get();
            case 5 -> REDEEM_VOUCHER_5.get();
            default -> throw new IllegalArgumentException("Unsupported redeem voucher level: " + level);
        };
    }

    public static ItemLike[] getVoucherItems() {
        return new ItemLike[]{
                OBSERVE_VOUCHER_1.get(), OBSERVE_VOUCHER_2.get(), OBSERVE_VOUCHER_3.get(), OBSERVE_VOUCHER_4.get(), OBSERVE_VOUCHER_5.get(),
                REDEEM_VOUCHER_1.get(), REDEEM_VOUCHER_2.get(), REDEEM_VOUCHER_3.get(), REDEEM_VOUCHER_4.get(), REDEEM_VOUCHER_5.get(),
                SPIN_VOUCHER.get()
        };
    }

    /** Registers the deferred register on the provided event bus. */
    public static void register(IEventBus bus) {
        ITEMS.register(bus);
    }
}
