package com.trs.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Loads and validates the tidal levels configuration from {@code tidal_levels.json5}.
 * Legacy {@code .json} files remain readable.
 */
public final class TidalLevelsConfig {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Represents the per-level settings loaded from configuration. */
    public static class LevelConfig {
        public final ResourceLocation observeCurrency;
        public final int observeCost;
        public final ResourceLocation redeemCurrency;

        private LevelConfig(ResourceLocation observeCurrency, int observeCost, ResourceLocation redeemCurrency) {
            this.observeCurrency = observeCurrency;
            this.observeCost = observeCost;
            this.redeemCurrency = redeemCurrency;
        }
    }

    private static int refreshHour;
    private static int refreshMinute;
    private static final Map<Integer, LevelConfig> levels = new HashMap<>();
    private static boolean loaded = false;

    public static void load(Path configFile) {
        if (loaded) {
            return;
        }
        try {
            if (configFile.getParent() != null) {
                Files.createDirectories(configFile.getParent());
            }
            if (!Files.exists(configFile)) {
                Files.writeString(configFile, defaultConfigText(), StandardCharsets.UTF_8);
            }
            JsonElement jsonElement = ConfigJson5.parse(configFile);
            if (!jsonElement.isJsonObject()) {
                throw new IllegalStateException("tidal_levels config root must be a JSON object");
            }
            JsonObject root = jsonElement.getAsJsonObject();
            if (!root.has("refresh_hour")) {
                throw new IllegalStateException("Missing refresh_hour in tidal_levels config");
            }
            if (!root.has("refresh_minute")) {
                throw new IllegalStateException("Missing refresh_minute in tidal_levels config");
            }
            refreshHour = root.get("refresh_hour").getAsInt();
            refreshMinute = root.get("refresh_minute").getAsInt();
            if (refreshHour < 0 || refreshHour > 23) {
                throw new IllegalStateException("refresh_hour must be between 0 and 23");
            }
            if (refreshMinute < 0 || refreshMinute > 59) {
                throw new IllegalStateException("refresh_minute must be between 0 and 59");
            }
            if (!root.has("levels") || !root.get("levels").isJsonObject()) {
                throw new IllegalStateException("Missing levels object in tidal_levels config");
            }
            JsonObject levelsObj = root.getAsJsonObject("levels");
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
                ResourceLocation observeCurrency = parseId(lvl.get("observe_currency").getAsString(), "observe_currency", i);
                int cost = lvl.get("observe_cost").getAsInt();
                if (cost <= 0) {
                    throw new IllegalStateException("observe_cost must be > 0 for level " + i);
                }
                ResourceLocation redeemCurrency = parseId(lvl.get("redeem_currency").getAsString(), "redeem_currency", i);
                levels.put(i, new LevelConfig(observeCurrency, cost, redeemCurrency));
            }
            loaded = true;
            LOGGER.info("Loaded {}: refresh at {}:{}, {} levels", configFile.getFileName(), refreshHour, refreshMinute, levels.size());
        } catch (IOException e) {
            throw new RuntimeException("Failed to read " + configFile.getFileName(), e);
        }
    }

    private static String defaultConfigText() {
        return """
                {
                  // 每日刷新时间，按现实时间判定
                  "refresh_hour": 7,
                  "refresh_minute": 0,

                  "levels": {
                    // 1~3 级使用绿宝石，按村民交易价值做基础平衡
                    "1": {
                      "observe_currency": "minecraft:gold_ingot",
                      "observe_cost": 2,
                      "redeem_currency": "minecraft:gold_ingot",
                    },
                    "2": {
                      "observe_currency": "minecraft:gold_ingot",
                      "observe_cost": 4,
                      "redeem_currency": "minecraft:gold_ingot",
                    },
                    "3": {
                      "observe_currency": "minecraft:gold_ingot",
                      "observe_cost": 8,
                      "redeem_currency": "minecraft:gold_ingot",
                    },

                    // 4~5 级切到钻石，波动更大但结果也更极端
                    "4": {
                      "observe_currency": "minecraft:emerald",
                      "observe_cost": 3,
                      "redeem_currency": "minecraft:emerald",
                    },
                    "5": {
                      "observe_currency": "minecraft:emerald",
                      "observe_cost": 6,
                      "redeem_currency": "minecraft:emerald",
                    },
                  },
                }
                """;
    }

    private static ResourceLocation parseId(String raw, String field, int level) {
        ResourceLocation id = ResourceLocation.tryParse(raw);
        if (id == null) {
            throw new IllegalStateException("Invalid " + field + " id '" + raw + "' for level " + level);
        }
        return id;
    }

    public static int getRefreshHour() {
        ensureLoaded();
        return refreshHour;
    }

    public static int getRefreshMinute() {
        ensureLoaded();
        return refreshMinute;
    }

    public static LevelConfig getLevel(int level) {
        ensureLoaded();
        LevelConfig cfg = levels.get(level);
        if (cfg == null) {
            throw new IllegalArgumentException("No configuration for level " + level);
        }
        return cfg;
    }

    private static void ensureLoaded() {
        if (!loaded) {
            throw new IllegalStateException("TidalLevelsConfig not loaded");
        }
    }
}
