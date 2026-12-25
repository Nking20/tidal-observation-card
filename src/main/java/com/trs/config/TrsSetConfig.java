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
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Miscellaneous TRS settings that control UI presentation, broadcasts and
 * creative-mode behaviour. Reads both JSON and JSON5-style configs.
 */
public final class TrsSetConfig {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DEFAULT_PRESET = "classic";
    private static final long[] DEFAULT_OBSERVE_DRAW_DURATIONS = new long[]{3200L, 3200L, 3200L, 3200L, 3200L};

    private static final Map<String, Map<Integer, Integer>> PRESETS = createPresets();

    private static Path loadedPath;
    private static boolean loaded;
    private static final SidedConfig<State> SNAPSHOTS = new SidedConfig<>();
    private static String configuredRawText = "";

    private static String levelColorMode = "preset";
    private static String levelColorPreset = DEFAULT_PRESET;
    private static final Map<Integer, Integer> customLevelColors = new HashMap<>();
    private static final Map<String, Boolean> applyLevelColorsTo = defaultApplyTargets();
    private static boolean enableFlipAnimation = true;
    private static long flipAnimationDurationMs = 420L;
    private static final Feedback DEFAULT_FEEDBACK = new Feedback(1.0F, 1050, 2200, true);
    private static Feedback feedback = DEFAULT_FEEDBACK;

    private static boolean enableDailyRefreshMessage = true;
    private static boolean enableForcedRefreshMessage = true;
    private static boolean broadcastWithoutCard = false;

    private static boolean creativeFreeObserve = true;
    private static boolean creativeFreeRedeem = true;
    private static boolean grantStarterCardOnFirstJoin = true;
    private static boolean observeDrawEnabled = true;
    private static boolean observeDrawSkipKeyEnabled = true;
    private static final Map<Integer, Long> observeDrawDurationMsByLevel = defaultObserveDrawDurations();
    private static List<Integer> visibleLevelSlots = defaultVisibleLevelSlots();
    private static int cardPages = 1;
    private static String observeMode = "manual";
    private static List<Integer> randomSingleWeights = List.of(45, 28, 16, 8, 3);
    private static int blindLevelCostLevel = 3;
    private static List<Integer> blindLevelWeights = List.of(20, 25, 30, 18, 7);
    private static int preserveLimitPerRefresh = 2;
    private static List<Integer> preserveCostsByLevel = List.of(20, 35, 60, 100, 160);
    private static boolean passiveObserveEnabled = true;
    private static long passiveObserveIntervalMinutes = 60L;
    private static int passiveObserveCountMin = 1;
    private static int passiveObserveCountMax = 2;
    private static int passiveObserveMaxLevel = 2;
    private static int passiveObserveHigherLevelChancePercent = 20;
    private static int passiveObserveLimitPerRefresh = 4;
    private static String refreshMode = "world_daily";
    private static int refreshHour = 7;
    private static int refreshMinute = 0;
    private static long refreshIntervalMinutes = 2880L;
    private static int historyLimit = 30;

    private record State(
            Path loadedPath,
            boolean loaded,
            String configuredRawText,
            String levelColorMode,
            String levelColorPreset,
            Map<Integer, Integer> customLevelColors,
            Map<String, Boolean> applyLevelColorsTo,
            boolean enableFlipAnimation,
            long flipAnimationDurationMs,
            Feedback feedback,
            boolean enableDailyRefreshMessage,
            boolean enableForcedRefreshMessage,
            boolean broadcastWithoutCard,
            boolean creativeFreeObserve,
            boolean creativeFreeRedeem,
            boolean grantStarterCardOnFirstJoin,
            boolean observeDrawEnabled,
            boolean observeDrawSkipKeyEnabled,
            Map<Integer, Long> observeDrawDurationMsByLevel,
            List<Integer> visibleLevelSlots,
            int cardPages,
            String observeMode,
            List<Integer> randomSingleWeights,
            int blindLevelCostLevel,
            List<Integer> blindLevelWeights,
            int preserveLimitPerRefresh,
            List<Integer> preserveCostsByLevel,
            boolean passiveObserveEnabled,
            long passiveObserveIntervalMinutes,
            int passiveObserveCountMin,
            int passiveObserveCountMax,
            int passiveObserveMaxLevel,
            int passiveObserveHigherLevelChancePercent,
            int passiveObserveLimitPerRefresh,
            String refreshMode,
            int refreshHour,
            int refreshMinute,
            long refreshIntervalMinutes,
            int historyLimit
    ) {}

    public record Feedback(float soundVolume, int spinDurationMs, int drawResultHoldMs, boolean microAnimations) {}

    private TrsSetConfig() {}

    public static synchronized void load(Path configFile) {
        if (loaded && configFile.equals(loadedPath)) return;
        try {
            prepareReload(configFile).run();
        } catch (RuntimeException invalid) {
            LOGGER.error("Invalid TRS configuration {}; using defaults", configFile, invalid);
            install(configFile, parseState(ConfigJson5.formatDefault(configFile, defaultConfigText())));
        }
    }

