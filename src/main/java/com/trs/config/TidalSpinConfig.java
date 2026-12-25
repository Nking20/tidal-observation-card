package com.trs.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class TidalSpinConfig {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static boolean loaded;
    private static final SidedConfig<Parsed> SNAPSHOTS = new SidedConfig<>();
    private static String configuredRawText = "";
    private static final List<Integer> DEFAULT_OBSERVE_GAINS = List.of(20, 28, 55, 85, 140);
    private static final List<Integer> DEFAULT_REDEEM_GAINS = List.of(35, 50, 95, 150, 250);
    private static final List<Integer> DEFAULT_ABANDON_GAINS = List.of(12, 18, 35, 55, 90);
    private static final List<Integer> DEFAULT_MODE_SYMBOL_COUNTS = List.of(5, 6, 7);
    private static final List<Integer> DEFAULT_MODE_STARTING_POINTS = List.of(36, 42, 50);
    private static final List<List<Integer>> DEFAULT_MODE_REWARD_LEVELS = List.of(
            List.of(0, 1, 1, 2, 2, 2, 2),
            List.of(0, 2, 2, 3, 3, 4, 4),
            List.of(0, 3, 3, 4, 5, 5, 5));

    private TidalSpinConfig() {}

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


    public static String getConfiguredRawText() {
        ensureLoaded();
        return configuredRawText;
    }

    public static void applySyncedRawText(String raw) {
        Parsed parsed = parseRaw(raw);
        SNAPSHOTS.setRemote(normalized(parsed));
    }

    public static void clearSynced() { SNAPSHOTS.clearRemote(); }

    private static Parsed active() { return SNAPSHOTS.get(ConfigScope.useRemoteView()); }

    public static Runnable prepareReload(Path configFile) {
        try {
            String raw = readOrCreateConfig(configFile);
            return prepareText(configFile, raw);
        } catch (IOException | RuntimeException invalid) {
            throw new IllegalStateException("Invalid " + configFile.getFileName() + ": " + invalid.getMessage(), invalid);
        }
    }

    static Runnable prepareText(Path configFile, String raw) {
        Parsed parsed = parseRaw(raw);
        return () -> install(configFile, raw, parsed);
    }

    private static void install(Path configFile, String raw, Parsed parsed) {
        SNAPSHOTS.setLocal(normalized(parsed));
        configuredRawText = raw;
        loaded = true;
        LOGGER.info("Loaded {}", configFile.getFileName());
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

    private static Parsed parseRaw(String raw) {
        JsonElement rootElement = JsonParser.parseString(ConfigJson5.toStrictJson(raw));
        if (!rootElement.isJsonObject()) {
            throw new IllegalStateException("tidal_spin config root must be an object");
        }
        JsonObject root = rootElement.getAsJsonObject();
        JsonObject entry = object(root, "entry");
        JsonObject points = object(root, "points");
        JsonObject costs = object(root, "costs");
        JsonObject progress = object(root, "progress");
        JsonObject modes = object(root, "modes");
        JsonObject difficulty = object(root, "difficulty");
        JsonObject orbRangeHint = object(root, "orb_range_hint");
        JsonObject moon = object(root, "moon_modifiers");
        int observeGainFallback = progress == null ? DEFAULT_OBSERVE_GAINS.get(0) : clampInt(integer(progress, "observe_gain", DEFAULT_OBSERVE_GAINS.get(0)), 0, 9999);
        int redeemGainFallback = progress == null ? DEFAULT_REDEEM_GAINS.get(0) : clampInt(integer(progress, "redeem_gain", DEFAULT_REDEEM_GAINS.get(0)), 0, 9999);
        int abandonGainFallback = progress == null ? DEFAULT_ABANDON_GAINS.get(0) : clampInt(integer(progress, "abandon_gain", DEFAULT_ABANDON_GAINS.get(0)), 0, 9999);
        int symbolCountFallback = difficulty == null ? 6 : clampInt(integer(difficulty, "symbol_count", 6), 3, 7);
        int basePointsFallback = clampInt(points == null ? 17 : integer(points, "base", 17), 0, 999);
        return new Parsed(
                bool(root, "enabled", true),
                entry == null || bool(entry, "creative_free", true),
                costs == null || bool(costs, "creative_free", true),
                costs == null || bool(costs, "orb_cost_enabled", true),
                progress == null ? 300 : clampInt(integer(progress, "stage1_max", 300), 1, 9999),
                progress == null ? 1200 : clampInt(integer(progress, "stage2_max", 1200), 1, 9999),
                progress == null ? 3600 : clampInt(integer(progress, "stage3_max", 3600), 1, 9999),
                progress == null ? DEFAULT_OBSERVE_GAINS : levelIntList(progress, "observe_gain_by_level", repeated(observeGainFallback)),
                progress == null ? DEFAULT_REDEEM_GAINS : levelIntList(progress, "redeem_gain_by_level", repeated(redeemGainFallback)),
                progress == null ? DEFAULT_ABANDON_GAINS : levelIntList(progress, "abandon_gain_by_level", repeated(abandonGainFallback)),
                modes == null ? 100 : clampInt(integer(modes, "shallow_cost", 100), 1, 9999),
                modes == null ? 400 : clampInt(integer(modes, "returning_cost", 400), 1, 9999),
                modes == null ? 1000 : clampInt(integer(modes, "deep_cost", 1000), 1, 9999),
                symbolCountFallback,
                modes == null ? DEFAULT_MODE_SYMBOL_COUNTS : modeIntList(modes, "symbol_count_by_mode", repeatedModes(symbolCountFallback), 3, 7),
                basePointsFallback,
                modes == null ? DEFAULT_MODE_STARTING_POINTS : modeIntList(modes, "starting_points_by_mode", repeatedModes(basePointsFallback), 0, 999),
                modes == null ? DEFAULT_MODE_REWARD_LEVELS : modeRewardLevelList(modes, "reward_levels_by_mode", DEFAULT_MODE_REWARD_LEVELS),
                clampInt(points == null ? 3 : integer(points, "full_moon_bonus", 3), 0, 999),
                moon == null || bool(moon, "enabled", true),
                costs == null ? List.of(1, 2, 4, 8) : intList(costs, "lock", List.of(1, 2, 4, 8)),
                costs == null ? List.of(5) : intList(costs, "full_refresh", List.of(5)),
                costs == null ? List.of(3, 5, 8) : intList(costs, "double", List.of(3, 5, 8)),
                costs == null ? List.of(4, 7, 11) : intList(costs, "triple", List.of(4, 7, 11)),
                costs == null ? List.of(3, 5, 8) : intList(costs, "drift", List.of(3, 5, 8)),
                orbRangeHint == null ? 65 : clampInt(integer(orbRangeHint, "chance_percent", 65), 0, 100)
        );
    }

    private static Parsed normalized(Parsed parsed) {
        return new Parsed(
                parsed.enabled(),
                parsed.creativeFreeEntry(),
                parsed.creativeFreeCosts(),
                parsed.orbCostEnabled(),
                parsed.stage1Max(),
                Math.max(parsed.stage1Max(), parsed.stage2Max()),
                Math.max(parsed.stage1Max(), Math.max(parsed.stage2Max(), parsed.stage3Max())),
                parsed.observeGainsByLevel(),
                parsed.redeemGainsByLevel(),
                parsed.abandonGainsByLevel(),
                parsed.shallowCost(),
                parsed.returningCost(),
                parsed.deepCost(),
                parsed.symbolCount(),
                parsed.modeSymbolCounts(),
                parsed.basePoints(),
                parsed.modeStartingPoints(),
                parsed.modeRewardLevels(),
                parsed.fullMoonBonusPoints(),
                parsed.moonModifiersEnabled(),
                parsed.lockCosts(),
                parsed.fullRefreshCosts(),
                parsed.doubleCosts(),
                parsed.tripleCosts(),
                parsed.driftCosts(),
                parsed.orbRangeHintChance()
        );
    }

    private static JsonObject object(JsonObject parent, String key) {
        if (!parent.has(key) || !parent.get(key).isJsonObject()) {
            return null;
        }
        return parent.getAsJsonObject(key);
    }

    private static boolean bool(JsonObject parent, String key, boolean fallback) {
        return parent.has(key) ? parent.get(key).getAsBoolean() : fallback;
    }

    private static int integer(JsonObject parent, String key, int fallback) {
        return parent.has(key) ? parent.get(key).getAsBigDecimal().intValueExact() : fallback;
    }


    private static List<Integer> intList(JsonObject parent, String key, List<Integer> fallback) {
        if (!parent.has(key)) {
            return fallback;
        }
        JsonElement element = parent.get(key);
        if (!element.isJsonArray()) {
            throw new IllegalStateException("tidal_spin costs." + key + " must be an array");
        }
        List<Integer> values = new ArrayList<>();
        for (JsonElement entry : element.getAsJsonArray()) {
            int value = entry.getAsBigDecimal().intValueExact();
            if (value < 0 || value > 999) {
                throw new IllegalStateException("tidal_spin costs." + key + " values must be between 0 and 999");
            }
            values.add(value);
        }
        if (values.isEmpty()) {
            throw new IllegalStateException("tidal_spin costs." + key + " cannot be empty");
        }
        return List.copyOf(values);
    }

    private static List<Integer> levelIntList(JsonObject parent, String key, List<Integer> fallback) {
        if (!parent.has(key)) {
            return fallback;
        }
        JsonElement element = parent.get(key);
        if (!element.isJsonArray()) {
            throw new IllegalStateException("tidal_spin progress." + key + " must be an array");
        }
        List<Integer> values = new ArrayList<>();
        for (JsonElement entry : element.getAsJsonArray()) {
            int value = entry.getAsBigDecimal().intValueExact();
            if (value < 0 || value > 9999) {
                throw new IllegalStateException("tidal_spin progress." + key + " values must be between 0 and 9999");
            }
            values.add(value);
        }
        if (values.size() != 5) {
            throw new IllegalStateException("tidal_spin progress." + key + " must contain exactly 5 values");
        }
        return List.copyOf(values);
    }

    private static List<Integer> repeated(int value) {
        return List.of(value, value, value, value, value);
    }

    private static List<Integer> repeatedModes(int value) {
        return List.of(value, value, value);
    }

    private static List<Integer> modeIntList(JsonObject parent, String key, List<Integer> fallback, int min, int max) {
        if (!parent.has(key)) {
            return fallback;
        }
        JsonElement element = parent.get(key);
        if (!element.isJsonArray()) {
            throw new IllegalStateException("tidal_spin modes." + key + " must be an array");
        }
        List<Integer> values = new ArrayList<>();
        for (JsonElement entry : element.getAsJsonArray()) {
            int value = entry.getAsBigDecimal().intValueExact();
            if (value < min || value > max) {
                throw new IllegalStateException("tidal_spin modes." + key + " values must be between " + min + " and " + max);
            }
            values.add(value);
        }
        if (values.size() != 3) {
            throw new IllegalStateException("tidal_spin modes." + key + " must contain exactly 3 values");
        }
        return List.copyOf(values);
    }

    private static List<List<Integer>> modeRewardLevelList(JsonObject parent, String key, List<List<Integer>> fallback) {
        if (!parent.has(key)) {
            return fallback;
        }
        JsonElement element = parent.get(key);
        if (!element.isJsonArray()) {
            throw new IllegalStateException("tidal_spin modes." + key + " must be an array");
        }
        List<List<Integer>> modes = new ArrayList<>();
        for (JsonElement modeElement : element.getAsJsonArray()) {
            if (!modeElement.isJsonArray()) {
                throw new IllegalStateException("tidal_spin modes." + key + " entries must be arrays");
            }
            List<Integer> values = new ArrayList<>();
            for (JsonElement entry : modeElement.getAsJsonArray()) {
                int value = entry.getAsBigDecimal().intValueExact();
                if (value < 0 || value > 5) {
                    throw new IllegalStateException("tidal_spin modes." + key + " values must be between 0 and 5");
                }
                values.add(value);
            }
            if (values.size() != 7 || values.get(0) != 0) {
                throw new IllegalStateException("tidal_spin modes." + key + " entries must contain 7 values and start with 0");
            }
            modes.add(List.copyOf(values));
        }
        if (modes.size() != 3) {
            throw new IllegalStateException("tidal_spin modes." + key + " must contain exactly 3 mode entries");
        }
        return List.copyOf(modes);
    }

    private static int sequenceCost(List<Integer> values, int useIndex) {
        int index = Math.max(0, Math.min(useIndex, values.size() - 1));
        return values.get(index);
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }


    private static void ensureLoaded() {
        if (!loaded) {
            throw new IllegalStateException("TidalSpinConfig not loaded");
        }
    }

    public static boolean enabled() {
        ensureLoaded();
        return active().enabled();
    }

    public static boolean creativeFreeEntry() {
        ensureLoaded();
        return active().creativeFreeEntry();
    }

    public static boolean creativeFreeCosts() {
        ensureLoaded();
        return active().creativeFreeCosts();
    }

    public static int maxTideValue() {
        ensureLoaded();
        return active().stage3Max();
    }

    public static int stage1Max() {
        ensureLoaded();
        return active().stage1Max();
    }

    public static int stage2Max() {
        ensureLoaded();
        return active().stage2Max();
    }

    public static int stage3Max() {
        ensureLoaded();
        return active().stage3Max();
    }

    public static int gainForAction(String action) {
        return gainForAction(action, 1);
    }

    public static int gainForAction(String action, int level) {
        ensureLoaded();
        return switch (action) {
            case "redeem" -> gainForLevel(active().redeemGainsByLevel(), level);
            case "abandon" -> gainForLevel(active().abandonGainsByLevel(), level);
            default -> gainForLevel(active().observeGainsByLevel(), level);
        };
    }

    private static int gainForLevel(List<Integer> values, int level) {
        int index = Math.max(0, Math.min(4, level - 1));
        return values.get(index);
    }

    public static int stageCapForLevel(int level) {
        ensureLoaded();
        if (level >= 5) {
            return active().stage3Max();
        }
        if (level >= 3) {
            return active().stage2Max();
        }
        return active().stage1Max();
    }

    public static int modeCost(int mode) {
        ensureLoaded();
        return switch (mode) {
            case 2 -> active().returningCost();
            case 3 -> active().deepCost();
            default -> active().shallowCost();
        };
    }

    public static int modeRequiredTideValue(int mode) {
        ensureLoaded();
        return switch (mode) {
            case 2 -> Math.max(active().returningCost(), active().stage1Max() + 1);
            case 3 -> Math.max(active().deepCost(), active().stage2Max() + 1);
            default -> active().shallowCost();
        };
    }

    public static boolean canStartMode(int mode, int tideValue) {
        ensureLoaded();
        return switch (mode) {
            case 2 -> tideValue > active().stage1Max() && tideValue >= active().returningCost();
            case 3 -> tideValue > active().stage2Max() && tideValue >= active().deepCost();
            default -> tideValue >= active().shallowCost();
        };
    }

    public static int symbolCount() {
        ensureLoaded();
        return active().symbolCount();
    }

    public static int symbolCount(int mode) {
        ensureLoaded();
        return modeValue(active().modeSymbolCounts(), mode);
    }

    public static int startingPoints(int moonPhase) {
        return startingPoints(1, moonPhase);
    }

    public static int startingPoints(int mode, int moonPhase) {
        ensureLoaded();
        return modeValue(active().modeStartingPoints(), mode) + (active().moonModifiersEnabled() && moonPhase == 0 ? active().fullMoonBonusPoints() : 0);
    }

    public static int startingPointsForMode(int mode) {
        ensureLoaded();
        return modeValue(active().modeStartingPoints(), mode);
    }

    public static int rewardLevel(int mode, int hand) {
        ensureLoaded();
        int modeIndex = modeIndex(mode);
        int handIndex = Math.max(0, Math.min(6, hand));
        return active().modeRewardLevels().get(modeIndex).get(handIndex);
    }

    private static int modeValue(List<Integer> values, int mode) {
        return values.get(modeIndex(mode));
    }

    private static int modeIndex(int mode) {
        return Math.max(0, Math.min(2, mode - 1));
    }

    public static int lockCost(int lockedCount, int lockActions, int moonPhase) {
        ensureLoaded();
        int base = sequenceCost(active().lockCosts(), lockedCount);
        if (active().moonModifiersEnabled() && moonPhase == 2 && lockActions == 0) {
            return 0;
        }
        if (active().moonModifiersEnabled() && moonPhase == 2 && lockedCount >= 2) {
            return Math.max(0, base + 1);
        }
        return base;
    }

    public static int orbCost(int op, int fullRefreshUses, int doubleUses, int tripleUses, int driftUses, int moonPhase) {
        ensureLoaded();
        if (!active().orbCostEnabled()) {
            return 0;
        }
        long cost = switch (op) {
            case 0 -> sequenceCost(active().fullRefreshCosts(), 0);
            case 1 -> sequenceCost(active().doubleCosts(), 0) + (long) doubleUses;
            case 2 -> sequenceCost(active().tripleCosts(), 0) + (long) tripleUses;
            case 3 -> sequenceCost(active().driftCosts(), 0) + (long) driftUses;
            case 4 -> 0;
            default -> 999;
        };
        if (active().moonModifiersEnabled()) {
            if (op == 1 && moonPhase == 4) cost--;
            if (op == 2 && moonPhase == 4) cost++;
            if (op == 2 && moonPhase == 7) cost--;
            if (op == 3 && moonPhase == 5) cost--;
        }
        return (int) Math.max(0L, Math.min(cost, Integer.MAX_VALUE));
    }

    public static int orbRangeHintChance() {
        ensureLoaded();
        return active().orbRangeHintChance();
    }

    private static String defaultConfigText() {
        return """
                {
                  // Whether Tide Spin is available from observed white cards.
                  "enabled": true,

                  "entry": {
                    // Creative bypass for independent Tide Spin.
                    "creative_free": true
                  },

                  "progress": {
                    // One shared Tide value. Low levels can only fill the first stage,
                    // mid levels can fill the second stage, and level V can fill all stages.
                    "stage1_max": 300,
                    "stage2_max": 1200,
                    "stage3_max": 3600,

                    // Gains are level I-V. Batch observe applies per opened card.
                    // Legacy single-value observe_gain / redeem_gain / abandon_gain still work if these arrays are omitted.
                    "observe_gain_by_level": [20, 28, 55, 85, 140],
                    "redeem_gain_by_level": [35, 50, 95, 150, 250],
                    "abandon_gain_by_level": [12, 18, 35, 55, 90]
                  },

                  "modes": {
                    // Independent Tide Spin mode costs paid from the shared Tide value.
                    "shallow_cost": 100,
                    "returning_cost": 400,
                    "deep_cost": 1000,

                    // Per mode: shallow, returning, deep.
                    // Shallow is easier and more controllable; deep is harder but reaches higher reward levels.
                    "symbol_count_by_mode": [5, 6, 7],
                    "starting_points_by_mode": [36, 42, 50],

                    // Per mode, indexed by hand result: none, one pair, two pair, three, full house, four, five.
                    "reward_levels_by_mode": [
                      [0, 1, 1, 2, 2, 2, 2],
                      [0, 2, 2, 3, 3, 4, 4],
                      [0, 3, 3, 4, 5, 5, 5]
                    ]
                  },

                  "difficulty": {
                    // Fewer symbols make pairs and multiples easier during testing. Valid range: 3-7.
                    "symbol_count": 6
                  },

                  "points": {
                    // Base tide points available after entering Tide Spin.
                    "base": 17,

                    // Extra starting tide points during full moon.
                    "full_moon_bonus": 3
                  },

                  "costs": {
                    // Creative players ignore lock and micro-adjustment tide point costs.
                    "creative_free": true,

                    // If false, micro-adjustments cost 0 tide points in survival.
                    "orb_cost_enabled": true,

                    // Lock uses sequence rule: [1, 2, 3] means use 1, then 2, then 3 forever.
                    // Full refresh always uses the first value. Double/triple/drift use the first value as base and then +1 per use in the same spin.
                    "lock": [1, 2, 4, 8],
                    "full_refresh": [5],
                    "double": [3],
                    "triple": [4],
                    "drift": [3]
                  },

                  "orb_range_hint": {
                    // Chance that Double / Triple / Drift displays its exact affected slots.
                    // Hidden ranges are still fixed server-side, but the UI shows ?-?.
                    "chance_percent": 65
                  },

                  "moon_modifiers": {
                    // Keeps the current moon-phase bonuses and penalties.
                    "enabled": true
                  }
                }
                """;
    }

    private record Parsed(
            boolean enabled,
            boolean creativeFreeEntry,
            boolean creativeFreeCosts,
            boolean orbCostEnabled,
            int stage1Max,
            int stage2Max,
            int stage3Max,
            List<Integer> observeGainsByLevel,
            List<Integer> redeemGainsByLevel,
            List<Integer> abandonGainsByLevel,
            int shallowCost,
            int returningCost,
            int deepCost,
            int symbolCount,
            List<Integer> modeSymbolCounts,
            int basePoints,
            List<Integer> modeStartingPoints,
            List<List<Integer>> modeRewardLevels,
            int fullMoonBonusPoints,
            boolean moonModifiersEnabled,
            List<Integer> lockCosts,
            List<Integer> fullRefreshCosts,
            List<Integer> doubleCosts,
            List<Integer> tripleCosts,
            List<Integer> driftCosts,
            int orbRangeHintChance
    ) {}
}
