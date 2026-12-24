package com.trs.config;

import com.trs.api.currency.TidalCurrencyApi;
import com.trs.currency.CurrencyRef;
import com.trs.reward.RewardTypes;
import com.trs.reward.WeightedTable;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;

import java.io.InputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.WeakHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/**
 * Loads and validates the tidal pools configuration from tidal_pools.json or tidal_pools.json5.
 * Legacy {@code .json} files remain readable.
 */
public final class TidalPoolsConfig {

    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int MAX_WEIGHT = 100_000;
    public static final int MAX_COUNT = 64_000;
    public static final int MAX_PRICE = 1_000_000;

    private static final class ItemSelector {
        final ResourceLocation itemId;
        final ResourceLocation tagId;
        final String componentsJson;
        final String customDataJson;
        private long cachedEpoch = -1L;
        private List<Item> candidates;
        private final Map<HolderLookup.Provider, List<Item>> validCandidates = new WeakHashMap<>();
        private final Map<HolderLookup.Provider, Map<Item, ItemStack>> prototypes = new WeakHashMap<>();
        private final Map<Item, ItemStack> plainPrototypes = new HashMap<>();

        ItemSelector(ResourceLocation itemId, ResourceLocation tagId, String componentsJson, String customDataJson) {
            this.itemId = itemId;
            this.tagId = tagId;
            this.componentsJson = componentsJson;
            this.customDataJson = customDataJson;
        }

        ItemStack resolve(Random random) {
            return resolve(random, null);
        }

        private void refreshCache() {
            if (cachedEpoch != cacheEpoch) {
                candidates = null;
                validCandidates.clear();
                prototypes.clear();
                plainPrototypes.clear();
                cachedEpoch = cacheEpoch;
            }
        }

