package com.trs.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.trs.currency.CurrencyRef;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Loads and validates the tidal levels configuration from tidal_levels.json or tidal_levels.json5.
 * Legacy {@code .json} files remain readable.
 */
public final class TidalLevelsConfig {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Represents the per-level settings loaded from configuration. */
    public static class LevelConfig {
        public final CurrencyRef observeCurrency;
        public final int observeCost;
        public final CurrencyRef redeemCurrency;

        public LevelConfig(CurrencyRef observeCurrency, int observeCost, CurrencyRef redeemCurrency) {
            this.observeCurrency = observeCurrency;
            this.observeCost = observeCost;
            this.redeemCurrency = redeemCurrency;
        }
    }

    private static int refreshHour;
    private static int refreshMinute;
    private static volatile Map<Integer, LevelConfig> levels = Map.of();
    private static volatile Map<Integer, LevelConfig> syncedLevels = Map.of();
    private static volatile Map<String, CurrencyRef> configuredCurrencies = Map.of();
    private static volatile Map<String, CurrencyRef> syncedCurrencies = Map.of();
    private static int syncedRefreshHour = -1;
    private static int syncedRefreshMinute = -1;
    private static String configuredRawText = "";
    private static boolean loaded = false;

    public static void load(Path configFile) {
        if (loaded) {
            return;
        }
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
        syncedLevels = Map.of();
        syncedCurrencies = Map.of();
        syncedRefreshHour = -1;
        syncedRefreshMinute = -1;
    }


    public static Runnable prepareReload(Path configFile) {
        return prepareReload(configFile, false);
    }

    public static Runnable prepareServerReload(Path configFile) {
        return prepareReload(configFile, true);
    }

    private static Runnable prepareReload(Path configFile, boolean checkRegistries) {
        try {
            String raw = readOrCreateConfig(configFile);
            return prepareText(configFile, raw, checkRegistries);
        } catch (IOException | RuntimeException invalid) {
            throw new IllegalStateException("Invalid " + configFile.getFileName() + ": " + invalid.getMessage(), invalid);
        }
    }

    static Runnable prepareText(Path configFile, String raw, boolean checkRegistries) {
        ParsedLevels parsed = parseRaw(raw);
        if (checkRegistries) {
            parsed.levels().forEach((level, config) -> {
                validateCurrency(config.observeCurrency, level, "observe_currency");
                validateCurrency(config.redeemCurrency, level, "redeem_currency");
            });
        }
        return () -> install(configFile, raw, parsed);
    }

    private static void validateCurrency(CurrencyRef currency, int level, String field) {
        if (currency.isItem()) {
            if (net.minecraft.core.registries.BuiltInRegistries.ITEM.get(currency.currencyId()) == net.minecraft.world.item.Items.AIR) {
                throw new IllegalStateException("Level " + level + " " + field + " item is unavailable: " + currency.currencyId());
            }
        } else if (com.trs.api.currency.TidalCurrencyApi.provider(currency).isEmpty()) {
            LOGGER.warn("TRS level {} {} has an unavailable provider: {}", level, field, currency.providerId());
        }
    }