    private static void parseConfigText(String raw) {
        resetToDefaults();
        JsonElement rootElement = JsonParser.parseString(ConfigJson5.toStrictJson(raw));
        if (!rootElement.isJsonObject()) {
            throw new IllegalStateException("trsset config root must be an object");
        }
        JsonObject root = rootElement.getAsJsonObject();

        JsonObject feedbackConfig = getObject(root, "feedback");
        if (feedbackConfig != null) {
            float volume = feedbackConfig.has("sound_volume")
                    ? feedbackConfig.get("sound_volume").getAsFloat() : DEFAULT_FEEDBACK.soundVolume();
            if (!Float.isFinite(volume) || volume < 0.0F || volume > 1.0F) {
                throw new IllegalArgumentException("feedback.sound_volume must be between 0 and 1");
            }
            feedback = new Feedback(volume,
                    checkedInt(feedbackConfig, "spin_duration_ms", DEFAULT_FEEDBACK.spinDurationMs(), 0, 4000),
                    checkedInt(feedbackConfig, "draw_result_hold_ms", DEFAULT_FEEDBACK.drawResultHoldMs(), 0, 5000),
                    getBoolean(feedbackConfig, "micro_animations", DEFAULT_FEEDBACK.microAnimations()));
        }

        JsonObject ui = getObject(root, "ui");
        if (ui != null) {
            levelColorMode = normalizeMode(getString(ui, "level_color_mode", levelColorMode));
            levelColorPreset = normalizePreset(getString(ui, "level_color_preset", levelColorPreset));
            JsonObject custom = getObject(ui, "custom_level_colors");
            if (custom != null) {
                for (int level = 1; level <= 5; level++) {
                    String rawColor = getString(custom, Integer.toString(level), null);
                    if (rawColor != null) {
                        customLevelColors.put(level, parseHexColor(rawColor, customLevelColors.get(level)));
                    }
                }
            }
            JsonObject apply = getObject(ui, "apply_level_colors_to");
            if (apply != null) {
                for (String key : List.copyOf(applyLevelColorsTo.keySet())) {
                    if (apply.has(key)) {
                        applyLevelColorsTo.put(key, apply.get(key).getAsBoolean());
                    }
                }
            }
            enableFlipAnimation = getBoolean(ui, "enable_flip_animation", enableFlipAnimation);
            flipAnimationDurationMs = clampLong(getLong(ui, "flip_animation_duration_ms", flipAnimationDurationMs), 0L, 10_000L);
            if (ui.has("visible_level_slots")) {
                visibleLevelSlots = parseVisibleLevelSlots(ui.get("visible_level_slots"));
            }
        }

        JsonObject cards = getObject(root, "cards");
        if (cards != null) {
            cardPages = checkedInt(cards, "page_count", cardPages, 1, 9);
            observeMode = normalizeObserveMode(getString(cards, "observe_mode", observeMode));
            JsonObject randomSingle = getObject(cards, "random_single");
            if (randomSingle != null && randomSingle.has("weights")) {
                randomSingleWeights = parseRandomSingleWeights(randomSingle.get("weights"));
            }
            JsonObject blindLevel = getObject(cards, "blind_level");
            if (blindLevel != null) {
                blindLevelCostLevel = clampInt(getInt(blindLevel, "cost_level", blindLevelCostLevel), 1, 5);
                if (blindLevel.has("weights")) {
                    blindLevelWeights = parseLevelWeights(blindLevel.get("weights"), "cards.blind_level.weights");
                }
            }
            JsonObject preserve = getObject(cards, "preserve");
            if (preserve != null) {
                preserveLimitPerRefresh = clampInt(getInt(preserve, "limit_per_refresh", preserveLimitPerRefresh), 0, 99);
                if (preserve.has("cost_by_level")) {
                    preserveCostsByLevel = parseNonNegativeLevelValues(preserve.get("cost_by_level"), "cards.preserve.cost_by_level");
                }
            }
            JsonObject passiveObserve = getObject(cards, "passive_observe");
            if (passiveObserve != null) {
                passiveObserveEnabled = getBoolean(passiveObserve, "enabled", passiveObserveEnabled);
                passiveObserveIntervalMinutes = clampLong(getLong(passiveObserve, "interval_minutes", passiveObserveIntervalMinutes), 1L, 30L * 24L * 60L);
                passiveObserveCountMin = clampInt(getInt(passiveObserve, "count_min", passiveObserveCountMin), 1, 108);
                passiveObserveCountMax = clampInt(getInt(passiveObserve, "count_max", passiveObserveCountMax), passiveObserveCountMin, 108);
                passiveObserveMaxLevel = clampInt(getInt(passiveObserve, "max_level", passiveObserveMaxLevel), 1, 5);
                passiveObserveHigherLevelChancePercent = clampInt(getInt(passiveObserve, "higher_level_chance_percent", passiveObserveHigherLevelChancePercent), 0, 100);
                passiveObserveLimitPerRefresh = clampInt(getInt(passiveObserve, "limit_per_refresh", passiveObserveLimitPerRefresh), 0, 108);
            }
        }

        JsonObject refresh = getObject(root, "refresh");
        if (refresh != null) {
            refreshMode = normalizeRefreshMode(getString(refresh, "mode", refreshMode));
            refreshHour = clampInt(getInt(refresh, "hour", refreshHour), 0, 23);
            refreshMinute = clampInt(getInt(refresh, "minute", refreshMinute), 0, 59);
            refreshIntervalMinutes = checkedInt(refresh, "interval_minutes", (int) refreshIntervalMinutes, 1, 30 * 24 * 60);
        }

        JsonObject history = getObject(root, "history");
        if (history != null) {
            historyLimit = clampInt(getInt(history, "limit", historyLimit), 0, 100);
        }

        JsonObject broadcast = getObject(root, "broadcast");
        if (broadcast != null) {
            enableDailyRefreshMessage = getBoolean(broadcast, "enable_daily_refresh_message", enableDailyRefreshMessage);
            enableForcedRefreshMessage = getBoolean(broadcast, "enable_forced_refresh_message", enableForcedRefreshMessage);
            broadcastWithoutCard = getBoolean(broadcast, "broadcast_without_card", broadcastWithoutCard);
        }

        JsonObject misc = getObject(root, "misc");
        if (misc != null) {
            creativeFreeObserve = getBoolean(misc, "creative_free_observe", creativeFreeObserve);
            creativeFreeRedeem = getBoolean(misc, "creative_free_redeem", creativeFreeRedeem);
            grantStarterCardOnFirstJoin = getBoolean(misc, "grant_starter_card_on_first_join", grantStarterCardOnFirstJoin);
        }

        JsonObject observeDraw = getObject(root, "observe_draw");
        if (observeDraw != null) {
            observeDrawEnabled = getBoolean(observeDraw, "enabled", observeDrawEnabled);
            observeDrawSkipKeyEnabled = getBoolean(observeDraw, "skip_key_enabled", observeDrawSkipKeyEnabled);
            JsonObject durations = getObject(observeDraw, "duration_ms_by_level");
            if (durations != null) {
                for (int level = 1; level <= 5; level++) {
                    if (durations.has(Integer.toString(level))) {
                        long duration = durations.get(Integer.toString(level)).getAsBigDecimal().longValueExact();
                        observeDrawDurationMsByLevel.put(level, clampLong(duration, 250L, 30_000L));
                    }
                }
            }
        }

    }

