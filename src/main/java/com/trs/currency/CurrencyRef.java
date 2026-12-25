package com.trs.currency;

import com.google.gson.JsonParser;
import com.trs.config.LegacyItemData;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Objects;

/** Identifies one currency inside a registered currency provider. */
public record CurrencyRef(ResourceLocation providerId, ResourceLocation currencyId, String components) {
    public static final ResourceLocation ITEM_PROVIDER = new ResourceLocation("trs", "item");
    public static final ResourceLocation VSS_PROVIDER = new ResourceLocation("trs", "vss");
    public static final ResourceLocation FTB_PROVIDER = new ResourceLocation("trs", "ftb_library");
    public static final ResourceLocation VSS_MONEY = new ResourceLocation("viscript_shop", "money");
    public static final ResourceLocation FTB_CURRENCY = new ResourceLocation("ftblibrary", "active_currency");

    public CurrencyRef {
        Objects.requireNonNull(providerId, "providerId");
        Objects.requireNonNull(currencyId, "currencyId");
        Objects.requireNonNull(components, "components");
        if (!components.isEmpty()) {
            if (!ITEM_PROVIDER.equals(providerId) || components.length() > 2048) {
                throw new IllegalArgumentException("Currency components must describe an item and fit within 2048 characters");
            }
            components = JsonParser.parseString(components).getAsJsonObject().toString();
        }
    }

    public CurrencyRef(ResourceLocation providerId, ResourceLocation currencyId) {
        this(providerId, currencyId, "");
    }

    public static CurrencyRef item(ResourceLocation itemId) {
        return new CurrencyRef(ITEM_PROVIDER, itemId);
    }

    public static CurrencyRef vssMoney() {
        return new CurrencyRef(VSS_PROVIDER, VSS_MONEY);
    }

    public static CurrencyRef ftbCurrency() {
        return new CurrencyRef(FTB_PROVIDER, FTB_CURRENCY);
    }

    public boolean isItem() {
        return ITEM_PROVIDER.equals(providerId);
    }

    public ItemStack itemPrototype(HolderLookup.Provider registries) {
        if (!isItem()) return ItemStack.EMPTY;
        var item = BuiltInRegistries.ITEM.get(currencyId);
        if (item == Items.AIR) return ItemStack.EMPTY;
        if (components.isEmpty()) return new ItemStack(item);
        var stack = new ItemStack(item);
        return LegacyItemData.apply(stack, components, null) ? stack : ItemStack.EMPTY;
    }

    public boolean matchesItem(ItemStack stack, ItemStack prototype) {
        return !stack.isEmpty() && !prototype.isEmpty() && stack.is(prototype.getItem())
                && (components.isEmpty() || ItemStack.isSameItemSameTags(stack, prototype));
    }
}
