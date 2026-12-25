package com.trs.reward;

import com.trs.api.currency.TidalCurrencyApi;
import com.trs.currency.CurrencyRef;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Locale;

/** Shared identifiers and display helpers for built-in non-item reward types. */
public final class RewardTypes {
    public static final String ITEM = "item";
    public static final String EXPERIENCE = "experience";
    public static final String EFFECT = "effect";
    public static final String CURRENCY = "currency";
    public static final String TIDE = "tide";
    public static final String MODIFIER = "modifier";

    public static final String FREE_OBSERVE = "free_observe";
    public static final String OBSERVE_DISCOUNT = "observe_discount";
    public static final String EXTRA_REVEAL = "extra_reveal";
    public static final String PRESERVE_CHARGE = "preserve_charge";

    public static final List<String> EDITOR_TYPES = List.of(ITEM, EXPERIENCE, EFFECT, CURRENCY, TIDE, MODIFIER);
    public static final List<String> MODIFIERS = List.of(FREE_OBSERVE, OBSERVE_DISCOUNT, EXTRA_REVEAL, PRESERVE_CHARGE);

    private RewardTypes() {
    }

    public static String normalizeType(String raw) {
        String type = raw == null ? ITEM : raw.trim().toLowerCase(Locale.ROOT);
        return EDITOR_TYPES.contains(type) ? type : ITEM;
    }

    public static boolean isKnownModifier(String target) {
        return target != null && MODIFIERS.contains(target.trim().toLowerCase(Locale.ROOT));
    }

    public static String currencyTarget(CurrencyRef ref) {
        String key = ref.providerId() + "|" + ref.currencyId();
        return ref.components().isEmpty() ? key : key + "|" + ref.components();
    }

    public static CurrencyRef parseCurrencyTarget(String raw) {
        if (raw == null) return null;
        String[] parts = raw.trim().split("\\|", 3);
        if (parts.length < 2) return null;
        ResourceLocation provider = ResourceLocation.tryParse(parts[0].trim());
        ResourceLocation currency = ResourceLocation.tryParse(parts[1].trim());
        if (provider == null || currency == null) return null;
        try {
            return new CurrencyRef(provider, currency, parts.length == 3 ? parts[2] : "");
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    public static ItemStack createDisplayStack(String rawType, String target, int amount, int amplifier, int value) {
        String type = normalizeType(rawType);
        ItemStack stack;
        Component name;
        switch (type) {
            case EXPERIENCE -> {
                stack = new ItemStack(Items.EXPERIENCE_BOTTLE);
                name = Component.translatable("reward.trs.experience");
            }
            case EFFECT -> {
                stack = new ItemStack(Items.POTION);
                ResourceLocation id = ResourceLocation.tryParse(target == null ? "" : target);
                MobEffect effect = id == null ? null : BuiltInRegistries.MOB_EFFECT.get(id);
                Component effectName = effect == null ? Component.literal(target == null ? "?" : target) : effect.getDisplayName();
                name = Component.translatable("reward.trs.effect", effectName, amplifier + 1, Math.max(1, amount));
            }
            case CURRENCY -> {
                CurrencyRef ref = parseCurrencyTarget(target);
                stack = ref == null ? new ItemStack(Items.GOLD_NUGGET) : TidalCurrencyApi.displayIcon(ref);
                String key = ref == null ? "" : TidalCurrencyApi.displayTranslationKey(ref);
                name = key.isBlank() ? Component.literal(ref == null ? "?" : ref.currencyId().toString()) : Component.translatable(key);
            }
            case TIDE -> {
                stack = new ItemStack(Items.HEART_OF_THE_SEA);
                name = Component.translatable("reward.trs.tide_value");
            }
            case MODIFIER -> {
                String modifier = target == null ? "" : target.trim().toLowerCase(Locale.ROOT);
                stack = switch (modifier) {
                    case FREE_OBSERVE -> new ItemStack(Items.PAPER);
                    case OBSERVE_DISCOUNT -> new ItemStack(Items.EMERALD);
                    case EXTRA_REVEAL -> new ItemStack(Items.SPYGLASS);
                    case PRESERVE_CHARGE -> new ItemStack(Items.NAME_TAG);
                    default -> new ItemStack(Items.KNOWLEDGE_BOOK);
                };
                name = Component.translatable("reward.trs.modifier." + modifier, Math.max(0, value));
            }
            default -> {
                return ItemStack.EMPTY;
            }
        }
        stack.set(DataComponents.CUSTOM_NAME, name);
        return stack;
    }
}
