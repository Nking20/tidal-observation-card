package com.trs.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * Loads and validates the tidal pools configuration from {@code tidal_pools.json5}.
 * Legacy {@code .json} files remain readable.
 */
public final class TidalPoolsConfig {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final class ItemSelector {
        final ResourceLocation itemId;
        final ResourceLocation tagId;
        final String componentsJson;

        ItemSelector(ResourceLocation itemId, ResourceLocation tagId, String componentsJson) {
            this.itemId = itemId;
            this.tagId = tagId;
            this.componentsJson = componentsJson;
        }

        ItemStack resolve(Random random) {
            if (itemId != null) {
                return createPrototypeStack(itemId, componentsJson);
            }
            TagKey<Item> key = TagKey.create(Registries.ITEM, tagId);
            Optional<? extends Iterable<Holder<Item>>> optional = BuiltInRegistries.ITEM.getTag(key).map(named -> named);
            if (optional.isEmpty()) {
                return ItemStack.EMPTY;
            }
            List<Item> candidates = new ArrayList<>();
            for (Holder<Item> holder : optional.get()) {
                Item item = holder.value();
                if (item != null && item != Items.AIR) {
                    candidates.add(item);
                }
            }
            if (candidates.isEmpty()) {
                return ItemStack.EMPTY;
            }
            Item item = candidates.get(random.nextInt(candidates.size()));
            ItemStack stack = new ItemStack(item);
            applyComponents(stack, componentsJson);
            return stack;
        }

        String describe() {
            return itemId != null ? itemId.toString() : "#" + tagId;
        }
    }

    /** Holds a reward entry for observation. */
    public static class RewardEntry {
        final ItemSelector selector;
        public final int weight;
        public final int countMin;
        public final int countMax;
        public final int priceMin;
        public final int priceMax;

        private RewardEntry(ItemSelector selector, int weight, int countMin, int countMax, int priceMin, int priceMax) {
            this.selector = selector;
            this.weight = weight;
            this.countMin = countMin;
            this.countMax = countMax;
            this.priceMin = priceMin;
            this.priceMax = priceMax;
        }
    }

    /** Holds a compensation entry when a card is abandoned. */
    public static class CompensationEntry {
        final ItemSelector selector;
        public final int weight;
        public final int countMin;
        public final int countMax;

        private CompensationEntry(ItemSelector selector, int weight, int countMin, int countMax) {
            this.selector = selector;
            this.weight = weight;
            this.countMin = countMin;
            this.countMax = countMax;
        }
    }

    private static final Map<Integer, List<RewardEntry>> rewardPools = new HashMap<>();
    private static final Map<Integer, List<CompensationEntry>> abandonPools = new HashMap<>();
    private static boolean loaded = false;