    private static void install(Path configFile, String raw, ParsedLevels parsed) {
        configuredRawText = raw;
        refreshHour = parsed.refreshHour();
        refreshMinute = parsed.refreshMinute();
        levels = Map.copyOf(parsed.levels());
        configuredCurrencies = Map.copyOf(parsed.currencies());
        loaded = true;
        LOGGER.info("Loaded {}: refresh at {}:{}, {} levels", configFile.getFileName(), refreshHour, refreshMinute, levels.size());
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

    private static ParsedLevels parseRaw(String raw) {
        JsonElement jsonElement = JsonParser.parseString(ConfigJson5.toStrictJson(raw));
        if (!jsonElement.isJsonObject()) {
            throw new IllegalStateException("tidal_levels config root must be a JSON object");
        }
        JsonObject root = jsonElement.getAsJsonObject();
        Map<String, CurrencyRef> parsedCurrencies = parseCurrencies(root);
        int parsedRefreshHour = root.has("refresh_hour") ? root.get("refresh_hour").getAsBigDecimal().intValueExact() : 7;
        int parsedRefreshMinute = root.has("refresh_minute") ? root.get("refresh_minute").getAsBigDecimal().intValueExact() : 0;
        if (parsedRefreshHour < 0 || parsedRefreshHour > 23) {
            throw new IllegalStateException("refresh_hour must be between 0 and 23");
        }
        if (parsedRefreshMinute < 0 || parsedRefreshMinute > 59) {
            throw new IllegalStateException("refresh_minute must be between 0 and 59");
        }
        if (!root.has("levels") || !root.get("levels").isJsonObject()) {
            throw new IllegalStateException("Missing levels object in tidal_levels config");
        }
        JsonObject levelsObj = root.getAsJsonObject("levels");
        Map<Integer, LevelConfig> parsedLevels = new HashMap<>();
        for (int i = 1; i <= 5; i++) {
            String key = Integer.toString(i);
            if (!levelsObj.has(key) || !levelsObj.get(key).isJsonObject()) {
                throw new IllegalStateException("Missing level " + i + " in tidal_levels config");
            }
            JsonObject lvl = levelsObj.getAsJsonObject(key);
            if (!lvl.has("observe_currency")) {
                throw new IllegalStateException("Missing observe_currency for level " + i);
            }
            if (!lvl.has("observe_cost")) {
                throw new IllegalStateException("Missing observe_cost for level " + i);
            }
            if (!lvl.has("redeem_currency")) {
                throw new IllegalStateException("Missing redeem_currency for level " + i);
            }
            CurrencyRef observeCurrency = parseCurrencyRef(lvl.get("observe_currency").getAsString(), parsedCurrencies, "observe_currency", i);
            int cost = lvl.get("observe_cost").getAsBigDecimal().intValueExact();
            if (cost <= 0 || cost > TidalPoolsConfig.MAX_PRICE) {
                throw new IllegalStateException("observe_cost must be within 1.." + TidalPoolsConfig.MAX_PRICE + " for level " + i);
            }
            CurrencyRef redeemCurrency = parseCurrencyRef(lvl.get("redeem_currency").getAsString(), parsedCurrencies, "redeem_currency", i);
            parsedLevels.put(i, new LevelConfig(observeCurrency, cost, redeemCurrency));
        }
        return new ParsedLevels(parsedRefreshHour, parsedRefreshMinute, parsedLevels, parsedCurrencies);
    }

    private static Map<String, CurrencyRef> parseCurrencies(JsonObject root) {
        Map<String, CurrencyRef> result = new LinkedHashMap<>();
        if (!root.has("currencies")) return result;
        if (!root.get("currencies").isJsonObject()) {
            throw new IllegalStateException("currencies must be an object");
        }
        for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("currencies").entrySet()) {
            if (!entry.getValue().isJsonObject()) {
                throw new IllegalStateException("Currency " + entry.getKey() + " must be an object");
            }
            JsonObject value = entry.getValue().getAsJsonObject();
            String type = value.has("type") ? value.get("type").getAsString() : "item";
            CurrencyRef ref;
            if ("item".equalsIgnoreCase(type)) {
                if (!value.has("item")) throw new IllegalStateException("Currency " + entry.getKey() + " is missing item");
                ref = CurrencyRef.item(parseId(value.get("item").getAsString(), "currency item " + entry.getKey()));
            } else if ("external".equalsIgnoreCase(type)) {
                if (!value.has("provider") || !value.has("currency")) {
                    throw new IllegalStateException("External currency " + entry.getKey() + " requires provider and currency");
                }
                String providerRaw = value.get("provider").getAsString();
                String currencyRaw = value.get("currency").getAsString();
                if ("viscript_shop".equals(providerRaw) || "vss".equals(providerRaw)) {
                    ref = CurrencyRef.vssMoney();
                } else {
                    ResourceLocation providerId = parseId(providerRaw, "provider for currency " + entry.getKey());
                    ResourceLocation currencyId = parseId(currencyRaw, "currency id for " + entry.getKey());
                    ref = new CurrencyRef(providerId, currencyId);
                }
            } else {
                throw new IllegalStateException("Unknown currency type for " + entry.getKey() + ": " + type);
            }
            result.put(entry.getKey(), ref);
        }
        return result;
    }

    private static CurrencyRef parseCurrencyRef(String raw, Map<String, CurrencyRef> aliases, String field, int level) {
        CurrencyRef alias = aliases.get(raw);
        if (alias != null) return alias;
        ResourceLocation legacy = parseId(raw, field + " for level " + level);
        if (("viscript_shop".equals(legacy.getNamespace()) || "vss".equals(legacy.getNamespace()))
                && "money".equals(legacy.getPath())) {
            return CurrencyRef.vssMoney();
        }
        return CurrencyRef.item(legacy);
    }

    private static ResourceLocation parseId(String raw, String field) {
        ResourceLocation id = ResourceLocation.tryParse(raw);
        if (id == null) {
            throw new IllegalStateException("Invalid " + field + ": " + raw);
        }
        return id;
    }

