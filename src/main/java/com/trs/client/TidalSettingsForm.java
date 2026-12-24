package com.trs.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.trs.config.ConfigJson5;
import com.trs.config.EditableConfigFile;

import java.util.ArrayList;
import java.util.List;

/** Field definitions for the settings tabs, and a draft that keeps unedited keys intact. */
final class TidalSettingsForm {
    enum Kind { NUMBER, DECIMAL, TEXT, CHOICE, VECTOR }

    record Field(String name, String path, Kind kind, String fallback, List<String> options) {}
    record Group(String name, List<Field> fields) {}

    private final JsonObject original;
    private final JsonObject draft;

    TidalSettingsForm(String raw) {
        original = JsonParser.parseString(ConfigJson5.toStrictJson(raw)).getAsJsonObject();
        draft = original.deepCopy();
    }

    boolean changed() { return !original.equals(draft); }
    String serialize() { return draft.toString(); }

    JsonElement value(String path) {
        if (path.startsWith("modes/reward_levels_by_mode[")) {
            int bracket = path.lastIndexOf('[');
            int index = Integer.parseInt(path.substring(bracket + 1, path.length() - 1));
            JsonElement table = value(path.substring(0, bracket));
            if (table != null && table.isJsonArray() && table.getAsJsonArray().size() > index) {
                return table.getAsJsonArray().get(index);
            }
            return null;
        }
        JsonElement current = draft;
        for (String part : path.split("/")) {
            if (current == null || !current.isJsonObject()) return null;
            current = current.getAsJsonObject().get(decodePart(part));
        }
        return current;
    }

    void set(String path, JsonElement value) {
        if (path.startsWith("modes/reward_levels_by_mode[")) {
            int bracket = path.lastIndexOf('[');
            int index = Integer.parseInt(path.substring(bracket + 1, path.length() - 1));
            String tablePath = path.substring(0, bracket);
            JsonElement existing = value(tablePath);
            JsonArray table = existing == null
                    ? JsonParser.parseString("[[0,1,1,2,2,2,2],[0,2,2,3,3,4,4],[0,3,3,4,5,5,5]]").getAsJsonArray()
                    : existing.getAsJsonArray();
            table.set(index, value);
            set(tablePath, table);
            return;
        }
        JsonObject parent = draft;
        String[] parts = path.split("/");
        for (int i = 0; i < parts.length - 1; i++) {
            String part = decodePart(parts[i]);
            if (!parent.has(part) || !parent.get(part).isJsonObject()) parent.add(part, new JsonObject());
            parent = parent.getAsJsonObject(part);
        }
        parent.add(decodePart(parts[parts.length - 1]), value);
    }

    private static String decodePart(String part) { return part.replace("~1", "/").replace("~0", "~"); }

    String text(Field field) {
        JsonElement value = value(field.path());
        return value != null && value.isJsonPrimitive() ? value.getAsString() : field.fallback();
    }

    JsonArray vector(Field field) {
        JsonElement value = value(field.path());
        if (value != null && value.isJsonArray()) return value.getAsJsonArray().deepCopy();
        JsonArray fallback = JsonParser.parseString(field.fallback()).getAsJsonArray();
        String legacy = switch (field.path()) {
            case "modes/symbol_count_by_mode" -> "difficulty/symbol_count";
            case "modes/starting_points_by_mode" -> "points/base";
            case "progress/observe_gain_by_level" -> "progress/observe_gain";
            case "progress/redeem_gain_by_level" -> "progress/redeem_gain";
            case "progress/abandon_gain_by_level" -> "progress/abandon_gain";
            default -> "";
        };
        JsonElement previous = legacy.isEmpty() ? null : value(legacy);
        if (previous != null && previous.isJsonPrimitive()) {
            for (int i = 0; i < fallback.size(); i++) fallback.set(i, previous);
        }
        return fallback;
    }

    List<Group> groups(EditableConfigFile page) {
        return switch (page) {
            case GENERAL -> GENERAL;
            case LEVELS -> levelGroups();
            case SPIN -> SPIN;
            case POOLS -> List.of();
        };
    }

    private static Field number(String name, String path, int fallback) {
        return new Field(name, path, Kind.NUMBER, Integer.toString(fallback), List.of());
    }