        private List<Item> candidates() {
            refreshCache();
            if (candidates == null) {
                List<Item> found = new ArrayList<>();
                if (itemId != null) {
                    Item item = BuiltInRegistries.ITEM.get(itemId);
                    if (item != null && item != Items.AIR) found.add(item);
                } else {
                    BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, tagId)).ifPresent(tag -> {
                        for (Holder<Item> holder : tag) {
                            if (holder.value() != Items.AIR) found.add(holder.value());
                        }
                    });
                }
                candidates = List.copyOf(found);
            }
            return candidates;
        }

        private List<Item> candidates(HolderLookup.Provider registries) {
            List<Item> items = candidates();
            if (registries == null) return items;
            return validCandidates.computeIfAbsent(registries, key ->
                    items.stream().filter(item -> !prototype(item, key).isEmpty()).toList());
        }

        synchronized boolean canResolve(HolderLookup.Provider registries) { return !candidates(registries).isEmpty(); }

        synchronized List<ItemStack> previewStacks(HolderLookup.Provider registries) {
            return candidates(registries).stream().map(item -> prototype(item, registries).copy()).toList();
        }

        synchronized ItemStack resolve(Random random, HolderLookup.Provider registries) {
            List<Item> choices = candidates(registries);
            if (choices.isEmpty()) return ItemStack.EMPTY;
            Item item = choices.get(itemId == null ? random.nextInt(choices.size()) : 0);
            return prototype(item, registries).copy();
        }

        private ItemStack prototype(Item item, HolderLookup.Provider registries) {
            Map<Item, ItemStack> cache = registries == null ? plainPrototypes
                    : prototypes.computeIfAbsent(registries, ignored -> new HashMap<>());
            return cache.computeIfAbsent(item, selected -> {
                ItemStack prototype = new ItemStack(selected);
                return applyComponents(prototype, componentsJson, customDataJson, registries) ? prototype : ItemStack.EMPTY;
            });
        }

        String describe() {
            return itemId != null ? itemId.toString() : "#" + tagId;
        }
    }

    /** Holds a reward entry for observation. */
    public static class RewardEntry {
        public final String rewardType;
        final ItemSelector selector;
        public final String target;
        public final int amplifier;
        public final int value;
        public final int weight;
        public final int countMin;
        public final int countMax;
        public final int priceMin;
        public final int priceMax;

        private RewardEntry(String rewardType, ItemSelector selector, String target, int amplifier, int value,
                            int weight, int countMin, int countMax, int priceMin, int priceMax) {
            this.rewardType = rewardType;
            this.selector = selector;
            this.target = target == null ? "" : target;
            this.amplifier = amplifier;
            this.value = value;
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

    private static volatile Map<Integer, List<RewardEntry>> rewardPools = Map.of();
    private static volatile Map<Integer, List<CompensationEntry>> abandonPools = Map.of();
    private static volatile Map<Integer, List<RewardEntry>> syncedRewardPools = Map.of();
    private static volatile Map<Integer, List<CompensationEntry>> syncedAbandonPools = Map.of();
    private static String configuredRawText = "";
    private static volatile long cacheEpoch;
    private static final Map<List<RewardEntry>, Map<HolderLookup.Provider, CompiledRewards>> COMPILED_REWARDS = new IdentityHashMap<>();
    private static final Map<List<CompensationEntry>, Map<HolderLookup.Provider, WeightedTable<CompensationEntry>>> COMPILED_ABANDON = new IdentityHashMap<>();

    public static synchronized void invalidateCaches() {
        cacheEpoch++;
        COMPILED_REWARDS.clear();
        COMPILED_ABANDON.clear();
    }

    private record CompiledRewards(WeightedTable<RewardEntry> stable, List<RewardEntry> currencies) {}

    public static long previewRevision() {
        return cacheEpoch;
    }

    /** Non-random preview. Item tags retain every configured alternative. */
    public static List<RewardPreview> getRewardPreviews(int level, HolderLookup.Provider registries) {
        return activeRewardPools().getOrDefault(level, List.of()).stream()
                .filter(entry -> isRewardResolvable(entry, registries))
                .map(entry -> {
                    boolean item = RewardTypes.ITEM.equals(entry.rewardType);
                    List<ItemStack> items = item ? entry.selector.previewStacks(registries) : List.of();
                    ItemStack icon = item ? ItemStack.EMPTY : resolveRewardStack(entry, null, registries, entry.countMin);
                    return new RewardPreview(items, icon, entry.rewardType, entry.countMin, entry.countMax,
                            entry.priceMin, entry.priceMax);
                })
                .toList();
    }

    public record RewardPreview(List<ItemStack> items, ItemStack icon, String type,
                                int countMin, int countMax, int priceMin, int priceMax) {}

    private static synchronized CompiledRewards compileRewards(List<RewardEntry> entries, HolderLookup.Provider registries) {
        return COMPILED_REWARDS.computeIfAbsent(entries, ignored -> new WeakHashMap<>()).computeIfAbsent(registries, ignored -> {
            List<RewardEntry> stable = new ArrayList<>();
            List<RewardEntry> currencies = new ArrayList<>();
            for (RewardEntry entry : entries) {
                if (RewardTypes.CURRENCY.equals(entry.rewardType)) currencies.add(entry);
                else if (isRewardResolvable(entry, registries)) stable.add(entry);
            }
            return new CompiledRewards(new WeightedTable<>(stable, entry -> entry.weight), List.copyOf(currencies));
        });
    }

    private static WeightedTable<RewardEntry> availableRewards(List<RewardEntry> entries, HolderLookup.Provider registries) {
        CompiledRewards compiled = compileRewards(entries, registries);
        if (compiled.currencies().isEmpty()) return compiled.stable();
        List<RewardEntry> available = new ArrayList<>(compiled.stable().entries());
        for (RewardEntry entry : compiled.currencies()) {
            if (isRewardResolvable(entry, registries)) available.add(entry);
        }
        return available.size() == compiled.stable().entries().size() ? compiled.stable()
                : new WeightedTable<>(available, entry -> entry.weight);
    }

    private static synchronized WeightedTable<CompensationEntry> availableAbandon(List<CompensationEntry> entries, HolderLookup.Provider registries) {
        return COMPILED_ABANDON.computeIfAbsent(entries, ignored -> new WeakHashMap<>()).computeIfAbsent(registries, ignored -> new WeightedTable<>(
                entries.stream().filter(entry -> entry.selector.canResolve(registries)).toList(), entry -> entry.weight));
    }
    private static boolean loaded = false;

    public static void load(Path configFile) {
        if (loaded) return;
        try {
            prepareReload(configFile).run();
        } catch (RuntimeException invalid) {
            LOGGER.error("Invalid TRS configuration {}; using defaults", configFile, invalid);
            String raw = ConfigJson5.formatDefault(configFile, defaultConfigText());
            install(configFile, raw, parseRaw(raw));
        }
    }

    public static void reload(Path configFile) {
        prepareReload(configFile).run();

    }

    public static void clearSynced() {
        syncedRewardPools = Map.of();
        syncedAbandonPools = Map.of();
        invalidateCaches();
    }


    public record EditableRewardEntry(int index, String rewardType, String selectorType, String selectorValue, int rewardValue,
                                      int weight, int countMin,
                                      int countMax, int priceMin, int priceMax, boolean advanced, String componentsJson,
                                      String customDataJson) {
    }

    public static List<EditableRewardEntry> getEditableRewardPool(int level) {
        ensureLoaded();
        List<RewardEntry> entries = activeRewardPools().get(level);
        if (entries == null) {
            return List.of();
        }
        List<EditableRewardEntry> editable = new ArrayList<>(entries.size());
        for (int i = 0; i < entries.size(); i++) {
            RewardEntry entry = entries.get(i);
            ItemSelector selector = entry.selector;
            boolean advanced = selector != null && (selector.componentsJson != null || selector.customDataJson != null);
            editable.add(new EditableRewardEntry(
                    i,
                    entry.rewardType,
                    selector == null ? "id" : (selector.itemId != null ? "id" : "tag"),
                    selector == null ? entry.target : (selector.itemId != null ? selector.itemId.toString() : selector.tagId.toString()),
                    entry.rewardType.equals(RewardTypes.EFFECT) ? entry.amplifier + 1 : entry.value,
                    entry.weight,
                    entry.countMin,
                    entry.countMax,
                    entry.priceMin,
                    entry.priceMax,
                    advanced,
                    selector == null || selector.componentsJson == null ? "" : selector.componentsJson,
                    selector == null || selector.customDataJson == null ? "" : selector.customDataJson
            ));
        }
        return editable;
    }

    public static void replaceRewardEntry(Path configFile, int level, int index, EditableRewardEntry entry) throws IOException {
        mutateRewardPool(configFile, level, array -> {
            requireValidIndex(array, index, false);
            JsonObject replacement = toRewardJson(entry);
            JsonElement originalElement = array.get(index);
            if (originalElement.isJsonObject()) {
                preserveAdvancedItemData(originalElement.getAsJsonObject(), replacement);
            }
            array.set(index, replacement);
        });
    }

    public static void addRewardEntry(Path configFile, int level, EditableRewardEntry entry) throws IOException {
        mutateRewardPool(configFile, level, array -> array.add(toRewardJson(entry)));
    }

    public static void copyRewardEntry(Path configFile, int level, int index) throws IOException {
        mutateRewardPool(configFile, level, array -> {
            requireValidIndex(array, index, false);
            array.add(array.get(index).deepCopy());
        });
    }

    public static void deleteRewardEntry(Path configFile, int level, int index) throws IOException {
        mutateRewardPool(configFile, level, array -> {
            requireValidIndex(array, index, false);
            if (array.size() <= 1) {
                throw new IllegalStateException("pool" + level + " cannot be empty");
            }
            array.remove(index);
        });
    }

    public static void replaceRewardPool(Path configFile, int level, List<EditableRewardEntry> entries, HolderLookup.Provider registries) throws IOException {
        if (entries == null || entries.isEmpty()) {
            throw new IllegalArgumentException("pool" + level + " cannot be empty");
        }
        mutateRewardPool(configFile, level, registries, original -> {
            JsonArray replacement = new JsonArray();
            for (EditableRewardEntry entry : entries) {
                JsonObject replacementEntry = toRewardJson(entry);
                if (entry.index() >= 0 && entry.index() < original.size() && original.get(entry.index()).isJsonObject()) {
                    JsonObject originalEntry = original.get(entry.index()).getAsJsonObject();
                    if (hasSameSelector(originalEntry, replacementEntry)) {
                        preserveAdvancedItemData(originalEntry, replacementEntry);
                    }
                }
                replacement.add(replacementEntry);
            }
            while (!original.isEmpty()) {
                original.remove(original.size() - 1);
            }
            replacement.forEach(original::add);
        });
    }

    private interface RewardPoolMutation {
        void mutate(JsonArray array);
    }

    private static void mutateRewardPool(Path configFile, int level, RewardPoolMutation mutation) throws IOException {
        mutateRewardPool(configFile, level, null, mutation);
    }

    private static void mutateRewardPool(Path configFile, int level, HolderLookup.Provider registries,
                                         RewardPoolMutation mutation) throws IOException {
        if (level < 1 || level > 5) {
            throw new IllegalArgumentException("level must be 1-5");
        }
        String raw = readOrCreateConfig(configFile);
        JsonElement parsedElement = JsonParser.parseString(ConfigJson5.toStrictJson(raw));
        if (!parsedElement.isJsonObject()) {
            throw new IllegalStateException("tidal_pools config root must be a JSON object");
        }
        JsonObject root = parsedElement.getAsJsonObject();
        String poolKey = "pool" + level;
        if (!root.has(poolKey) || !root.get(poolKey).isJsonArray()) {
            throw new IllegalStateException("Missing or non-array " + poolKey);
        }
        JsonArray array = root.getAsJsonArray(poolKey);
        mutation.mutate(array);
        String updated = ConfigJson5.formatJson(root);
        ParsedPools parsed = parseRaw(updated);
        if (registries != null) validateResolvable(parsed, registries);
        Path temporary = Files.createTempFile(configFile.toAbsolutePath().getParent(), "tidal_pools-", ".tmp");
        try {
            Files.writeString(temporary, updated, StandardCharsets.UTF_8);
            Files.move(temporary, configFile, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void requireValidIndex(JsonArray array, int index, boolean allowEnd) {
        int max = allowEnd ? array.size() : array.size() - 1;
        if (index < 0 || index > max) {
            throw new IndexOutOfBoundsException("entry index out of range: " + index);
        }
    }

    private static JsonObject toRewardJson(EditableRewardEntry entry) {
        String rewardType = RewardTypes.normalizeType(entry.rewardType());
        String selectorType = entry.selectorType() == null ? "" : entry.selectorType().trim();
        String selectorValue = entry.selectorValue() == null ? "" : entry.selectorValue().trim();
        JsonObject obj = new JsonObject();
        if (RewardTypes.ITEM.equals(rewardType)) {
            ResourceLocation id = ResourceLocation.tryParse(selectorValue);
            if (id == null || (!"id".equals(selectorType) && !"tag".equals(selectorType))) {
                throw new IllegalArgumentException("selector must be a valid item id or tag id");
            }
            JsonObject item = new JsonObject();
            item.addProperty(selectorType, selectorValue);
            addJsonObjectIfPresent(item, "components", entry.componentsJson());
            addJsonObjectIfPresent(item, "custom_data", entry.customDataJson());
            obj.add("item", item);
        } else {
            obj.addProperty("type", rewardType);
            switch (rewardType) {
                case RewardTypes.EFFECT -> {
                    obj.addProperty("effect", selectorValue);
                    obj.addProperty("amplifier", Math.max(0, entry.rewardValue() - 1));
                }
                case RewardTypes.CURRENCY -> {
                    CurrencyRef ref = RewardTypes.parseCurrencyTarget(selectorValue);
                    if (ref == null) throw new IllegalArgumentException("currency target must be provider|currency");
                    obj.addProperty("provider", ref.providerId().toString());
                    obj.addProperty("currency", ref.currencyId().toString());
                }
                case RewardTypes.MODIFIER -> {
                    obj.addProperty("modifier", selectorValue);
                    if (entry.rewardValue() > 0) obj.addProperty("value", entry.rewardValue());
                }
                case RewardTypes.EXPERIENCE, RewardTypes.TIDE -> {
                }
                default -> throw new IllegalArgumentException("unknown reward type " + rewardType);
            }
        }
        obj.addProperty("weight", entry.weight());
        obj.addProperty("count_min", entry.countMin());
        obj.addProperty("count_max", entry.countMax());
        obj.addProperty("price_min", entry.priceMin());
        obj.addProperty("price_max", entry.priceMax());
        return obj;
    }

    private static void addJsonObjectIfPresent(JsonObject item, String key, String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return;
        }
        JsonElement element = JsonParser.parseString(rawJson);
        if (!element.isJsonObject()) {
            throw new IllegalArgumentException(key + " must be a JSON object");
        }
        item.add(key, element.getAsJsonObject());
    }

    private static void preserveAdvancedItemData(JsonObject original, JsonObject replacement) {
        if (!original.has("item") || !original.get("item").isJsonObject()
                || !replacement.has("item") || !replacement.get("item").isJsonObject()) {
            return;
        }
        JsonObject originalItem = original.getAsJsonObject("item");
        JsonObject replacementItem = replacement.getAsJsonObject("item");
        copyIfPresent(originalItem, replacementItem, "components");
        copyIfPresent(originalItem, replacementItem, "custom_data");
        copyIfPresent(originalItem, replacementItem, "nbt");
    }

    private static boolean hasSameSelector(JsonObject left, JsonObject right) {
        if (!left.has("item") || !left.get("item").isJsonObject()
                || !right.has("item") || !right.get("item").isJsonObject()) {
            return false;
        }
        JsonObject leftItem = left.getAsJsonObject("item");
        JsonObject rightItem = right.getAsJsonObject("item");
        for (String key : List.of("id", "tag")) {
            if (leftItem.has(key) && rightItem.has(key)
                    && leftItem.get(key).isJsonPrimitive() && rightItem.get(key).isJsonPrimitive()
                    && leftItem.get(key).getAsString().equals(rightItem.get(key).getAsString())) {
                return true;
            }
        }
        return false;
    }

    private static void copyIfPresent(JsonObject source, JsonObject target, String key) {
        if (source.has(key) && !target.has(key)) {
            target.add(key, source.get(key).deepCopy());
        }
    }

    public static Runnable prepareReload(Path configFile) {
        return prepareReload(configFile, null);
    }

    public static Runnable prepareReload(Path configFile, HolderLookup.Provider registries) {
        try {
            String raw = readOrCreateConfig(configFile);
            return prepareText(configFile, raw, registries);
        } catch (IOException | RuntimeException invalid) {
            throw new IllegalStateException("Invalid " + configFile.getFileName() + ": " + invalid.getMessage(), invalid);
        }
    }

    static Runnable prepareText(Path configFile, String raw, HolderLookup.Provider registries) {
        ParsedPools parsed = parseRaw(raw);
        if (registries != null) validateResolvable(parsed, registries);
        return () -> install(configFile, raw, parsed);
    }

    private static void validateResolvable(ParsedPools parsed, HolderLookup.Provider registries) {
        parsed.rewardPools().forEach((level, pool) -> {
            int valid = 0;
            for (RewardEntry entry : pool) {
                if (isRewardResolvable(entry, registries)) valid++;
                else LOGGER.warn("TRS pool{} skips unavailable reward {}", level, describeReward(entry));
            }
            if (valid == 0) throw new IllegalStateException("pool" + level + " has no resolvable rewards");
        });
        parsed.abandonPools().forEach((level, pool) -> {
            for (CompensationEntry entry : pool) {
                if (!entry.selector.canResolve(registries)) {
                    LOGGER.warn("TRS abandon_pool{} skips unavailable item {}", level, entry.selector.describe());
                }
            }
        });
    }

    private static void install(Path configFile, String raw, ParsedPools parsed) {
        configuredRawText = raw;
        invalidateCaches();
        rewardPools = Map.copyOf(parsed.rewardPools());
        abandonPools = Map.copyOf(parsed.abandonPools());
        loaded = true;
        LOGGER.info("Loaded {}: reward and abandon pools for 5 levels", configFile.getFileName());
    }

    private static String readOrCreateConfig(Path configFile) throws IOException {
        if (configFile.getParent() != null) {
            Files.createDirectories(configFile.getParent());
        }
        if (!Files.exists(configFile)) {
            Files.writeString(configFile, ConfigJson5.formatDefault(configFile, defaultConfigText()), StandardCharsets.UTF_8);
        }
        return Files.readString(configFile, StandardCharsets.UTF_8);
    }

    private static ParsedPools parseRaw(String raw) {
        JsonElement parsedElement = JsonParser.parseString(ConfigJson5.toStrictJson(raw));
        if (!parsedElement.isJsonObject()) {
            throw new IllegalStateException("tidal_pools config root must be a JSON object");
        }
        JsonObject root = parsedElement.getAsJsonObject();
        Map<Integer, List<RewardEntry>> parsedRewardPools = new HashMap<>();
        Map<Integer, List<CompensationEntry>> parsedAbandonPools = new HashMap<>();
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
                String rewardType = obj.has("type") ? obj.get("type").getAsString().trim().toLowerCase(java.util.Locale.ROOT)
                        : RewardTypes.ITEM;
                ItemSelector selector = RewardTypes.ITEM.equals(rewardType) ? parseSelector(obj, poolKey, entryIndex) : null;
                String target = "";
                int amplifier = 0;
                int value = 0;
                switch (rewardType) {
                    case RewardTypes.ITEM, RewardTypes.EXPERIENCE, RewardTypes.TIDE -> {
                    }
                    case RewardTypes.EFFECT -> {
                        target = requireResourceIdString(obj, "effect", poolKey, entryIndex);
                        amplifier = optionalInt(obj, "amplifier", 0);
                        if (amplifier < 0 || amplifier > 255) {
                            throw new IllegalStateException(poolKey + " entry " + entryIndex + " has invalid amplifier");
                        }
                    }
                    case RewardTypes.CURRENCY -> {
                        ResourceLocation provider = requireResourceId(obj, "provider", poolKey, entryIndex);
                        ResourceLocation currency = requireResourceId(obj, "currency", poolKey, entryIndex);
                        target = RewardTypes.currencyTarget(new CurrencyRef(provider, currency));
                    }
                    case RewardTypes.MODIFIER -> {
                        target = obj.has("modifier") ? obj.get("modifier").getAsString().trim().toLowerCase(java.util.Locale.ROOT) : "";
                        if (!RewardTypes.isKnownModifier(target)) {
                            throw new IllegalStateException(poolKey + " entry " + entryIndex + " has unknown modifier " + target);
                        }
                        value = optionalInt(obj, "value", RewardTypes.OBSERVE_DISCOUNT.equals(target) ? 50 : 0);
                        if (value < 0 || value > 100) {
                            throw new IllegalStateException(poolKey + " entry " + entryIndex + " has invalid modifier value");
                        }
                    }
                    default -> throw new IllegalStateException(poolKey + " entry " + entryIndex + " has unknown reward type " + rewardType);
                }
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
                validateEntryLimits(poolKey, entryIndex, countMin, countMax, priceMin, priceMax);
                rewards.add(new RewardEntry(rewardType, selector, target, amplifier, value,
                        weight, countMin, countMax, priceMin, priceMax));
                entryIndex++;
            }
            parsedRewardPools.put(level, rewards);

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
                validateEntryLimits(abandonKey, entryIndex, countMin, countMax, 1, 1);
                compensations.add(new CompensationEntry(selector, weight, countMin, countMax));
                entryIndex++;
            }
            parsedAbandonPools.put(level, compensations);
        }
        return new ParsedPools(parsedRewardPools, parsedAbandonPools);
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
        String customDataJson = null;
        if (itemObj.has("components")) {
            if (!itemObj.get("components").isJsonObject()) {
                throw new IllegalStateException(key + " entry " + entryIndex + " item.components must be an object");
            }
            componentsJson = itemObj.get("components").toString();
        }
        if (itemObj.has("custom_data")) {
            if (!itemObj.get("custom_data").isJsonObject()) {
                throw new IllegalStateException(key + " entry " + entryIndex + " item.custom_data must be an object");
            }
            customDataJson = itemObj.get("custom_data").toString();
        }
        if (itemObj.has("nbt")) {
            if (!itemObj.get("nbt").isJsonObject()) {
                throw new IllegalStateException(key + " entry " + entryIndex + " item.nbt must be an object");
            }
            JsonObject nbtObj = itemObj.getAsJsonObject("nbt");
            if (componentsJson == null && nbtObj.has("components") && nbtObj.get("components").isJsonObject()) {
                componentsJson = nbtObj.get("components").toString();
            } else if (customDataJson == null) {
                customDataJson = nbtObj.toString();
            }
        }
        return new ItemSelector(itemId, tagId, componentsJson, customDataJson);
    }

    private static int requireInt(JsonObject obj, String field, String key, int entryIndex) {
        if (!obj.has(field)) {
            throw new IllegalStateException(key + " entry " + entryIndex + " missing " + field);
        }
        return obj.get(field).getAsBigDecimal().intValueExact();
    }

    private static int optionalInt(JsonObject obj, String field, int fallback) {
        return obj.has(field) ? obj.get(field).getAsBigDecimal().intValueExact() : fallback;
    }

    private static ResourceLocation requireResourceId(JsonObject obj, String field, String key, int entryIndex) {
        if (!obj.has(field)) throw new IllegalStateException(key + " entry " + entryIndex + " missing " + field);
        ResourceLocation id = ResourceLocation.tryParse(obj.get(field).getAsString());
        if (id == null) throw new IllegalStateException(key + " entry " + entryIndex + " has invalid " + field);
        return id;
    }

    private static String requireResourceIdString(JsonObject obj, String field, String key, int entryIndex) {
        return requireResourceId(obj, field, key, entryIndex).toString();
    }

    private static int requirePositiveInt(JsonObject obj, String field, String key, int entryIndex) {
        int value = requireInt(obj, field, key, entryIndex);
        if (value <= 0) {
            throw new IllegalStateException(key + " entry " + entryIndex + " has non-positive " + field);
        }
        if ("weight".equals(field) && value > MAX_WEIGHT) {
            throw new IllegalStateException(key + " entry " + entryIndex + " weight is too large, max " + MAX_WEIGHT);
        }
        return value;
    }

    private static void validateEntryLimits(String key, int entryIndex, int countMin, int countMax, int priceMin, int priceMax) {
        if (countMax > MAX_COUNT) {
            throw new IllegalStateException(key + " entry " + entryIndex + " count_max is too large, max " + MAX_COUNT);
        }
        if (priceMax > MAX_PRICE) {
            throw new IllegalStateException(key + " entry " + entryIndex + " price_max is too large, max " + MAX_PRICE);
        }
    }

    private static void ensureLoaded() {
        if (!loaded) {
            throw new IllegalStateException("TidalPoolsConfig not loaded");
        }
    }

    public static List<String> diagnose(HolderLookup.Provider registries) {
        ensureLoaded();
        List<String> issues = new ArrayList<>();
        for (int level = 1; level <= 5; level++) {
            diagnoseRewardPool(level, activeRewardPools().get(level), registries, issues);
            diagnoseAbandonPool(level, activeAbandonPools().get(level), registries, issues);
        }
        return issues;
    }

    private static void diagnoseRewardPool(int level, List<RewardEntry> entries, HolderLookup.Provider registries, List<String> issues) {
        String poolName = "pool" + level;
        if (entries == null || entries.isEmpty()) {
            issues.add(poolName + " is empty or missing");
            return;
        }
        diagnoseDuplicateSelectors(poolName, entries.stream().map(TidalPoolsConfig::describeReward).toList(), issues);
        long totalWeight = 0L;
        int valid = 0;
        for (int i = 0; i < entries.size(); i++) {
            RewardEntry entry = entries.get(i);
            totalWeight += entry.weight;
            if (!isRewardResolvable(entry, registries)) {
                issues.add(poolName + "[" + i + "] cannot resolve " + describeReward(entry));
            } else {
                valid++;
            }
            if (entry.countMax > MAX_COUNT) {
                issues.add(poolName + "[" + i + "] count_max exceeds " + MAX_COUNT);
            }
            if (entry.priceMax > MAX_PRICE) {
                issues.add(poolName + "[" + i + "] price_max exceeds " + MAX_PRICE);
            }
        }
        if (valid == 0) {
            issues.add(poolName + " has no resolvable entries");
        }
        if (totalWeight > Integer.MAX_VALUE) {
            issues.add(poolName + " total weight is too large: " + totalWeight);
        }
    }

    private static void diagnoseAbandonPool(int level, List<CompensationEntry> entries, HolderLookup.Provider registries, List<String> issues) {
        String poolName = "abandon_pool" + level;
        if (entries == null || entries.isEmpty()) {
            issues.add(poolName + " is empty or missing");
            return;
        }
        diagnoseDuplicateSelectors(poolName, entries.stream().map(entry -> entry.selector.describe()).toList(), issues);
        int valid = 0;
        for (int i = 0; i < entries.size(); i++) {
            CompensationEntry entry = entries.get(i);
            if (entry.selector.resolve(new Random(73L + level * 19L + i), registries).isEmpty()) {
                issues.add(poolName + "[" + i + "] cannot resolve " + entry.selector.describe());
            } else {
                valid++;
            }
            if (entry.countMax > MAX_COUNT) {
                issues.add(poolName + "[" + i + "] count_max exceeds " + MAX_COUNT);
            }
        }
        if (valid == 0) {
            issues.add(poolName + " has no resolvable entries");
        }
    }

    private static void diagnoseDuplicateSelectors(String poolName, List<String> selectors, List<String> issues) {
        Set<String> seen = new java.util.HashSet<>();
        Set<String> duplicate = new java.util.HashSet<>();
        for (String selector : selectors) {
            if (!seen.add(selector)) {
                duplicate.add(selector);
            }
        }
        for (String selector : duplicate) {
            issues.add(poolName + " contains duplicate selector " + selector);
        }
    }

    private static boolean applyComponents(ItemStack stack, String componentsJson, String customDataJson, HolderLookup.Provider registries) {
        if (registries == null || stack.isEmpty()) {
            return true;
        }
        boolean hasComponents = componentsJson != null && !componentsJson.isEmpty();
        boolean hasCustomData = customDataJson != null && !customDataJson.isEmpty();
        if (!hasComponents && !hasCustomData) {
            return true;
        }
        JsonObject stackJson = new JsonObject();
        stackJson.addProperty("id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        stackJson.addProperty("count", 1);
        JsonObject components = hasComponents
                ? JsonParser.parseString(componentsJson).getAsJsonObject()
                : new JsonObject();
        if (hasCustomData) {
            components.add("minecraft:custom_data", JsonParser.parseString(customDataJson));
        }
        stackJson.add("components", components);
        var result = ItemStack.STRICT_CODEC
                .parse(registries.createSerializationContext(JsonOps.INSTANCE), stackJson);
        result.error().ifPresent(error -> LOGGER.warn("Invalid tidal reward components for {}: {}",
                stackJson.get("id").getAsString(), error.message()));
        ItemStack parsed = result.result().orElse(ItemStack.EMPTY);
        if (parsed.isEmpty()) return false;
        stack.applyComponents(parsed.getComponentsPatch());
        return true;
    }

    public static RewardResult rollReward(int level, Random random) {
        return rollReward(level, random, null);
    }

    public static RewardResult rollReward(int level, Random random, HolderLookup.Provider registries) {
        ensureLoaded();
        List<RewardEntry> list = activeRewardPools().get(level);
        if (list == null || list.isEmpty()) {
            throw new IllegalArgumentException("No reward pool for level " + level);
        }
        WeightedTable<RewardEntry> table = availableRewards(list, registries);
        if (table.totalWeight() == 0L) {
            throw new IllegalStateException("No valid reward entries currently resolvable for level " + level);
        }
        RewardEntry chosen = table.roll(random);
        int count = chosen.countMin + random.nextInt(chosen.countMax - chosen.countMin + 1);
        ItemStack prototype = resolveRewardStack(chosen, random, registries, count);
        if (prototype.isEmpty()) throw new IllegalStateException("Chosen reward could not be resolved: " + describeReward(chosen));
        int price = chosen.priceMin + random.nextInt(chosen.priceMax - chosen.priceMin + 1);
        return new RewardResult(chosen.rewardType, chosen.target, chosen.amplifier, chosen.value, prototype, count, price);
    }

    public static ItemStack rollAbandon(int level, Random random) {
        return rollAbandon(level, random, null);
    }

    public static ItemStack rollAbandon(int level, Random random, HolderLookup.Provider registries) {
        ensureLoaded();
        List<CompensationEntry> list = activeAbandonPools().get(level);
        if (list == null || list.isEmpty()) {
            return ItemStack.EMPTY;
        }
        WeightedTable<CompensationEntry> table = availableAbandon(list, registries);
        if (table.totalWeight() == 0L) return ItemStack.EMPTY;
        CompensationEntry chosen = table.roll(random);
        ItemStack stack = chosen.selector.resolve(random, registries);
        if (stack.isEmpty()) {
            LOGGER.warn("Chosen abandon item could not be resolved at runtime: {}", chosen.selector.describe());
            return ItemStack.EMPTY;
        }
        int count = chosen.countMin + random.nextInt(chosen.countMax - chosen.countMin + 1);
        stack.setCount(count);
        return stack;
    }

    public static List<ItemStack> sampleRewardPreviewStacks(int level, int count, Random random) {
        ensureLoaded();
        List<RewardEntry> list = activeRewardPools().get(level);
        List<ItemStack> results = new ArrayList<>();
        if (list == null || list.isEmpty() || count <= 0) {
            return results;
        }
        WeightedTable<RewardEntry> table = availableRewards(list, null);
        if (table.totalWeight() == 0L) return results;
        for (int i = 0; i < count; i++) {
            RewardEntry chosen = table.roll(random);
            int stackCount = chosen.countMin + random.nextInt(chosen.countMax - chosen.countMin + 1);
            ItemStack stack = resolveRewardStack(chosen, random, null, stackCount);
            if (!stack.isEmpty()) {
                stack.setCount(stackCount);
                results.add(stack);
            }
        }
        return results;
    }

    public static String getConfiguredRawText() {
        ensureLoaded();
        return configuredRawText;
    }

    public static void applySyncedRawText(String raw) {
        ParsedPools parsed = parseRaw(raw);
        invalidateCaches();
        syncedRewardPools = Map.copyOf(parsed.rewardPools());
        syncedAbandonPools = Map.copyOf(parsed.abandonPools());
        LOGGER.info("Applied synced tidal_pools from server: reward and abandon pools for 5 levels");
    }

    private static Map<Integer, List<RewardEntry>> activeRewardPools() {
        return ConfigScope.useRemoteView() && !syncedRewardPools.isEmpty() ? syncedRewardPools : rewardPools;
    }

    private static Map<Integer, List<CompensationEntry>> activeAbandonPools() {
        return ConfigScope.useRemoteView() && !syncedAbandonPools.isEmpty() ? syncedAbandonPools : abandonPools;
    }

    private static String bundledDefaultConfigText() {
        try (InputStream stream = TidalPoolsConfig.class.getResourceAsStream("/trs/defaults/tidal_pools.json5")) {
            if (stream != null) {
                return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to read bundled tidal_pools default config", e);
        }
        return null;
    }

    private static String defaultConfigText() {
        String bundled = bundledDefaultConfigText();
        if (bundled != null) {
            return bundled;
        }
        return """
                {
                  // Each level has its own reward pool.
                  // Lower pools are steadier; higher pools have more variance and stronger rewards.
                  "pool1": [
                    { "item": { "id": "minecraft:iron_ingot" }, "weight": 12, "count_min": 4, "count_max": 6, "price_min": 1, "price_max": 2 },
                    { "item": { "id": "minecraft:coal" }, "weight": 10, "count_min": 18, "count_max": 28, "price_min": 1, "price_max": 2 },
                    { "item": { "id": "minecraft:redstone" }, "weight": 10, "count_min": 16, "count_max": 24, "price_min": 1, "price_max": 2 },
                    { "item": { "id": "minecraft:lapis_lazuli" }, "weight": 10, "count_min": 14, "count_max": 20, "price_min": 1, "price_max": 2 },
                    { "item": { "id": "minecraft:string" }, "weight": 10, "count_min": 10, "count_max": 14, "price_min": 1, "price_max": 2 },
                    { "item": { "id": "minecraft:leather" }, "weight": 9, "count_min": 6, "count_max": 9, "price_min": 1, "price_max": 2 },
                    { "item": { "id": "minecraft:amethyst_shard" }, "weight": 8, "count_min": 8, "count_max": 12, "price_min": 1, "price_max": 2 },
                    { "item": { "id": "minecraft:prismarine_shard" }, "weight": 7, "count_min": 8, "count_max": 12, "price_min": 1, "price_max": 2 },
                    { "item": { "id": "minecraft:gold_ingot" }, "weight": 4, "count_min": 2, "count_max": 3, "price_min": 2, "price_max": 2 },
                    { "item": { "id": "minecraft:ender_pearl" }, "weight": 2, "count_min": 2, "count_max": 2, "price_min": 2, "price_max": 2 },
                  ],
                  "pool2": [
                    { "item": { "id": "minecraft:gold_ingot" }, "weight": 12, "count_min": 4, "count_max": 7, "price_min": 2, "price_max": 4 },
                    { "item": { "id": "minecraft:iron_ingot" }, "weight": 10, "count_min": 10, "count_max": 14, "price_min": 2, "price_max": 4 },
                    { "item": { "id": "minecraft:redstone" }, "weight": 10, "count_min": 24, "count_max": 36, "price_min": 2, "price_max": 4 },
                    { "item": { "id": "minecraft:lapis_lazuli" }, "weight": 10, "count_min": 22, "count_max": 32, "price_min": 2, "price_max": 4 },
                    { "item": { "id": "minecraft:amethyst_shard" }, "weight": 9, "count_min": 14, "count_max": 20, "price_min": 2, "price_max": 5 },
                    { "item": { "id": "minecraft:prismarine_shard" }, "weight": 8, "count_min": 16, "count_max": 22, "price_min": 2, "price_max": 5 },
                    { "item": { "id": "minecraft:ender_pearl" }, "weight": 7, "count_min": 3, "count_max": 4, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:blaze_rod" }, "weight": 6, "count_min": 4, "count_max": 6, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:obsidian" }, "weight": 6, "count_min": 6, "count_max": 10, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:diamond" }, "weight": 2, "count_min": 2, "count_max": 3, "price_min": 4, "price_max": 5 },
                  ],
                  "pool3": [
                    { "item": { "id": "minecraft:diamond" }, "weight": 10, "count_min": 2, "count_max": 3, "price_min": 4, "price_max": 8 },
                    { "item": { "id": "minecraft:ender_pearl" }, "weight": 10, "count_min": 5, "count_max": 8, "price_min": 4, "price_max": 8 },
                    { "item": { "id": "minecraft:obsidian" }, "weight": 9, "count_min": 16, "count_max": 24, "price_min": 4, "price_max": 8 },
                    { "item": { "id": "minecraft:blaze_rod" }, "weight": 8, "count_min": 6, "count_max": 8, "price_min": 4, "price_max": 8 },
                    { "item": { "id": "minecraft:quartz" }, "weight": 8, "count_min": 32, "count_max": 48, "price_min": 4, "price_max": 8 },
                    { "item": { "id": "minecraft:crying_obsidian" }, "weight": 7, "count_min": 6, "count_max": 9, "price_min": 5, "price_max": 9 },
                    { "item": { "id": "minecraft:golden_carrot" }, "weight": 7, "count_min": 12, "count_max": 18, "price_min": 4, "price_max": 7 },
                    { "item": { "id": "minecraft:shulker_shell" }, "weight": 3, "count_min": 1, "count_max": 2, "price_min": 6, "price_max": 9 },
                    { "item": { "id": "minecraft:diamond" }, "weight": 2, "count_min": 4, "count_max": 5, "price_min": 6, "price_max": 10 },
                    { "item": { "id": "minecraft:golden_apple" }, "weight": 2, "count_min": 2, "count_max": 2, "price_min": 7, "price_max": 10 },
                  ],
                  "pool4": [
                    { "item": { "id": "minecraft:diamond" }, "weight": 10, "count_min": 3, "count_max": 5, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:shulker_shell" }, "weight": 9, "count_min": 2, "count_max": 3, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:blaze_rod" }, "weight": 8, "count_min": 12, "count_max": 16, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:ender_pearl" }, "weight": 8, "count_min": 12, "count_max": 16, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:golden_apple" }, "weight": 8, "count_min": 3, "count_max": 4, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:crying_obsidian" }, "weight": 7, "count_min": 12, "count_max": 18, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:prismarine_crystals" }, "weight": 7, "count_min": 24, "count_max": 36, "price_min": 3, "price_max": 5 },
                    { "item": { "id": "minecraft:dragon_breath" }, "weight": 6, "count_min": 4, "count_max": 6, "price_min": 4, "price_max": 6 },
                    { "item": { "id": "minecraft:netherite_scrap" }, "weight": 2, "count_min": 1, "count_max": 2, "price_min": 5, "price_max": 7 },
                    { "item": { "id": "minecraft:enchanted_golden_apple" }, "weight": 1, "count_min": 1, "count_max": 1, "price_min": 7, "price_max": 8 },
                  ],
                  "pool5": [
                    { "item": { "id": "minecraft:netherite_scrap" }, "weight": 10, "count_min": 2, "count_max": 3, "price_min": 5, "price_max": 8 },
                    { "item": { "id": "minecraft:diamond" }, "weight": 9, "count_min": 8, "count_max": 12, "price_min": 5, "price_max": 8 },
                    { "item": { "id": "minecraft:shulker_shell" }, "weight": 8, "count_min": 3, "count_max": 5, "price_min": 5, "price_max": 8 },
                    { "item": { "id": "minecraft:golden_apple" }, "weight": 8, "count_min": 6, "count_max": 8, "price_min": 5, "price_max": 8 },
                    { "item": { "id": "minecraft:dragon_breath" }, "weight": 8, "count_min": 6, "count_max": 10, "price_min": 5, "price_max": 8 },
                    { "item": { "id": "minecraft:blaze_rod" }, "weight": 7, "count_min": 18, "count_max": 24, "price_min": 5, "price_max": 8 },
                    { "item": { "id": "minecraft:ender_pearl" }, "weight": 7, "count_min": 18, "count_max": 24, "price_min": 5, "price_max": 8 },
                    { "item": { "id": "minecraft:crying_obsidian" }, "weight": 6, "count_min": 20, "count_max": 28, "price_min": 6, "price_max": 9 },
                    { "item": { "id": "minecraft:wither_skeleton_skull" }, "weight": 2, "count_min": 1, "count_max": 2, "price_min": 8, "price_max": 10 },
                    { "item": { "id": "minecraft:enchanted_golden_apple" }, "weight": 1, "count_min": 1, "count_max": 1, "price_min": 10, "price_max": 12 },
                  ],
                  // Abandon compensation is only a light fallback and should not become a stable profit loop.
                  "abandon1": [
                    { "item": { "id": "minecraft:amethyst_shard" }, "weight": 24, "count_min": 1, "count_max": 3 },
                  ],
                  "abandon2": [
                    { "item": { "id": "minecraft:amethyst_shard" }, "weight": 22, "count_min": 2, "count_max": 4 },
                  ],
                  "abandon3": [
                    { "item": { "id": "minecraft:prismarine_shard" }, "weight": 20, "count_min": 3, "count_max": 6 },
                  ],
                  "abandon4": [
                    { "item": { "id": "minecraft:gold_nugget" }, "weight": 18, "count_min": 6, "count_max": 10 },
                  ],
                  "abandon5": [
                    { "item": { "id": "minecraft:gold_nugget" }, "weight": 16, "count_min": 9, "count_max": 15 },
                  ],
                }
                """;
    }

    /** Holds the result of a reward roll. */
    public static class RewardResult {
        public final String rewardType;
        public final String target;
        public final int amplifier;
        public final int value;
        public final ItemStack stack;
        public final int count;
        public final int price;

        public RewardResult(String rewardType, String target, int amplifier, int value, ItemStack prototype, int count, int price) {
            this.rewardType = rewardType;
            this.target = target == null ? "" : target;
            this.amplifier = amplifier;
            this.value = value;
            this.stack = prototype.copy();
            this.count = count;
            this.price = price;
            // Card data stores the actual reward amount separately. Keeping the
            // display prototype at one avoids ItemStack's serialized 1..99 limit
            // for experience, currency, tide, and other numeric rewards.
            if (!this.stack.isEmpty()) this.stack.setCount(1);
        }
    }

    private static boolean isRewardResolvable(RewardEntry entry, HolderLookup.Provider registries) {
        return switch (entry.rewardType) {
            case RewardTypes.ITEM -> entry.selector != null && entry.selector.canResolve(registries);
            case RewardTypes.EXPERIENCE, RewardTypes.TIDE -> true;
            case RewardTypes.EFFECT -> {
                ResourceLocation id = ResourceLocation.tryParse(entry.target);
                yield id != null && BuiltInRegistries.MOB_EFFECT.containsKey(id);
            }
            case RewardTypes.CURRENCY -> {
                CurrencyRef ref = RewardTypes.parseCurrencyTarget(entry.target);
                yield ref != null && TidalCurrencyApi.canGrant(ref);
            }
            case RewardTypes.MODIFIER -> RewardTypes.isKnownModifier(entry.target);
            default -> false;
        };
    }

    private static ItemStack resolveRewardStack(RewardEntry entry, Random random, HolderLookup.Provider registries, int amount) {
        return RewardTypes.ITEM.equals(entry.rewardType)
                ? entry.selector.resolve(random, registries)
                : RewardTypes.createDisplayStack(entry.rewardType, entry.target, amount, entry.amplifier, entry.value);
    }

    private static String describeReward(RewardEntry entry) {
        return RewardTypes.ITEM.equals(entry.rewardType) && entry.selector != null
                ? entry.selector.describe() : entry.rewardType + (entry.target.isBlank() ? "" : ":" + entry.target);
    }

    private record ParsedPools(Map<Integer, List<RewardEntry>> rewardPools,
                               Map<Integer, List<CompensationEntry>> abandonPools) {
    }
}
