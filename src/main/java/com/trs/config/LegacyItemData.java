package com.trs.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

import java.util.Map;

/** Translates the supported subset of 1.21 item components into 1.20.1 NBT.
 * Unknown/invalid component data is rejected rather than silently yielding a different reward.
 * Native NBT also accepts a lossless single-key JSON wrapper for SNBT sent by the editor.
 */
public final class LegacyItemData {
    private static final Logger LOGGER = LogUtils.getLogger();
    private LegacyItemData() {}

    public static boolean apply(ItemStack stack, String componentsJson, String customDataJson) {
        if (stack.isEmpty()) return false;
        boolean components = componentsJson != null && !componentsJson.isBlank();
        boolean custom = customDataJson != null && !customDataJson.isBlank();
        if (!components && !custom) return true;
        try {
            CompoundTag tag = stack.hasTag() ? stack.getTag().copy() : new CompoundTag();
            if (components) {
                JsonObject object = JsonParser.parseString(componentsJson).getAsJsonObject();
                // Apply raw data before explicit components; explicit fields are authoritative.
                if (object.has("minecraft:custom_data"))
                    tag.merge(convertNbt(object.get("minecraft:custom_data")));
                if (object.has("custom_data")) tag.merge(convertNbt(object.get("custom_data")));
                if (custom) tag.merge(convertNbt(JsonParser.parseString(customDataJson)));
                for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                    String key = entry.getKey().startsWith("minecraft:") ? entry.getKey().substring(10) : entry.getKey();
                    JsonElement value = entry.getValue();
                    switch (key) {
                        case "custom_data" -> { }
                        case "custom_name", "item_name" -> {
                            CompoundTag display = tag.getCompound("display");
                            display.putString("Name", serializedComponent(value));
                            tag.put("display", display);
                        }
                        case "lore" -> {
                            CompoundTag display = tag.getCompound("display");
                            ListTag lore = new ListTag();
                            for (JsonElement line : value.getAsJsonArray()) lore.add(StringTag.valueOf(serializedComponent(line)));
                            display.put("Lore", lore);
                            tag.put("display", display);
                        }
                        case "enchantments", "stored_enchantments" -> applyEnchantments(tag, key, value);
                        case "potion_contents" -> applyPotion(tag, value);
                        case "damage" -> tag.putInt("Damage", nonnegative(value, Integer.MAX_VALUE));
                        case "repair_cost" -> tag.putInt("RepairCost", nonnegative(value, Integer.MAX_VALUE));
                        case "custom_model_data" -> tag.putInt("CustomModelData", nonnegative(value, Integer.MAX_VALUE));
                        case "unbreakable" -> {
                            tag.putBoolean("Unbreakable", true);
                            if (value.isJsonObject() && !booleanValue(value.getAsJsonObject(), "show_in_tooltip", true))
                                tag.putInt("HideFlags", tag.getInt("HideFlags") | 4);
                        }
                        default -> throw new IllegalArgumentException("Unsupported Forge 1.20.1 component: " + entry.getKey());
                    }
                }
            } else if (custom) {
                tag.merge(convertNbt(JsonParser.parseString(customDataJson)));
            }
            stack.setTag(tag.isEmpty() ? null : tag);
            return true;
        } catch (Exception invalid) {
            LOGGER.warn("Invalid TRS item data for {}: {}", BuiltInRegistries.ITEM.getKey(stack.getItem()), invalid.getMessage());
            return false;
        }
    }

    private static CompoundTag convertNbt(JsonElement value) throws Exception {
        JsonObject object = value.getAsJsonObject();
        if (object.size() == 1 && object.has("__trs_snbt"))
            return TagParser.parseTag(object.get("__trs_snbt").getAsString());
        return TagParser.parseTag(object.toString());
    }

    private static String serializedComponent(JsonElement value) {
        String raw = value.toString();
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            String text = value.getAsString();
            if (text.startsWith("{") || text.startsWith("[") || text.startsWith("\"")) raw = text;
        }
        Component component = Component.Serializer.fromJson(raw);
        if (component == null) throw new IllegalArgumentException("Invalid text component");
        return Component.Serializer.toJson(component);
    }

    private static void applyEnchantments(CompoundTag tag, String key, JsonElement value) {
        JsonObject object = value.getAsJsonObject();
        JsonObject levels = object.has("levels") ? object.getAsJsonObject("levels") : object;
        ListTag enchantments = new ListTag();
        for (Map.Entry<String, JsonElement> level : levels.entrySet()) {
            ResourceLocation id = new ResourceLocation(level.getKey());
            if (!BuiltInRegistries.ENCHANTMENT.containsKey(id))
                throw new IllegalArgumentException("Unavailable enchantment " + id);
            int amount = nonnegative(level.getValue(), 255);
            if (amount == 0) continue;
            CompoundTag enchantment = new CompoundTag();
            enchantment.putString("id", id.toString());
            enchantment.putShort("lvl", (short) amount);
            enchantments.add(enchantment);
        }
        boolean stored = key.equals("stored_enchantments");
        tag.put(stored ? "StoredEnchantments" : "Enchantments", enchantments);
        if (!booleanValue(object, "show_in_tooltip", true))
            tag.putInt("HideFlags", tag.getInt("HideFlags") | (stored ? 32 : 1));
    }

    private static void applyPotion(CompoundTag tag, JsonElement value) {
        JsonObject object = value.getAsJsonObject();
        for (String key : object.keySet())
            if (!key.equals("potion") && !key.equals("custom_color") && !key.equals("custom_effects"))
                throw new IllegalArgumentException("Unsupported potion_contents field: " + key);
        if (object.has("potion")) {
            ResourceLocation id = new ResourceLocation(object.get("potion").getAsString());
            if (!BuiltInRegistries.POTION.containsKey(id))
                throw new IllegalArgumentException("Unavailable potion " + id);
            tag.putString("Potion", id.toString());
        }
        if (object.has("custom_color")) tag.putInt("CustomPotionColor", nonnegative(object.get("custom_color"), 0xFFFFFF));
        if (object.has("custom_effects")) {
            ListTag effects = new ListTag();
            for (JsonElement element : object.getAsJsonArray("custom_effects")) {
                JsonObject effectData = element.getAsJsonObject();
                for (String key : effectData.keySet())
                    if (!key.equals("id") && !key.equals("amplifier") && !key.equals("duration")
                            && !key.equals("ambient") && !key.equals("show_particles") && !key.equals("show_icon"))
                        throw new IllegalArgumentException("Unsupported potion effect field: " + key);
                ResourceLocation id = new ResourceLocation(effectData.get("id").getAsString());
                if (!BuiltInRegistries.MOB_EFFECT.containsKey(id))
                    throw new IllegalArgumentException("Unavailable effect " + id);
                MobEffect effect = BuiltInRegistries.MOB_EFFECT.get(id);
                int duration = effectData.has("duration") ? nonnegative(effectData.get("duration"), Integer.MAX_VALUE) : 0;
                int amplifier = effectData.has("amplifier") ? nonnegative(effectData.get("amplifier"), 127) : 0;
                boolean particles = booleanValue(effectData, "show_particles", true);
                boolean icon = booleanValue(effectData, "show_icon", particles);
                effects.add(new MobEffectInstance(effect, duration, amplifier, booleanValue(effectData, "ambient", false),
                        particles, icon).save(new CompoundTag()));
            }
            tag.put("CustomPotionEffects", effects);
        }
    }

    private static boolean booleanValue(JsonObject value, String key, boolean fallback) {
        return value.has(key) ? value.get(key).getAsBoolean() : fallback;
    }

    private static int nonnegative(JsonElement value, int max) {
        int result = value.getAsBigDecimal().intValueExact();
        if (result < 0 || result > max) throw new IllegalArgumentException("Integer outside permitted range: " + result);
        return result;
    }
}
