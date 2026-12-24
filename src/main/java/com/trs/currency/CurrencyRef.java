package com.trs.currency;

import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/** Identifies one currency inside a registered currency provider. */
public record CurrencyRef(ResourceLocation providerId, ResourceLocation currencyId) {
    public static final ResourceLocation ITEM_PROVIDER = ResourceLocation.fromNamespaceAndPath("trs", "item");
    public static final ResourceLocation VSS_PROVIDER = ResourceLocation.fromNamespaceAndPath("trs", "vss");
    public static final ResourceLocation FTB_PROVIDER = ResourceLocation.fromNamespaceAndPath("trs", "ftb_library");
    public static final ResourceLocation VSS_MONEY = ResourceLocation.fromNamespaceAndPath("viscript_shop", "money");
    public static final ResourceLocation FTB_CURRENCY = ResourceLocation.fromNamespaceAndPath("ftblibrary", "active_currency");

    public CurrencyRef {
        Objects.requireNonNull(providerId, "providerId");
        Objects.requireNonNull(currencyId, "currencyId");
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
}