    private static String defaultConfigText() {
        return """
                {
                  // Define reusable observation and redemption currencies here. Existing direct item IDs still work.
                  "currencies": {
                    "gold": { "type": "item", "item": "minecraft:gold_ingot" },
                    "emerald": { "type": "item", "item": "minecraft:emerald" },
                    // Optional VSS example:
                    // "vss_money": { "type": "external", "provider": "viscript_shop", "currency": "money" },
                  },
                  "levels": {
                    // Levels 1-3 use gold ingots by default as the base currency.
                    "1": {
                      "observe_currency": "gold",
                      "observe_cost": 2,
                      "redeem_currency": "gold",
                    },
                    "2": {
                      "observe_currency": "gold",
                      "observe_cost": 4,
                      "redeem_currency": "gold",
                    },
                    "3": {
                      "observe_currency": "gold",
                      "observe_cost": 8,
                      "redeem_currency": "gold",
                    },

                    // Levels 4-5 use emeralds by default for higher variance rewards.
                    "4": {
                      "observe_currency": "emerald",
                      "observe_cost": 3,
                      "redeem_currency": "emerald",
                    },
                    "5": {
                      "observe_currency": "emerald",
                      "observe_cost": 6,
                      "redeem_currency": "emerald",
                    },
                  },
                }
                """;
    }
    public static int getRefreshHour() {
        ensureLoaded();
        if (ConfigScope.useRemoteView() && syncedRefreshHour >= 0) {
            return syncedRefreshHour;
        }
        return refreshHour;
    }

    public static int getRefreshMinute() {
        ensureLoaded();
        if (ConfigScope.useRemoteView() && syncedRefreshMinute >= 0) {
            return syncedRefreshMinute;
        }
        return refreshMinute;
    }

    public static LevelConfig getLevel(int level) {
        ensureLoaded();
        LevelConfig syncedCfg = ConfigScope.useRemoteView() ? syncedLevels.get(level) : null;
        if (syncedCfg != null) {
            return syncedCfg;
        }
        LevelConfig cfg = levels.get(level);
        if (cfg == null) {
            throw new IllegalArgumentException("No configuration for level " + level);
        }
        return cfg;
    }

    public static Map<Integer, LevelConfig> getConfiguredLevelsSnapshot() {
        ensureLoaded();
        return new HashMap<>(levels);
    }

    public static int getConfiguredRefreshHour() {
        ensureLoaded();
        return refreshHour;
    }

    public static int getConfiguredRefreshMinute() {
        ensureLoaded();
        return refreshMinute;
    }

    public static String getConfiguredRawText() {
        ensureLoaded();
        return configuredRawText;
    }

    public static void applySyncedRawText(String raw) {
        ParsedLevels parsed = parseRaw(raw);
        applySyncedLevels(parsed.refreshHour(), parsed.refreshMinute(), parsed.levels(), parsed.currencies());
    }

    public static void applySyncedLevels(int refreshHour, int refreshMinute, Map<Integer, LevelConfig> remoteLevels) {
        applySyncedLevels(refreshHour, refreshMinute, remoteLevels, Map.of());
    }

    private static void applySyncedLevels(int refreshHour, int refreshMinute, Map<Integer, LevelConfig> remoteLevels,
                                          Map<String, CurrencyRef> remoteCurrencies) {
        if (refreshHour < 0 || refreshHour > 23) {
            throw new IllegalArgumentException("Synced refresh_hour must be between 0 and 23");
        }
        if (refreshMinute < 0 || refreshMinute > 59) {
            throw new IllegalArgumentException("Synced refresh_minute must be between 0 and 59");
        }
        Map<Integer, LevelConfig> copy = new HashMap<>();
        for (int i = 1; i <= 5; i++) {
            LevelConfig cfg = remoteLevels.get(i);
            if (cfg == null) {
                throw new IllegalArgumentException("Synced tidal_levels missing level " + i);
            }
            copy.put(i, cfg);
        }
        syncedRefreshHour = refreshHour;
        syncedRefreshMinute = refreshMinute;
        syncedLevels = Map.copyOf(copy);
        syncedCurrencies = Map.copyOf(remoteCurrencies);
        LOGGER.info("Applied synced tidal_levels from server: refresh at {}:{}, {} levels", refreshHour, refreshMinute, syncedLevels.size());
    }

    private static void ensureLoaded() {
        if (!loaded) {
            throw new IllegalStateException("TidalLevelsConfig not loaded");
        }
    }

    private record ParsedLevels(int refreshHour, int refreshMinute, Map<Integer, LevelConfig> levels,
                                Map<String, CurrencyRef> currencies) {
    }
}