    public static void load(Path configFile) {
        if (loaded) return;
        try {
            if (configFile.getParent() != null) {
                Files.createDirectories(configFile.getParent());
            }
            if (!Files.exists(configFile)) {
                Files.writeString(configFile, defaultConfigText(), StandardCharsets.UTF_8);
            }
            JsonObject root = ConfigJson5.parse(configFile).getAsJsonObject();
            for (int level = 1; level <= 5; level++) {
                String poolKey = "pool" + level;
                if (!root.has(poolKey) || !root.get(poolKey).isJsonArray()) {
                    throw new IllegalStateException("Missing or non-array " + poolKey);
                }
                JsonArray poolArray = root.getAsJsonArray(poolKey);
                if (poolArray.isEmpty()) {
                    throw new IllegalStateException(poolKey + " cannot be empty");
                }
                List<RewardEntry> rewards = new ArrayList<>();
                int entryIndex = 0;
                for (JsonElement el : poolArray) {
                    if (!el.isJsonObject()) {
                        throw new IllegalStateException(poolKey + " entry " + entryIndex + " is not an object");
                    }
                    JsonObject obj = el.getAsJsonObject();
                    ItemSelector selector = parseSelector(obj, poolKey, entryIndex);
                    int weight = requirePositiveInt(obj, "weight", poolKey, entryIndex);
                    int countMin = requireInt(obj, "count_min", poolKey, entryIndex);
                    int countMax = requireInt(obj, "count_max", poolKey, entryIndex);
                    if (countMin <= 0 || countMax <= 0 || countMin > countMax) {
                        throw new IllegalStateException(poolKey + " entry " + entryIndex + " has invalid count range");
                    }
                    int priceMin = requireInt(obj, "price_min", poolKey, entryIndex);
                    int priceMax = requireInt(obj, "price_max", poolKey, entryIndex);
                    if (priceMin <= 0 || priceMax <= 0 || priceMin > priceMax) {
                        throw new IllegalStateException(poolKey + " entry " + entryIndex + " has invalid price range");
                    }
                    rewards.add(new RewardEntry(selector, weight, countMin, countMax, priceMin, priceMax));
                    entryIndex++;
                }
                rewardPools.put(level, rewards);

                String abandonKey = "abandon" + level;
                if (!root.has(abandonKey) || !root.get(abandonKey).isJsonArray()) {
                    throw new IllegalStateException("Missing or non-array " + abandonKey);
                }
                JsonArray abandonArray = root.getAsJsonArray(abandonKey);
                List<CompensationEntry> compensations = new ArrayList<>();
                entryIndex = 0;
                for (JsonElement el : abandonArray) {
                    if (!el.isJsonObject()) {
                        throw new IllegalStateException(abandonKey + " entry " + entryIndex + " is not an object");
                    }
                    JsonObject obj = el.getAsJsonObject();
                    ItemSelector selector = parseSelector(obj, abandonKey, entryIndex);
                    int weight = requirePositiveInt(obj, "weight", abandonKey, entryIndex);
                    int countMin = requireInt(obj, "count_min", abandonKey, entryIndex);
                    int countMax = requireInt(obj, "count_max", abandonKey, entryIndex);
                    if (countMin <= 0 || countMax <= 0 || countMin > countMax) {
                        throw new IllegalStateException(abandonKey + " entry " + entryIndex + " has invalid count range");
                    }
                    compensations.add(new CompensationEntry(selector, weight, countMin, countMax));
                    entryIndex++;
                }
                abandonPools.put(level, compensations);
            }
            loaded = true;
            LOGGER.info("Loaded {}: reward and abandon pools for 5 levels", configFile.getFileName());
        } catch (IOException e) {
            throw new RuntimeException("Failed to read " + configFile.getFileName(), e);
        }
    }

    private static ItemSelector parseSelector(JsonObject obj, String key, int entryIndex) {
        if (!obj.has("item") || !obj.get("item").isJsonObject()) {
            throw new IllegalStateException(key + " entry " + entryIndex + " missing item");
        }
        JsonObject itemObj = obj.getAsJsonObject("item");
        boolean hasId = itemObj.has("id");
        boolean hasTag = itemObj.has("tag");
        if (hasId == hasTag) {
            throw new IllegalStateException(key + " entry " + entryIndex + " item must contain exactly one of item.id or item.tag");
        }
        ResourceLocation itemId = null;
        ResourceLocation tagId = null;
        if (hasId) {
            String id = itemObj.get("id").getAsString();
            itemId = ResourceLocation.tryParse(id);
            if (itemId == null) {
                throw new IllegalStateException(key + " entry " + entryIndex + " has invalid item id " + id);
            }
        }
        if (hasTag) {
            String tag = itemObj.get("tag").getAsString();
            tagId = ResourceLocation.tryParse(tag);
            if (tagId == null) {
                throw new IllegalStateException(key + " entry " + entryIndex + " has invalid item tag " + tag);
            }
        }
        String componentsJson = null;
        if (itemObj.has("components")) {
            if (!itemObj.get("components").isJsonObject()) {
                throw new IllegalStateException(key + " entry " + entryIndex + " item.components must be an object");
            }
            componentsJson = itemObj.get("components").toString();
        }
        return new ItemSelector(itemId, tagId, componentsJson);
    }

    private static int requireInt(JsonObject obj, String field, String key, int entryIndex) {
        if (!obj.has(field)) {
            throw new IllegalStateException(key + " entry " + entryIndex + " missing " + field);
        }
        return obj.get(field).getAsInt();
    }

    private static int requirePositiveInt(JsonObject obj, String field, String key, int entryIndex) {
        int value = requireInt(obj, field, key, entryIndex);
        if (value <= 0) {
            throw new IllegalStateException(key + " entry " + entryIndex + " has non-positive " + field);
        }
        return value;
    }

