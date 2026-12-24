package com.trs.config;

import com.google.gson.JsonObject;
import com.google.gson.internal.Streams;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConfigReloadTest {
    @TempDir Path folder;

    @Test
    void freshDefaultsAreStrictJsonAndKeepTheirOriginalValues() throws Exception {
        Path levels = ConfigJson5.configPath(folder, "tidal_levels");
        Path pools = ConfigJson5.configPath(folder, "tidal_pools");
        Path settings = ConfigJson5.configPath(folder, "trsset");
        Path spin = ConfigJson5.configPath(folder, "tidal_spin");
        TidalLevelsConfig.reload(levels);
        TidalPoolsConfig.reload(pools);
        TrsSetConfig.reload(settings);
        TidalSpinConfig.reload(spin);
        for (Path file : List.of(levels, pools, settings, spin)) {
            assertTrue(file.toString().endsWith(".json"));
            assertFalse(readStrict(file).entrySet().isEmpty());
        }
        assertEquals(2, readStrict(levels).getAsJsonObject("levels").getAsJsonObject("1").get("observe_cost").getAsInt());
        assertFalse(readStrict(pools).getAsJsonArray("pool1").isEmpty());
        assertEquals(60, readStrict(settings).getAsJsonObject("cards").getAsJsonObject("passive_observe").get("interval_minutes").getAsInt());
        assertEquals(100, readStrict(spin).getAsJsonObject("modes").get("shallow_cost").getAsInt());
    }

    @Test
    void legacyFileKeepsPriorityAndModeCommandPreservesItsComments() throws Exception {
        Path json = folder.resolve("trsset.json");
        Path legacy = folder.resolve("trsset.json5");
        TrsSetConfig.reload(json);
        String standard = Files.readString(json);
        TrsSetConfig.reload(legacy);
        Files.writeString(legacy, "// Existing server config\n" + Files.readString(legacy));
        Path active = ConfigJson5.configPath(folder, "trsset");
        assertEquals(legacy, active);
        TrsSetConfig.setObserveModeAndSave(active, "blind_level");
        TrsSetConfig.reload(active);
        assertEquals("blind_level", TrsSetConfig.getObserveMode());
        assertTrue(Files.readString(legacy).startsWith("// Existing server config\n"));
        assertEquals(standard, Files.readString(json));
    }

    @Test
    void settingsMigrationAndModeCommandKeepStandardJson() throws Exception {
        Path file = folder.resolve("trsset.json");
        Files.writeString(file, """
                { "cards": { "page_count": 3 }, "other": null }
                """);
        TrsSetConfig.reload(file);
        TrsSetConfig.setObserveModeAndSave(file, "random_single");
        TrsSetConfig.reload(file);
        JsonObject root = readStrict(file);
        JsonObject cards = root.getAsJsonObject("cards");
        assertTrue(root.get("other").isJsonNull());
        assertEquals(3, cards.get("page_count").getAsInt());
        assertEquals("random_single", TrsSetConfig.getObserveMode());
        assertTrue(cards.has("passive_observe"));
        assertTrue(cards.has("preserve"));
    }

    @Test
    void rewardPoolEditorWritesReloadableJsonToTheSelectedFormat() throws Exception {
        var reward = new TidalPoolsConfig.EditableRewardEntry(-1, "item", "id", "minecraft:diamond",
                0, 3, 1, 1, 1, 1, false, "", "");
        for (String extension : List.of(".json", ".json5")) {
            Path file = folder.resolve("tidal_pools" + extension);
            TidalPoolsConfig.reload(file);
            TidalPoolsConfig.replaceRewardPool(file, 1, List.of(reward), null);
            TidalPoolsConfig.reload(file);
            assertEquals("minecraft:diamond", TidalPoolsConfig.getEditableRewardPool(1).getFirst().selectorValue());
            assertEquals(1, readStrict(file).getAsJsonArray("pool1").size());
        }
    }

    private static JsonObject readStrict(Path file) throws IOException {
        try (JsonReader reader = new JsonReader(Files.newBufferedReader(file))) {
            reader.setLenient(false);
            JsonObject root = Streams.parse(reader).getAsJsonObject();
            assertEquals(JsonToken.END_DOCUMENT, reader.peek());
            return root;
        }
    }

    @Test
    void feedbackSettingsReloadAndInvalidValuesKeepTheActiveSettings() throws Exception {
        Path file = folder.resolve("trsset.json");
        Files.writeString(file, "{}");
        TrsSetConfig.reload(file);
        assertEquals(new TrsSetConfig.Feedback(1.0F, 1050, 2200, true), TrsSetConfig.getFeedback());

        Files.writeString(file, """
                { "feedback": { "sound_volume": 0.35, "spin_duration_ms": 0, "draw_result_hold_ms": 500, "micro_animations": false } }
                """);
        TrsSetConfig.reload(file);
        var active = new TrsSetConfig.Feedback(0.35F, 0, 500, false);
        assertEquals(active, TrsSetConfig.getFeedback());

        Files.writeString(file, """
                { "feedback": { "sound_volume": 1.5, "spin_duration_ms": 0 } }
                """);
        assertThrows(IllegalStateException.class, () -> TrsSetConfig.reload(file));
        assertEquals(active, TrsSetConfig.getFeedback());
    }

    @Test
    void fileEditorOnlyInstallsValidatedCurrentDrafts() throws Exception {
        Path file = folder.resolve("trsset.json");
        Files.writeString(file, "{}");
        EditableConfigFile target = EditableConfigFile.GENERAL;
        var previous = target.read(folder);
        assertThrows(RuntimeException.class, () -> target.save(folder, previous.revision(),
                "{\"cards\":{\"page_count\":99}}", null));
        assertEquals(previous, target.read(folder));
        assertThrows(RuntimeException.class, () -> target.save(folder, previous.revision(), "{ /* comment */ }", null));
        var updated = target.save(folder, previous.revision(), "{\"cards\":{\"page_count\":2}}", null);
        assertNotNull(updated);
        assertEquals(24, TrsSetConfig.getTotalCardCount());
        assertNull(target.save(folder, previous.revision(), "{}", null));
        assertEquals(updated, target.read(folder));
        assertEquals(2, readStrict(file).getAsJsonObject("cards").get("page_count").getAsInt());
    }

    @Test
    void formCompatibleJsonAlsoSavesToTheActiveJson5File() throws Exception {
        Path existing = folder.resolve("trsset.json5");
        Path standard = folder.resolve("trsset.json");
        Files.writeString(existing, "{ /* old config */ \"cards\": {\"page_count\":1,}, \"other\": true, }");
        Files.writeString(standard, "{}");
        var file = EditableConfigFile.GENERAL;
        var original = file.read(folder);
        var result = file.save(folder, original.revision(),
                "{\"cards\":{\"page_count\":3},\"other\":true}", null);
        assertNotNull(result);
        assertEquals("trsset.json5", result.fileName());
        assertEquals(36, TrsSetConfig.getTotalCardCount());
        assertTrue(readStrict(existing).get("other").getAsBoolean());
        assertEquals("{}", Files.readString(standard));
    }

    @Test
    void stagedSettingsAreReadOnceAndInvalidReloadKeepsLastSetting() throws Exception {
        Path file = folder.resolve("trsset.json5");
        Files.writeString(file, """
                { "cards": { "page_count": 2 } }
                """);
        Runnable install = TrsSetConfig.prepareReload(file);
        Files.writeString(file, """
                { "cards": { "page_count": 4294967299 } }
                """);
        install.run();
        assertEquals(24, TrsSetConfig.getTotalCardCount());
        assertThrows(IllegalStateException.class, () -> TrsSetConfig.reload(file));
        assertEquals(24, TrsSetConfig.getTotalCardCount());
    }

    @Test
    void obsoleteEntryFieldsAreIgnoredAndOrbCostsCannotWrap() throws Exception {
        Path file = folder.resolve("tidal_spin.json5");
        Files.writeString(file, """
                { "entry": { "enabled": false, "cost_multiplier": "obsolete", "creative_free": false } }
                """);
        TidalSpinConfig.reload(file);
        assertFalse(TidalSpinConfig.creativeFreeEntry());
        assertEquals(Integer.MAX_VALUE, TidalSpinConfig.orbCost(2, 0, 0, Integer.MAX_VALUE, 0, 4));
    }
}