    public static String getConfiguredRawText() {
        ensureLoaded();
        return configuredRawText;
    }

    public static synchronized void applySyncedRawText(String raw) {
        State before = captureState();
        try {
            parseConfigText(raw);
            SNAPSHOTS.setRemote(captureState());
        } finally {
            restoreState(before);
        }
    }

    public static void clearSynced() { SNAPSHOTS.clearRemote(); }

    private static State activeState() { return SNAPSHOTS.get(ConfigScope.useRemoteView()); }

    public static synchronized void reload(Path configFile) {
        prepareReload(configFile).run();
    }

    public static synchronized Runnable prepareReload(Path configFile) {
        try {
            return prepareText(configFile, readOrCreateConfig(configFile));
        } catch (IOException | RuntimeException invalid) {
            throw new IllegalStateException("Invalid " + configFile.getFileName() + ": " + invalid.getMessage(), invalid);
        }
    }

    static synchronized Runnable prepareText(Path configFile, String raw) {
        State staged = parseState(raw);
        return () -> install(configFile, staged);
    }

    private static State parseState(String raw) {
        State before = captureState();
        try {
            parseConfigText(raw);
            configuredRawText = raw;
            return captureState();
        } finally {
            restoreState(before);
        }
    }

    private static synchronized void install(Path path, State state) {
        restoreState(state);
        loaded = true;
        loadedPath = path;
        SNAPSHOTS.setLocal(captureState());
        LOGGER.info("Loaded {}", path.getFileName());
    }

    public static synchronized void setObserveModeAndSave(Path configFile, String mode) {
        String normalized = normalizeObserveMode(mode);
        if (!isValidObserveMode(normalized)) {
            throw new IllegalArgumentException("Unsupported observe mode: " + mode);
        }
        try {
            String raw = readOrCreateConfig(configFile);
            String updated;
            if (ConfigJson5.isJsonFile(configFile)) {
                JsonObject root = JsonParser.parseString(ConfigJson5.toStrictJson(raw)).getAsJsonObject();
                JsonObject cards = getObject(root, "cards");
                if (cards == null) {
                    cards = new JsonObject();
                    root.add("cards", cards);
                }
                cards.addProperty("observe_mode", normalized);
                updated = ConfigJson5.formatJson(root);
            } else {
                Pattern pattern = Pattern.compile("(\"observe_mode\"\\s*:\\s*\")([^\"]*)(\")");
                Matcher matcher = pattern.matcher(raw);
                if (!matcher.find()) {
                    throw new IllegalStateException("cards.observe_mode was not found in the settings file");
                }
                updated = matcher.replaceFirst(Matcher.quoteReplacement(matcher.group(1) + normalized + matcher.group(3)));
            }
            State staged = parseState(updated);
            writeConfig(configFile, updated);
            install(configFile, staged);
        } catch (IOException e) {
            throw new RuntimeException("Failed to write " + configFile.getFileName(), e);
        }
    }

