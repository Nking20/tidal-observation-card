package com.trs.currency;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Objects;

/** Identifies one currency inside a registered currency provider. */
public record CurrencyRef(ResourceLocation providerId, ResourceLocation currencyId, String components) {
    public static final ResourceLocation ITEM_PROVIDER = ResourceLocation.fromNamespaceAndPath("trs", "item");
    public static final ResourceLocation VSS_PROVIDER = ResourceLocation.fromNamespaceAndPath("trs", "vss");
    public static final ResourceLocation FTB_PROVIDER = ResourceLocation.fromNamespaceAndPath("trs", "ftb_library");
    public static final ResourceLocation VSS_MONEY = ResourceLocation.fromNamespaceAndPath("viscript_shop", "money");
    public static final ResourceLocation FTB_CURRENCY = ResourceLocation.fromNamespaceAndPath("ftblibrary", "active_currency");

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
        if (registries == null) return ItemStack.EMPTY;
        var json = new com.google.gson.JsonObject();
        json.addProperty("id", currencyId.toString());
        json.add("components", JsonParser.parseString(components));
        return ItemStack.CODEC.parse(registries.createSerializationContext(JsonOps.INSTANCE), json)
                .result().orElse(ItemStack.EMPTY);
    }

    public boolean matchesItem(ItemStack stack, ItemStack prototype) {
        return !stack.isEmpty() && !prototype.isEmpty() && stack.is(prototype.getItem())
                && (components.isEmpty() || ItemStack.isSameItemSameComponents(stack, prototype));
    }
}