    private static Field toggle(String name, String path, boolean fallback) {
        return new Field(name, path, Kind.CHOICE, Boolean.toString(fallback), List.of("true", "false"));
    }

    private static Field choice(String name, String path, String... options) {
        return new Field(name, path, Kind.CHOICE, options[0], List.of(options));
    }

    private static Field text(String name, String path, String fallback) {
        return new Field(name, path, Kind.TEXT, fallback, List.of());
    }

    private static Field vector(String name, String path, String defaults) {
        return new Field(name, path, Kind.VECTOR, defaults, List.of());
    }

    private static Group group(String name, Field... fields) { return new Group(name, List.of(fields)); }

    private static final List<Group> GENERAL = List.of(
        group("observe",
            number("pages", "cards/page_count", 1),
            choice("observe_mode", "cards/observe_mode", "manual", "random_single", "blind_level"),
            number("blind_cost", "cards/blind_level/cost_level", 3),
            vector("random_weights", "cards/random_single/weights", "[45,28,16,8,3]"),
            vector("blind_weights", "cards/blind_level/weights", "[20,25,30,18,7]"),
            vector("visible_levels", "ui/visible_level_slots", "[1,2,3,4,5]")),
        group("refresh",
            choice("refresh_mode", "refresh/mode", "world_daily", "fixed_daily", "real_daily", "interval", "manual_only"),
            number("refresh_hour", "refresh/hour", 7),
            number("refresh_minute", "refresh/minute", 0),
            number("interval_minutes", "refresh/interval_minutes", 2880),
            toggle("daily_message", "broadcast/enable_daily_refresh_message", true),
            toggle("forced_message", "broadcast/enable_forced_refresh_message", true),
            toggle("broadcast_without_card", "broadcast/broadcast_without_card", false)),
        group("passive",
            toggle("enabled", "cards/passive_observe/enabled", true),
            number("interval_minutes", "cards/passive_observe/interval_minutes", 60),
            number("count_min", "cards/passive_observe/count_min", 1),
            number("count_max", "cards/passive_observe/count_max", 2),
            number("max_level", "cards/passive_observe/max_level", 2),
            number("higher_chance", "cards/passive_observe/higher_level_chance_percent", 20),
            number("cycle_limit", "cards/passive_observe/limit_per_refresh", 4)),
        group("rules",
            number("preserve_limit", "cards/preserve/limit_per_refresh", 2),
            vector("preserve_cost", "cards/preserve/cost_by_level", "[20,35,60,100,160]"),
            number("history_limit", "history/limit", 30),
            toggle("creative_observe", "misc/creative_free_observe", true),
            toggle("creative_redeem", "misc/creative_free_redeem", true),
            toggle("starter_card", "misc/grant_starter_card_on_first_join", true)),
        group("effects",
            toggle("micro_animations", "feedback/micro_animations", true),
            new Field("sound_volume", "feedback/sound_volume", Kind.DECIMAL, "1.0", List.of()),
            number("spin_duration_ms", "feedback/spin_duration_ms", 1050),
            number("draw_result_hold_ms", "feedback/draw_result_hold_ms", 2200),
            toggle("draw_enabled", "observe_draw/enabled", true),
            toggle("draw_skip", "observe_draw/skip_key_enabled", true),
            toggle("flip_enabled", "ui/enable_flip_animation", true),
            number("flip_duration_ms", "ui/flip_animation_duration_ms", 420),
            number("draw_time_1", "observe_draw/duration_ms_by_level/1", 3200),
            number("draw_time_2", "observe_draw/duration_ms_by_level/2", 3200),
            number("draw_time_3", "observe_draw/duration_ms_by_level/3", 3200),
            number("draw_time_4", "observe_draw/duration_ms_by_level/4", 3200),
            number("draw_time_5", "observe_draw/duration_ms_by_level/5", 3200)),
        group("colors",
            choice("color_mode", "ui/level_color_mode", "preset", "custom", "off"),
            choice("color_preset", "ui/level_color_preset", "classic", "ocean", "warm", "mono"),
            text("color_1", "ui/custom_level_colors/1", "#55C76A"),
            text("color_2", "ui/custom_level_colors/2", "#4A90E2"),
            text("color_3", "ui/custom_level_colors/3", "#F2C94C"),
            text("color_4", "ui/custom_level_colors/4", "#EB5757"),
            text("color_5", "ui/custom_level_colors/5", "#9B51E0"),
            toggle("color_chips", "ui/apply_level_colors_to/level_selector_chips", true),
            toggle("color_corner", "ui/apply_level_colors_to/card_corner_marker", true),
            toggle("color_confirm", "ui/apply_level_colors_to/confirm_panel_header", true),
            toggle("color_menu", "ui/apply_level_colors_to/menu_panel_header", true),
            toggle("color_glow", "ui/apply_level_colors_to/card_glow", false),
            toggle("color_text", "ui/apply_level_colors_to/text", false)));