    private static void ensureLoaded() {
        if (!loaded) {
            throw new IllegalStateException("TidalPoolsConfig not loaded");
        }
    }

    private static ItemStack createPrototypeStack(ResourceLocation itemId, String componentsJson) {
        Item item = BuiltInRegistries.ITEM.get(itemId);
        if (item == null || item == Items.AIR) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(item);
        applyComponents(stack, componentsJson);
        return stack;
    }

    private static void applyComponents(ItemStack stack, String componentsJson) {
        if (componentsJson != null && !componentsJson.isEmpty()) {
            CompoundTag tag = new CompoundTag();
            tag.putString("components", componentsJson);
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        }
    }

    public static RewardResult rollReward(int level, Random random) {
        ensureLoaded();
        List<RewardEntry> list = rewardPools.get(level);
        if (list == null || list.isEmpty()) {
            throw new IllegalArgumentException("No reward pool for level " + level);
        }
        List<RewardEntry> validEntries = new ArrayList<>();
        for (RewardEntry entry : list) {
            if (!entry.selector.resolve(random).isEmpty()) {
                validEntries.add(entry);
            }
        }
        if (validEntries.isEmpty()) {
            throw new IllegalStateException("No valid reward entries currently resolvable for level " + level);
        }
        int totalWeight = validEntries.stream().mapToInt(e -> e.weight).sum();
        int pick = random.nextInt(totalWeight);
        RewardEntry chosen = null;
        int cumulative = 0;
        for (RewardEntry entry : validEntries) {
            cumulative += entry.weight;
            if (pick < cumulative) {
                chosen = entry;
                break;
            }
        }
        if (chosen == null) {
            chosen = validEntries.get(validEntries.size() - 1);
        }
        ItemStack prototype = chosen.selector.resolve(random);
        if (prototype.isEmpty()) {
            throw new IllegalStateException("Chosen reward item could not be resolved at runtime: " + chosen.selector.describe());
        }
        int count = chosen.countMin + random.nextInt(chosen.countMax - chosen.countMin + 1);
        int price = chosen.priceMin + random.nextInt(chosen.priceMax - chosen.priceMin + 1);
        return new RewardResult(prototype, count, price);
    }

    public static ItemStack rollAbandon(int level, Random random) {
        ensureLoaded();
        List<CompensationEntry> list = abandonPools.get(level);
        if (list == null || list.isEmpty()) {
            return ItemStack.EMPTY;
        }
        List<CompensationEntry> validEntries = new ArrayList<>();
        for (CompensationEntry entry : list) {
            if (!entry.selector.resolve(random).isEmpty()) {
                validEntries.add(entry);
            }
        }
        if (validEntries.isEmpty()) {
            return ItemStack.EMPTY;
        }
        int totalWeight = validEntries.stream().mapToInt(e -> e.weight).sum();
        int pick = random.nextInt(totalWeight);
        CompensationEntry chosen = null;
        int cumulative = 0;
        for (CompensationEntry entry : validEntries) {
            cumulative += entry.weight;
            if (pick < cumulative) {
                chosen = entry;
                break;
            }
        }
        if (chosen == null) {
            chosen = validEntries.get(validEntries.size() - 1);
        }
        ItemStack stack = chosen.selector.resolve(random);
        if (stack.isEmpty()) {
            LOGGER.warn("Chosen abandon item could not be resolved at runtime: {}", chosen.selector.describe());
            return ItemStack.EMPTY;
        }
        int count = chosen.countMin + random.nextInt(chosen.countMax - chosen.countMin + 1);
        stack.setCount(count);
        return stack;
    }

