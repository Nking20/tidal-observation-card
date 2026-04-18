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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Miscellaneous TRS settings that control UI presentation, broadcasts and
 * creative-mode behaviour. The file is stored as a commented JSON5-style file.
 */
public final class TrsSetConfig {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DEFAULT_PRESET = "classic";
    private static final Path FILE_NAME = Path.of("trsset.json5");

    private static final Map<String, Map<Integer, Integer>> PRESETS = createPresets();

    private static Path loadedPath;
    private static boolean loaded;

    private static String levelColorMode = "preset";
    private static String levelColorPreset = DEFAULT_PRESET;
    private static final Map<Integer, Integer> customLevelColors = new HashMap<>();
    private static final Map<String, Boolean> applyLevelColorsTo = defaultApplyTargets();
    private static boolean enableFlipAnimation = true;
    private static long flipAnimationDurationMs = 420L;

    private static boolean enableDailyRefreshMessage = true;
    private static boolean enableForcedRefreshMessage = true;
    private static boolean broadcastWithoutCard = false;

    private static boolean creativeFreeObserve = true;
    private static boolean creativeFreeRedeem = true;

    private TrsSetConfig() {}

    public static void load(Path configFile) {
        if (loaded && configFile.equals(loadedPath)) {
            return;
        }
        try {
            if (configFile.getParent() != null) {
                Files.createDirectories(configFile.getParent());
            }
            if (!Files.exists(configFile)) {
                Files.writeString(configFile, defaultConfigText(), StandardCharsets.UTF_8);
            }
            parseConfig(configFile);
            loaded = true;
            loadedPath = configFile;
            LOGGER.info("Loaded {}", FILE_NAME);
        } catch (IOException e) {
            throw new RuntimeException("Failed to load " + FILE_NAME, e);
        }
    }

    private static void parseConfig(Path configFile) throws IOException {
        resetToDefaults();
        String raw = Files.readString(configFile, StandardCharsets.UTF_8);
        JsonElement rootElement = JsonParser.parseString(ConfigJson5.toStrictJson(raw));
        if (!rootElement.isJsonObject()) {
            throw new IllegalStateException("trsset config root must be an object");
        }
        JsonObject root = rootElement.getAsJsonObject();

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
        }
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
        enableDailyRefreshMessage = true;
        enableForcedRefreshMessage = true;
        broadcastWithoutCard = false;
        creativeFreeObserve = true;
        creativeFreeRedeem = true;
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
        return parent.get(key).getAsLong();
    }

    private static long clampLong(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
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
                  // 潮汐观测卡杂项设置
                  // version 用于后续配置迁移，请不要随意修改
                  \"version\": 1,
                
                  \"ui\": {
                    // 等级颜色模式：preset / custom / off
                    \"level_color_mode\": \"preset\",
                
                    // 预设配色方案：classic / ocean / warm / mono
                    \"level_color_preset\": \"classic\",
                
                    // 自定义五级颜色，仅在 level_color_mode = custom 时生效
                    // 格式必须为 #RRGGBB
                    \"custom_level_colors\": {
                      \"1\": \"#55C76A\",
                      \"2\": \"#4A90E2\",
                      \"3\": \"#F2C94C\",
                      \"4\": \"#EB5757\",
                      \"5\": \"#9B51E0\"
                    },
                
                    // 等级色影响范围
                    \"apply_level_colors_to\": {
                      // 灰卡阶段的等级选择小色块
                      \"level_selector_chips\": true,
                
                      // 白卡右上角等级三角
                      \"card_corner_marker\": true,
                
                      // 灰卡确认态的小标题/装饰条
                      \"confirm_panel_header\": true,
                
                      // 白卡菜单态的小标题/装饰条
                      \"menu_panel_header\": true,
                
                      // 卡片边缘泛光/高亮
                      \"card_glow\": false,
                
                      // 正文文本是否染色
                      \"text\": false
                    },
                
                    // 是否启用翻牌动画
                    \"enable_flip_animation\": true,
                
                    // 翻牌动画时长，单位毫秒
                    \"flip_animation_duration_ms\": 420
                  },
                
                  \"broadcast\": {
                    // 每日刷新时是否播报
                    \"enable_daily_refresh_message\": true,
                
                    // 强制刷新 / 调试刷新时是否播报
                    \"enable_forced_refresh_message\": true,
                
                    // 玩家没有潮汐观测卡时，是否仍然播报
                    \"broadcast_without_card\": false
                  },
                
                  \"misc\": {
                    // 创造模式下是否免除观测消耗
                    \"creative_free_observe\": true,
                
                    // 创造模式下是否免除兑换消耗
                    \"creative_free_redeem\": true
                  }
                }
                """;
    }

    public static int getLevelColor(int level) {
        if (level <= 0) {
            return 0xFFFFFFFF;
        }
        if ("off".equals(levelColorMode)) {
            return PRESETS.get("mono").getOrDefault(level, 0xFF666666);
        }
        if ("custom".equals(levelColorMode)) {
            return customLevelColors.getOrDefault(level, PRESETS.get(DEFAULT_PRESET).getOrDefault(level, 0xFFFFFFFF));
        }
        return PRESETS.getOrDefault(levelColorPreset, PRESETS.get(DEFAULT_PRESET)).getOrDefault(level, 0xFFFFFFFF);
    }

    public static boolean applyLevelColorsTo(String target) {
        return applyLevelColorsTo.getOrDefault(target, false);
    }

    public static boolean enableFlipAnimation() {
        return enableFlipAnimation;
    }

    public static long getFlipAnimationDurationMs() {
        return flipAnimationDurationMs;
    }

    public static boolean enableDailyRefreshMessage() {
        return enableDailyRefreshMessage;
    }

    public static boolean enableForcedRefreshMessage() {
        return enableForcedRefreshMessage;
    }

    public static boolean broadcastWithoutCard() {
        return broadcastWithoutCard;
    }

    public static boolean creativeFreeObserve() {
        return creativeFreeObserve;
    }

    public static boolean creativeFreeRedeem() {
        return creativeFreeRedeem;
    }
}