    private List<Group> levelGroups() {
        List<Group> groups = new ArrayList<>();
        int[] costs = {2, 4, 8, 3, 6};
        for (int level = 1; level <= 5; level++) {
            String path = "levels/" + level + "/";
            String currency = level <= 3 ? "gold" : "emerald";
            groups.add(group("level_" + level,
                    number("observe_cost", path + "observe_cost", costs[level - 1]),
                    text("observe_currency", path + "observe_currency", currency),
                    text("redeem_currency", path + "redeem_currency", currency)));
        }
        JsonElement section = value("currencies");
        if (section != null && section.isJsonObject()) {
            section.getAsJsonObject().entrySet().forEach(alias -> {
                if (!alias.getValue().isJsonObject()) return;
                String path = "currencies/" + alias.getKey().replace("~", "~0").replace("/", "~1");
                boolean item = !alias.getValue().getAsJsonObject().has("provider");
                groups.add(item ? group("@" + alias.getKey(),
                        text("currency_item", path + "/item", "minecraft:gold_ingot"))
                        : group("@" + alias.getKey(), text("provider", path + "/provider", ""),
                                text("currency_id", path + "/currency", "")));
            });
        }
        return List.copyOf(groups);
    }

    private static final List<Group> SPIN = List.of(
        group("entry",
            toggle("enabled", "enabled", true),
            toggle("creative_entry", "entry/creative_free", true),
            number("shallow_cost", "modes/shallow_cost", 100),
            number("returning_cost", "modes/returning_cost", 400),
            number("deep_cost", "modes/deep_cost", 1000),
            vector("symbols", "modes/symbol_count_by_mode", "[5,6,7]"),
            vector("start_points", "modes/starting_points_by_mode", "[36,42,50]")),
        group("progress",
            number("stage1", "progress/stage1_max", 300),
            number("stage2", "progress/stage2_max", 1200),
            number("stage3", "progress/stage3_max", 3600),
            vector("gain_observe", "progress/observe_gain_by_level", "[20,28,55,85,140]"),
            vector("gain_redeem", "progress/redeem_gain_by_level", "[35,50,95,150,250]"),
            vector("gain_abandon", "progress/abandon_gain_by_level", "[12,18,35,55,90]")),
        group("orbs",
            toggle("creative_operations", "costs/creative_free", true),
            toggle("orb_cost_enabled", "costs/orb_cost_enabled", true),
            vector("lock_cost", "costs/lock", "[1,2,4,8]"),
            vector("full_cost", "costs/full_refresh", "[5]"),
            vector("double_cost", "costs/double", "[3]"),
            vector("triple_cost", "costs/triple", "[4]"),
            vector("drift_cost", "costs/drift", "[3]"),
            number("hint_chance", "orb_range_hint/chance_percent", 65),
            toggle("moon", "moon_modifiers/enabled", true),
            number("full_moon_bonus", "points/full_moon_bonus", 3)),
        group("shallow_rewards", vector("reward_levels", "modes/reward_levels_by_mode[0]", "[0,1,1,2,2,2,2]")),
        group("returning_rewards", vector("reward_levels", "modes/reward_levels_by_mode[1]", "[0,2,2,3,3,4,4]")),
        group("deep_rewards", vector("reward_levels", "modes/reward_levels_by_mode[2]", "[0,3,3,4,5,5,5]")));

    static JsonPrimitive parseValue(Kind kind, String text) {
        return switch (kind) {
            case NUMBER, VECTOR -> new JsonPrimitive(Integer.parseInt(text));
            case DECIMAL -> new JsonPrimitive(new java.math.BigDecimal(text));
            case TEXT, CHOICE -> new JsonPrimitive(text.trim());
        };
    }
}