    private static String defaultConfigText() {
        return """
                {
                  // 每个等级都有独立奖励池。
                  // 1 档偏稳，越往上波动越大；1~3 档按绿宝石价值做平衡，4~5 档按钻石价值做平衡。
                  "pool1": [
                    { "item": { "id": "minecraft:iron_ingot" }, "weight": 12, "count_min": 3, "count_max": 5, "price_min": 1, "price_max": 2 },
                    { "item": { "id": "minecraft:coal" }, "weight": 10, "count_min": 16, "count_max": 24, "price_min": 1, "price_max": 2 },
                    { "item": { "id": "minecraft:redstone" }, "weight": 10, "count_min": 12, "count_max": 20, "price_min": 1, "price_max": 2 },
                    { "item": { "id": "minecraft:lapis_lazuli" }, "weight": 10, "count_min": 10, "count_max": 16, "price_min": 1, "price_max": 2 },
                    { "item": { "id": "minecraft:string" }, "weight": 10, "count_min": 8, "count_max": 12, "price_min": 1, "price_max": 2 },
                    { "item": { "id": "minecraft:leather" }, "weight": 9, "count_min": 5, "count_max": 8, "price_min": 1, "price_max": 2 },
                    { "item": { "id": "minecraft:amethyst_shard" }, "weight": 8, "count_min": 6, "count_max": 10, "price_min": 1, "price_max": 2 },
                    { "item": { "id": "minecraft:prismarine_shard" }, "weight": 7, "count_min": 6, "count_max": 10, "price_min": 1, "price_max": 2 },
                    { "item": { "id": "minecraft:gold_ingot" }, "weight": 4, "count_min": 1, "count_max": 2, "price_min": 2, "price_max": 2 },
                    { "item": { "id": "minecraft:ender_pearl" }, "weight": 2, "count_min": 1, "count_max": 1, "price_min": 2, "price_max": 2 },
                  ],
                  "pool2": [
                    { "item": { "id": "minecraft:gold_ingot" }, "weight": 12, "count_min": 3, "count_max": 6, "price_min": 2, "price_max": 4 },
                    { "item": { "id": "minecraft:iron_ingot" }, "weight": 10, "count_min": 8, "count_max": 12, "price_min": 2, "price_max": 4 },
                    { "item": { "id": "minecraft:redstone" }, "weight": 10, "count_min": 20, "count_max": 32, "price_min": 2, "price_max": 4 },
                    { "item": { "id": "minecraft:lapis_lazuli" }, "weight": 10, "count_min": 18, "count_max": 28, "price_min": 2, "price_max": 4 },
                    { "item": { "id": "minecraft:amethyst_shard" }, "weight": 9, "count_min": 12, "count_max": 18, "price_min": 2, "price_max": 5 },
                    { "item": { "id": "minecraft:prismarine_shard" }, "weight": 8, "count_min": 14, "count_max": 20, "price_min": 2, "price_max": 5 },
                    { "item": { "id": "minecraft:ender_pearl" }, "weight": 7, "count_min": 2, "count_max": 3, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:blaze_rod" }, "weight": 6, "count_min": 2, "count_max": 4, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:obsidian" }, "weight": 6, "count_min": 4, "count_max": 8, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:diamond" }, "weight": 2, "count_min": 1, "count_max": 2, "price_min": 4, "price_max": 5 },
                  ],
                  "pool3": [
                    { "item": { "id": "minecraft:diamond" }, "weight": 10, "count_min": 1, "count_max": 2, "price_min": 4, "price_max": 8 },
                    { "item": { "id": "minecraft:ender_pearl" }, "weight": 10, "count_min": 4, "count_max": 7, "price_min": 4, "price_max": 8 },
                    { "item": { "id": "minecraft:obsidian" }, "weight": 9, "count_min": 12, "count_max": 20, "price_min": 4, "price_max": 8 },
                    { "item": { "id": "minecraft:blaze_rod" }, "weight": 8, "count_min": 4, "count_max": 6, "price_min": 4, "price_max": 8 },
                    { "item": { "id": "minecraft:quartz" }, "weight": 8, "count_min": 24, "count_max": 40, "price_min": 4, "price_max": 8 },
                    { "item": { "id": "minecraft:crying_obsidian" }, "weight": 7, "count_min": 4, "count_max": 7, "price_min": 5, "price_max": 9 },
                    { "item": { "id": "minecraft:golden_carrot" }, "weight": 7, "count_min": 8, "count_max": 14, "price_min": 4, "price_max": 7 },
                    { "item": { "id": "minecraft:shulker_shell" }, "weight": 3, "count_min": 1, "count_max": 1, "price_min": 6, "price_max": 9 },
                    { "item": { "id": "minecraft:diamond" }, "weight": 2, "count_min": 3, "count_max": 4, "price_min": 6, "price_max": 10 },
                    { "item": { "id": "minecraft:golden_apple" }, "weight": 2, "count_min": 1, "count_max": 1, "price_min": 7, "price_max": 10 },
                  ],
                  "pool4": [
                    { "item": { "id": "minecraft:diamond" }, "weight": 10, "count_min": 2, "count_max": 4, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:shulker_shell" }, "weight": 9, "count_min": 1, "count_max": 2, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:blaze_rod" }, "weight": 8, "count_min": 8, "count_max": 12, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:ender_pearl" }, "weight": 8, "count_min": 8, "count_max": 12, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:golden_apple" }, "weight": 8, "count_min": 2, "count_max": 3, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:crying_obsidian" }, "weight": 7, "count_min": 8, "count_max": 14, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:prismarine_crystals" }, "weight": 7, "count_min": 16, "count_max": 24, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:dragon_breath" }, "weight": 6, "count_min": 2, "count_max": 4, "price_min": 4, "price_max": 6 },
                    { "item": { "id": "minecraft:netherite_scrap" }, "weight": 2, "count_min": 1, "count_max": 1, "price_min": 5, "price_max": 7 },
                    { "item": { "id": "minecraft:enchanted_golden_apple" }, "weight": 1, "count_min": 1, "count_max": 1, "price_min": 7, "price_max": 8 },
                  ],
                  "pool5": [
                    { "item": { "id": "minecraft:netherite_scrap" }, "weight": 10, "count_min": 1, "count_max": 2, "price_min": 5, "price_max": 8 },
                    { "item": { "id": "minecraft:diamond" }, "weight": 9, "count_min": 5, "count_max": 9, "price_min": 5, "price_max": 8 },
                    { "item": { "id": "minecraft:shulker_shell" }, "weight": 8, "count_min": 2, "count_max": 4, "price_min": 5, "price_max": 8 },
                    { "item": { "id": "minecraft:golden_apple" }, "weight": 8, "count_min": 4, "count_max": 6, "price_min": 5, "price_max": 8 },
                    { "item": { "id": "minecraft:dragon_breath" }, "weight": 8, "count_min": 4, "count_max": 8, "price_min": 5, "price_max": 8 },
                    { "item": { "id": "minecraft:blaze_rod" }, "weight": 7, "count_min": 12, "count_max": 18, "price_min": 5, "price_max": 8 },
                    { "item": { "id": "minecraft:ender_pearl" }, "weight": 7, "count_min": 12, "count_max": 18, "price_min": 5, "price_max": 8 },
                    { "item": { "id": "minecraft:crying_obsidian" }, "weight": 6, "count_min": 14, "count_max": 22, "price_min": 6, "price_max": 9 },
                    { "item": { "id": "minecraft:wither_skeleton_skull" }, "weight": 2, "count_min": 1, "count_max": 1, "price_min": 8, "price_max": 10 },
                    { "item": { "id": "minecraft:enchanted_golden_apple" }, "weight": 1, "count_min": 1, "count_max": 1, "price_min": 10, "price_max": 12 },
                  ],

                  // 放弃补偿只提供轻微止损，不允许稳定刷补偿收益
                  "abandon1": [
                    { "item": { "id": "minecraft:amethyst_shard" }, "weight": 1, "count_min": 1, "count_max": 3 },
                  ],
                  "abandon2": [
                    { "item": { "id": "minecraft:amethyst_shard" }, "weight": 1, "count_min": 2, "count_max": 4 },
                  ],
                  "abandon3": [
                    { "item": { "id": "minecraft:prismarine_shard" }, "weight": 1, "count_min": 3, "count_max": 6 },
                  ],
                  "abandon4": [
                    { "item": { "id": "minecraft:gold_nugget" }, "weight": 1, "count_min": 6, "count_max": 10 },
                  ],
                  "abandon5": [
                    { "item": { "id": "minecraft:gold_nugget" }, "weight": 1, "count_min": 9, "count_max": 15 },
                  ],
                }
                """;
    }

    /** Holds the result of a reward roll. */
    public static class RewardResult {
        public final ItemStack stack;
        public final int count;
        public final int price;

        public RewardResult(ItemStack prototype, int count, int price) {
            this.stack = prototype.copy();
            this.count = count;
            this.price = price;
            this.stack.setCount(count);
        }
    }
}