    private static void writeConfig(Path path, String text) throws IOException {
        Path temporary = Files.createTempFile(path.toAbsolutePath().getParent(), "trsset-", ".tmp");
        try {
            Files.writeString(temporary, text, StandardCharsets.UTF_8);
            Files.move(temporary, path, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void ensureLoaded() {
        if (!loaded) {
            throw new IllegalStateException("TrsSetConfig not loaded");
        }
    }

    private static String readOrCreateConfig(Path configFile) throws IOException {
        if (configFile.getParent() != null) {
            Files.createDirectories(configFile.getParent());
        }
        if (!Files.exists(configFile)) {
            Files.writeString(configFile, ConfigJson5.formatDefault(configFile, defaultConfigText()), StandardCharsets.UTF_8);
        }
        String raw = Files.readString(configFile, StandardCharsets.UTF_8);
        String migrated;
        if (ConfigJson5.isJsonFile(configFile)) {
            migrated = migrateJsonSettings(raw);
        } else {
            migrated = addPassiveObserveConfigIfMissing(addPreserveConfigIfMissing(raw));
        }
        if (!migrated.equals(raw)) {
            parseState(migrated);
            writeConfig(configFile, migrated);
            LOGGER.info("Added missing card settings to {}", configFile.getFileName());
        }
        return migrated;
    }

    private static String migrateJsonSettings(String raw) {
        JsonElement parsed = JsonParser.parseString(ConfigJson5.toStrictJson(raw));
        if (!parsed.isJsonObject()) return raw;
        JsonObject cards = getObject(parsed.getAsJsonObject(), "cards");
        if (cards == null || (cards.has("preserve") && cards.has("passive_observe"))) return raw;
        JsonObject defaults = JsonParser.parseString(ConfigJson5.toStrictJson(defaultConfigText()))
                .getAsJsonObject().getAsJsonObject("cards");
        for (String key : List.of("preserve", "passive_observe")) {
            if (!cards.has(key)) cards.add(key, defaults.get(key));
        }
        return ConfigJson5.formatJson(parsed);
    }

    private static String addPreserveConfigIfMissing(String raw) {
        String strict = ConfigJson5.toStrictJson(raw);
        try {
            JsonElement root = JsonParser.parseString(strict);
            JsonObject cards = root.isJsonObject() ? getObject(root.getAsJsonObject(), "cards") : null;
            if (cards == null || cards.has("preserve")) {
                return raw;
            }
        } catch (RuntimeException ex) {
            return raw;
        }

        Matcher matcher = Pattern.compile("\\\"cards\\\"\\s*:\\s*\\{").matcher(raw);
        if (!matcher.find()) {
            return raw;
        }
        int close = findMatchingObjectBrace(raw, matcher.end() - 1);
        if (close < 0) {
            return raw;
        }
        String addition = """
                ,

                    "preserve": {
                      // Number of white cards a player may preserve during each refresh cycle. Set to 0 to disable.
                      "limit_per_refresh": 2,

                      // Tide value consumed when preserving levels I-V.
                      "cost_by_level": [20, 35, 60, 100, 160]
                    }
                """;
        return raw.substring(0, close) + addition + raw.substring(close);
    }

    private static String addPassiveObserveConfigIfMissing(String raw) {
        String strict = ConfigJson5.toStrictJson(raw);
        try {
            JsonElement root = JsonParser.parseString(strict);
            JsonObject cards = root.isJsonObject() ? getObject(root.getAsJsonObject(), "cards") : null;
            if (cards == null || cards.has("passive_observe")) {
                return raw;
            }
        } catch (RuntimeException ex) {
            return raw;
        }

        Matcher matcher = Pattern.compile("\\\"cards\\\"\\s*:\\s*\\{").matcher(raw);
        if (!matcher.find()) {
            return raw;
        }
        int close = findMatchingObjectBrace(raw, matcher.end() - 1);
        if (close < 0) {
            return raw;
        }
        String addition = """
                ,

                    "passive_observe": {
                      // Reveal low-level gray cards after accumulated online play time.
                      "enabled": true,
                      "interval_minutes": 60,
                      "count_min": 1,
                      "count_max": 2,
                      "max_level": 2,
                      "higher_level_chance_percent": 20,
                      "limit_per_refresh": 4
                    }
                """;
        return raw.substring(0, close) + addition + raw.substring(close);
    }

    private static int findMatchingObjectBrace(String raw, int openIndex) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        boolean lineComment = false;
        boolean blockComment = false;
        for (int i = openIndex; i < raw.length(); i++) {
            char current = raw.charAt(i);
            char next = i + 1 < raw.length() ? raw.charAt(i + 1) : '\0';
            if (lineComment) {
                if (current == '\n' || current == '\r') lineComment = false;
                continue;
            }
            if (blockComment) {
                if (current == '*' && next == '/') {
                    blockComment = false;
                    i++;
                }
                continue;
            }
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (current == '\\') {
                    escaped = true;
                } else if (current == '"') {
                    inString = false;
                }
                continue;
            }
            if (current == '/' && next == '/') {
                lineComment = true;
                i++;
            } else if (current == '/' && next == '*') {
                blockComment = true;
                i++;
            } else if (current == '"') {
                inString = true;
            } else if (current == '{') {
                depth++;
            } else if (current == '}' && --depth == 0) {
                return i;
            }
        }
        return -1;
    }


    private static State captureState() {
        return new State(
                loadedPath,
                loaded,
                configuredRawText,
                levelColorMode,
                levelColorPreset,
                new HashMap<>(customLevelColors),
                new HashMap<>(applyLevelColorsTo),
                enableFlipAnimation,
                flipAnimationDurationMs,
                feedback,
                enableDailyRefreshMessage,
                enableForcedRefreshMessage,
                broadcastWithoutCard,
                creativeFreeObserve,
                creativeFreeRedeem,
                grantStarterCardOnFirstJoin,
                observeDrawEnabled,
                observeDrawSkipKeyEnabled,
                new HashMap<>(observeDrawDurationMsByLevel),
                List.copyOf(visibleLevelSlots),
                cardPages,
                observeMode,
                List.copyOf(randomSingleWeights),
                blindLevelCostLevel,
                List.copyOf(blindLevelWeights),
                preserveLimitPerRefresh,
                List.copyOf(preserveCostsByLevel),
                passiveObserveEnabled,
                passiveObserveIntervalMinutes,
                passiveObserveCountMin,
                passiveObserveCountMax,
                passiveObserveMaxLevel,
                passiveObserveHigherLevelChancePercent,
                passiveObserveLimitPerRefresh,
                refreshMode,
                refreshHour,
                refreshMinute,
                refreshIntervalMinutes,
                historyLimit
        );
    }

    private static void restoreState(State state) {
        loadedPath = state.loadedPath();
        loaded = state.loaded();
        configuredRawText = state.configuredRawText();
        levelColorMode = state.levelColorMode();
        levelColorPreset = state.levelColorPreset();
        customLevelColors.clear();
        customLevelColors.putAll(state.customLevelColors());
        applyLevelColorsTo.clear();
        applyLevelColorsTo.putAll(state.applyLevelColorsTo());
        enableFlipAnimation = state.enableFlipAnimation();
        flipAnimationDurationMs = state.flipAnimationDurationMs();
        feedback = state.feedback();
        enableDailyRefreshMessage = state.enableDailyRefreshMessage();
        enableForcedRefreshMessage = state.enableForcedRefreshMessage();
        broadcastWithoutCard = state.broadcastWithoutCard();
        creativeFreeObserve = state.creativeFreeObserve();
        creativeFreeRedeem = state.creativeFreeRedeem();
        grantStarterCardOnFirstJoin = state.grantStarterCardOnFirstJoin();
        observeDrawEnabled = state.observeDrawEnabled();
        observeDrawSkipKeyEnabled = state.observeDrawSkipKeyEnabled();
        observeDrawDurationMsByLevel.clear();
        observeDrawDurationMsByLevel.putAll(state.observeDrawDurationMsByLevel());
        visibleLevelSlots = state.visibleLevelSlots();
        cardPages = state.cardPages();
        observeMode = state.observeMode();
        randomSingleWeights = state.randomSingleWeights();
        blindLevelCostLevel = state.blindLevelCostLevel();
        blindLevelWeights = state.blindLevelWeights();
        preserveLimitPerRefresh = state.preserveLimitPerRefresh();
        preserveCostsByLevel = state.preserveCostsByLevel();
        passiveObserveEnabled = state.passiveObserveEnabled();
        passiveObserveIntervalMinutes = state.passiveObserveIntervalMinutes();
        passiveObserveCountMin = state.passiveObserveCountMin();
        passiveObserveCountMax = state.passiveObserveCountMax();
        passiveObserveMaxLevel = state.passiveObserveMaxLevel();
        passiveObserveHigherLevelChancePercent = state.passiveObserveHigherLevelChancePercent();
        passiveObserveLimitPerRefresh = state.passiveObserveLimitPerRefresh();
        refreshMode = state.refreshMode();
        refreshHour = state.refreshHour();
        refreshMinute = state.refreshMinute();
        refreshIntervalMinutes = state.refreshIntervalMinutes();
        historyLimit = state.historyLimit();
    }

    private static void resetToDefaults() {
        levelColorMode = "preset";
        levelColorPreset = DEFAULT_PRESET;
        customLevelColors.clear();
        customLevelColors.putAll(defaultCustomColors());
        applyLevelColorsTo.clear();
        applyLevelColorsTo.putAll(defaultApplyTargets());
        enableFlipAnimation = true;
        flipAnimationDurationMs = 420L;
        feedback = DEFAULT_FEEDBACK;
        enableDailyRefreshMessage = true;
        enableForcedRefreshMessage = true;
        broadcastWithoutCard = false;
        creativeFreeObserve = true;
        creativeFreeRedeem = true;
        grantStarterCardOnFirstJoin = true;
        observeDrawEnabled = true;
        observeDrawSkipKeyEnabled = true;
        observeDrawDurationMsByLevel.clear();
        observeDrawDurationMsByLevel.putAll(defaultObserveDrawDurations());
        visibleLevelSlots = defaultVisibleLevelSlots();
        cardPages = 1;
        observeMode = "manual";
        randomSingleWeights = List.of(45, 28, 16, 8, 3);
        blindLevelCostLevel = 3;
        blindLevelWeights = List.of(20, 25, 30, 18, 7);
        preserveLimitPerRefresh = 2;
        preserveCostsByLevel = List.of(20, 35, 60, 100, 160);
        passiveObserveEnabled = true;
        passiveObserveIntervalMinutes = 60L;
        passiveObserveCountMin = 1;
        passiveObserveCountMax = 2;
        passiveObserveMaxLevel = 2;
        passiveObserveHigherLevelChancePercent = 20;
        passiveObserveLimitPerRefresh = 4;
        refreshMode = "world_daily";
        refreshHour = 7;
        refreshMinute = 0;
        refreshIntervalMinutes = 2880L;
        historyLimit = 30;
    }

    private static List<Integer> parseVisibleLevelSlots(JsonElement element) {
        if (element == null || !element.isJsonArray()) {
            throw new IllegalStateException("ui.visible_level_slots must be an array");
        }
        List<Integer> values = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (JsonElement entry : element.getAsJsonArray()) {
            int value = entry.getAsBigDecimal().intValueExact();
            if (value < 1 || value > 5) {
                throw new IllegalStateException("ui.visible_level_slots values must be between 1 and 5");
            }
            if (!seen.add(value)) {
                throw new IllegalStateException("ui.visible_level_slots cannot contain duplicate level " + value);
            }
            values.add(value);
        }
        if (values.isEmpty() || values.size() > 5) {
            throw new IllegalStateException("ui.visible_level_slots size must be between 1 and 5");
        }
        return Collections.unmodifiableList(values);
    }

    private static String normalizeMode(String raw) {
        if (raw == null) {
            return "preset";
        }
        String normalized = raw.toLowerCase(Locale.ROOT);
        if (normalized.equals("preset") || normalized.equals("custom") || normalized.equals("off")) {
            return normalized;
        }
        LOGGER.warn("Unknown level_color_mode '{}', falling back to preset", raw);
        return "preset";
    }

    private static String normalizePreset(String raw) {
        if (raw == null) {
            return DEFAULT_PRESET;
        }
        String normalized = raw.toLowerCase(Locale.ROOT);
        if (PRESETS.containsKey(normalized)) {
            return normalized;
        }
        LOGGER.warn("Unknown level_color_preset '{}', falling back to {}", raw, DEFAULT_PRESET);
        return DEFAULT_PRESET;
    }

    private static JsonObject getObject(JsonObject parent, String key) {
        if (!parent.has(key) || !parent.get(key).isJsonObject()) {
            return null;
        }
        return parent.getAsJsonObject(key);
    }

    private static int checkedInt(JsonObject parent, String key, int fallback, int min, int max) {
        int value = getInt(parent, key, fallback);
        if (value < min || value > max) {
            throw new IllegalArgumentException(key + " must be between " + min + " and " + max);
        }
        return value;
    }

    private static int getInt(JsonObject parent, String key, int fallback) {
        if (!parent.has(key)) {
            return fallback;
        }
        return parent.get(key).getAsBigDecimal().intValueExact();
    }

    private static String getString(JsonObject parent, String key, String fallback) {
        if (!parent.has(key)) {
            return fallback;
        }
        return parent.get(key).getAsString();
    }

    private static boolean getBoolean(JsonObject parent, String key, boolean fallback) {
        if (!parent.has(key)) {
            return fallback;
        }
        return parent.get(key).getAsBoolean();
    }

    private static long getLong(JsonObject parent, String key, long fallback) {
        if (!parent.has(key)) {
            return fallback;
        }
        return parent.get(key).getAsBigDecimal().longValueExact();
    }

    private static long clampLong(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String normalizeObserveMode(String raw) {
        String normalized = raw == null ? "manual" : raw.toLowerCase(Locale.ROOT);
        if (isValidObserveMode(normalized)) {
            return normalized;
        }
        LOGGER.warn("Unknown observe_mode '{}', falling back to manual", raw);
        return "manual";
    }

    public static boolean isValidObserveMode(String value) {
        return "manual".equals(value) || "random_single".equals(value) || "blind_level".equals(value);
    }

    private static String normalizeRefreshMode(String raw) {
        String normalized = raw == null ? "world_daily" : raw.toLowerCase(Locale.ROOT);
        if (normalized.equals("world_daily") || normalized.equals("fixed_daily") || normalized.equals("real_daily")
                || normalized.equals("interval") || normalized.equals("manual_only")) {
            return normalized;
        }
        LOGGER.warn("Unknown refresh.mode '{}', falling back to world_daily", raw);
        return "world_daily";
    }

    private static List<Integer> parseRandomSingleWeights(JsonElement element) {
        return parseLevelWeights(element, "cards.random_single.weights");
    }

    private static List<Integer> parseLevelWeights(JsonElement element, String path) {
        if (element == null || !element.isJsonArray()) {
            throw new IllegalStateException(path + " must be an array");
        }
        List<Integer> values = new ArrayList<>();
        for (JsonElement entry : element.getAsJsonArray()) {
            values.add(Math.max(0, entry.getAsBigDecimal().intValueExact()));
        }
        if (values.size() != 5) {
            throw new IllegalStateException(path + " must contain exactly 5 values");
        }
        int total = values.stream().mapToInt(Integer::intValue).sum();
        if (total <= 0) {
            throw new IllegalStateException(path + " must contain at least one positive value");
        }
        return Collections.unmodifiableList(values);
    }

    private static List<Integer> parseNonNegativeLevelValues(JsonElement element, String path) {
        if (element == null || !element.isJsonArray()) {
            throw new IllegalStateException(path + " must be an array");
        }
        List<Integer> values = new ArrayList<>();
        for (JsonElement entry : element.getAsJsonArray()) {
            values.add(clampInt(entry.getAsBigDecimal().intValueExact(), 0, 999_999));
        }
        if (values.size() != 5) {
            throw new IllegalStateException(path + " must contain exactly 5 values");
        }
        return Collections.unmodifiableList(values);
    }

    private static int parseHexColor(String raw, int fallback) {
        if (raw == null) {
            return fallback;
        }
        String value = raw.trim();
        if (!value.startsWith("#")) {
            LOGGER.warn("Invalid colour '{}', expected #RRGGBB", raw);
            return fallback;
        }
        String hex = value.substring(1);
        try {
            if (hex.length() == 6) {
                return 0xFF000000 | Integer.parseUnsignedInt(hex, 16);
            }
            if (hex.length() == 8) {
                return (int) Long.parseLong(hex, 16);
            }
        } catch (NumberFormatException ignored) {
            LOGGER.warn("Invalid colour '{}', falling back", raw);
        }
        return fallback;
    }

    private static Map<Integer, Integer> defaultCustomColors() {
        return new HashMap<>(PRESETS.get(DEFAULT_PRESET));
    }

    private static Map<String, Boolean> defaultApplyTargets() {
        Map<String, Boolean> values = new HashMap<>();
        values.put("level_selector_chips", true);
        values.put("card_corner_marker", true);
        values.put("confirm_panel_header", true);
        values.put("menu_panel_header", true);
        values.put("card_glow", false);
        values.put("text", false);
        return values;
    }

    private static Map<Integer, Long> defaultObserveDrawDurations() {
        Map<Integer, Long> values = new HashMap<>();
        for (int level = 1; level <= 5; level++) {
            values.put(level, DEFAULT_OBSERVE_DRAW_DURATIONS[level - 1]);
        }
        return values;
    }

    private static List<Integer> defaultVisibleLevelSlots() {
        return List.of(1, 2, 3, 4, 5);
    }

    private static Map<String, Map<Integer, Integer>> createPresets() {
        Map<String, Map<Integer, Integer>> presets = new HashMap<>();
        presets.put("classic", mapOf(
                1, 0xFF55C76A,
                2, 0xFF4A90E2,
                3, 0xFFF2C94C,
                4, 0xFFEB5757,
                5, 0xFF9B51E0));
        presets.put("ocean", mapOf(
                1, 0xFF5BC0BE,
                2, 0xFF3A86FF,
                3, 0xFF4EA8DE,
                4, 0xFF4361EE,
                5, 0xFF6930C3));
        presets.put("warm", mapOf(
                1, 0xFFD9A441,
                2, 0xFFE07A5F,
                3, 0xFFF2C14E,
                4, 0xFFC44536,
                5, 0xFF7D4E57));
        presets.put("mono", mapOf(
                1, 0xFF8A8A8A,
                2, 0xFF777777,
                3, 0xFF666666,
                4, 0xFF555555,
                5, 0xFF444444));
        return presets;
    }

    private static Map<Integer, Integer> mapOf(int k1, int v1, int k2, int v2, int k3, int v3, int k4, int v4, int k5, int v5) {
        Map<Integer, Integer> map = new HashMap<>();
        map.put(k1, v1);
        map.put(k2, v2);
        map.put(k3, v3);
        map.put(k4, v4);
        map.put(k5, v5);
        return map;
    }

    private static String defaultConfigText() {
        return """
                {
                  // Misc settings for the Tidal Observation Card.
                  // version is reserved for future config migration. Do not edit it unless you know why.
                  \"version\": 1,
                
                  \"ui\": {
                    // Level color mode: preset / custom / off.
                    \"level_color_mode\": \"preset\",
                
                    // Preset color palette: classic / ocean / warm / mono.
                    \"level_color_preset\": \"classic\",

                    // Original level slots shown on gray cards.
                    // Example: [1, 3, 5] displays I/II/III but uses the original level 1/3/5 costs and pools.
                    \"visible_level_slots\": [1, 2, 3, 4, 5],
                
                    // Custom colors for levels I-V. Only used when level_color_mode = custom.
                    // Format must be #RRGGBB.
                    \"custom_level_colors\": {
                      \"1\": \"#55C76A\",
                      \"2\": \"#4A90E2\",
                      \"3\": \"#F2C94C\",
                      \"4\": \"#EB5757\",
                      \"5\": \"#9B51E0\"
                    },
                
                    // Controls where level colors are applied in the UI.
                    \"apply_level_colors_to\": {
                      // Level chips shown on gray cards.
                      \"level_selector_chips\": true,
                
                      // The corner level marker on observed cards.
                      \"card_corner_marker\": true,
                
                      // Header/accent area of the gray-card confirmation state.
                      \"confirm_panel_header\": true,
                
                      // Header/accent area of the observed-card menu state.
                      \"menu_panel_header\": true,
                
                      // Card edge glow/highlight.
                      \"card_glow\": false,
                
                      // Whether main text uses level colors.
                      \"text\": false
                    },
                
                    // Whether card flip animation is enabled.
                    \"enable_flip_animation\": true,
                
                    // Card flip animation duration in milliseconds.
                    \"flip_animation_duration_ms\": 420
                  },
                
                  \"broadcast\": {
                    // Whether scheduled refreshes show an action-bar message.
                    \"enable_daily_refresh_message\": true,
                
                    // Whether forced/debug refreshes show an action-bar message.
                    \"enable_forced_refresh_message\": true,
                
                    // Whether players without a Tidal Observation Card still receive refresh messages.
                    \"broadcast_without_card\": false
                  },

                  \"history\": {
                    // Recent redeem, abandon and spin results saved per player. Set to 0 to disable.
                    \"limit\": 30
                  },

                  \"cards\": {
                    // Each page contains 12 cards. Page count is independent from observe mode.
                    \"page_count\": 1,

                    // manual = choose from visible levels; random_single = each gray card shows one random level;
                    // blind_level = gray cards hide the real level until observed.
                    \"observe_mode\": \"manual\",

                    \"random_single\": {
                      // Random weights for levels I-V. Higher levels are intentionally rarer by default.
                      \"weights\": [45, 28, 16, 8, 3]
                    },

                    \"blind_level\": {
                      // Which existing level config is used for observation cost. Default 3 = level III cost.
                      \"cost_level\": 3,

                      // Hidden real-level weights for levels I-V. The reward is rolled from the final real level.
                      \"weights\": [20, 25, 30, 18, 7]
                    },

                    \"preserve\": {
                      // Number of white cards a player may preserve during each refresh cycle. Set to 0 to disable.
                      \"limit_per_refresh\": 2,

                      // Tide value consumed when preserving levels I-V.
                      \"cost_by_level\": [20, 35, 60, 100, 160]
                    },

                    \"passive_observe\": {
                      // Reveal low-level gray cards after accumulated online play time.
                      \"enabled\": true,
                      \"interval_minutes\": 60,
                      \"count_min\": 1,
                      \"count_max\": 2,
                      \"max_level\": 2,
                      \"higher_level_chance_percent\": 20,
                      \"limit_per_refresh\": 4
                    }
                  },

                  \"refresh\": {
                    // world_daily/fixed_daily = refresh once per Minecraft world day at the configured in-game time.
                    // real_daily = refresh once per real-world day at the configured server local time.
                    // interval = refresh by real-world interval; manual_only = commands only.
                    \"mode\": \"world_daily\",

                    // Used by world_daily/fixed_daily and real_daily.
                    \"hour\": 7,
                    \"minute\": 0,

                    // Used by interval mode. 2880 minutes = 48 hours.
                    \"interval_minutes\": 2880
                  },

                  \"feedback\": {
                    // Volume multiplier for observation-card UI sounds. 0 = mute.
                    \"sound_volume\": 1.0,

                    // Tide Spin reels and the observation result pause. 0 skips that effect.
                    \"spin_duration_ms\": 1050,
                    \"draw_result_hold_ms\": 2200,
                    \"micro_animations\": true
                  },

                  \"observe_draw\": {
                    // Whether the observation result plays a CSGO-style draw animation before the card flips.
                    \"enabled\": true,

                    // Whether Space can skip the draw animation.
                    \"skip_key_enabled\": true,

                    // Lower levels resolve faster; higher levels keep more suspense.
                    \"duration_ms_by_level\": {
                      \"1\": 3200,
                      \"2\": 3200,
                      \"3\": 3200,
                      \"4\": 3200,
                      \"5\": 3200
                    }
                  },

                  \"misc\": {
                    // Whether creative-mode players ignore observe costs.
                    \"creative_free_observe\": true,
                
                    // Whether creative-mode players ignore redeem costs.
                    \"creative_free_redeem\": true,

                    // Whether players receive one Tidal Observation Card on their first join.
                    \"grant_starter_card_on_first_join\": true
                  }
                }
                """;
    }
    public static int getLevelColor(int level) {
        if (level <= 0) {
            return 0xFFFFFFFF;
        }
        if ("off".equals(activeState().levelColorMode())) {
            return PRESETS.get("mono").getOrDefault(level, 0xFF666666);
        }
        if ("custom".equals(activeState().levelColorMode())) {
            return activeState().customLevelColors().getOrDefault(level, PRESETS.get(DEFAULT_PRESET).getOrDefault(level, 0xFFFFFFFF));
        }
        return PRESETS.getOrDefault(activeState().levelColorPreset(), PRESETS.get(DEFAULT_PRESET)).getOrDefault(level, 0xFFFFFFFF);
    }

    public static boolean applyLevelColorsTo(String target) {
        return activeState().applyLevelColorsTo().getOrDefault(target, false);
    }

    public static boolean enableFlipAnimation() {
        return activeState().enableFlipAnimation();
    }

    public static long getFlipAnimationDurationMs() {
        return activeState().flipAnimationDurationMs();
    }

    public static Feedback getFeedback() {
        return activeState().feedback();
    }

    public static boolean enableDailyRefreshMessage() {
        return activeState().enableDailyRefreshMessage();
    }

    public static boolean enableForcedRefreshMessage() {
        return activeState().enableForcedRefreshMessage();
    }

    public static boolean broadcastWithoutCard() {
        return activeState().broadcastWithoutCard();
    }

    public static boolean creativeFreeObserve() {
        return activeState().creativeFreeObserve();
    }

    public static boolean creativeFreeRedeem() {
        return activeState().creativeFreeRedeem();
    }

    public static boolean grantStarterCardOnFirstJoin() {
        return activeState().grantStarterCardOnFirstJoin();
    }

    public static boolean observeDrawEnabled() {
        return activeState().observeDrawEnabled();
    }

    public static boolean observeDrawSkipKeyEnabled() {
        return activeState().observeDrawSkipKeyEnabled();
    }

    public static long getObserveDrawDurationMs(int level) {
        if (level < 1 || level > 5) {
            return DEFAULT_OBSERVE_DRAW_DURATIONS[2];
        }
        return activeState().observeDrawDurationMsByLevel().getOrDefault(level, DEFAULT_OBSERVE_DRAW_DURATIONS[level - 1]);
    }

    public static List<Integer> getVisibleLevelSlots() {
        ensureLoaded();
        return activeState().visibleLevelSlots();
    }

    public static boolean isVisibleLevel(int level) {
        ensureLoaded();
        return activeState().visibleLevelSlots().contains(level);
    }

    public static int getCardsPerPage() {
        return 12;
    }

    public static int getCardPages() {
        ensureLoaded();
        return activeState().cardPages();
    }

    public static int getTotalCardCount() {
        return getCardsPerPage() * getCardPages();
    }

    public static boolean isRandomSingleObserveMode() {
        ensureLoaded();
        return "random_single".equals(activeState().observeMode());
    }

    public static String getObserveMode() {
        ensureLoaded();
        return activeState().observeMode();
    }

    public static boolean isBlindLevelObserveMode() {
        ensureLoaded();
        return "blind_level".equals(activeState().observeMode());
    }

    public static int getBlindLevelCostLevel() {
        ensureLoaded();
        return activeState().blindLevelCostLevel();
    }

    public static int getPreserveLimitPerRefresh() {
        ensureLoaded();
        return activeState().preserveLimitPerRefresh();
    }

    public static int getPreserveCost(int level) {
        ensureLoaded();
        int index = Math.max(0, Math.min(4, level - 1));
        return activeState().preserveCostsByLevel().get(index);
    }

    public static boolean passiveObserveEnabled() {
        ensureLoaded();
        return activeState().passiveObserveEnabled();
    }

    public static long getPassiveObserveIntervalMinutes() {
        ensureLoaded();
        return activeState().passiveObserveIntervalMinutes();
    }

    public static int getPassiveObserveCountMin() {
        ensureLoaded();
        return activeState().passiveObserveCountMin();
    }

    public static int getPassiveObserveCountMax() {
        ensureLoaded();
        return activeState().passiveObserveCountMax();
    }

    public static int getPassiveObserveMaxLevel() {
        ensureLoaded();
        return activeState().passiveObserveMaxLevel();
    }

    public static int getPassiveObserveHigherLevelChancePercent() {
        ensureLoaded();
        return activeState().passiveObserveHigherLevelChancePercent();
    }

    public static int getPassiveObserveLimitPerRefresh() {
        ensureLoaded();
        return activeState().passiveObserveLimitPerRefresh();
    }

    public static String getRefreshMode() {
        ensureLoaded();
        return activeState().refreshMode();
    }

    public static int getRefreshHour() {
        ensureLoaded();
        return activeState().refreshHour();
    }

    public static int getRefreshMinute() {
        ensureLoaded();
        return activeState().refreshMinute();
    }

    public static long getRefreshIntervalMinutes() {
        ensureLoaded();
        return activeState().refreshIntervalMinutes();
    }

    public static int getHistoryLimit() {
        ensureLoaded();
        return activeState().historyLimit();
    }

    public static int pickRandomSingleLevel(java.util.Random random) {
        ensureLoaded();
        return pickWeightedLevel(random, activeState().randomSingleWeights());
    }

    public static int pickBlindLevel(java.util.Random random) {
        ensureLoaded();
        return pickWeightedLevel(random, activeState().blindLevelWeights());
    }

    private static int pickWeightedLevel(java.util.Random random, List<Integer> weights) {
        int total = 0;
        for (int weight : weights) {
            total += Math.max(0, weight);
        }
        int roll = random.nextInt(Math.max(1, total));
        for (int i = 0; i < weights.size(); i++) {
            roll -= Math.max(0, weights.get(i));
            if (roll < 0) {
                return i + 1;
            }
        }
        return 1;
    }
}
