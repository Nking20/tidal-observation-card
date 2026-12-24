package com.trs.config;

import net.minecraft.core.HolderLookup;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** The only server paths the config editor can address. */
public enum EditableConfigFile {
    GENERAL("trsset"),
    LEVELS("tidal_levels"),
    SPIN("tidal_spin"),
    POOLS("tidal_pools");

    public static final int MAX_TEXT = 65_536;
    private final String baseName;

    EditableConfigFile(String baseName) { this.baseName = baseName; }

    public static EditableConfigFile byId(int id) {
        return id >= 0 && id < values().length ? values()[id] : null;
    }

    public Snapshot read(Path directory) throws IOException {
        Path path = ConfigJson5.configPath(directory, baseName);
        String raw = Files.readString(path, StandardCharsets.UTF_8);
        return new Snapshot(path.getFileName().toString(), raw);
    }

    public Snapshot save(Path directory, String expectedRevision, String draft,
                         HolderLookup.Provider registries) throws IOException {
        Path path = ConfigJson5.configPath(directory, baseName);
        Snapshot before = read(directory);
        if (!before.revision().equals(expectedRevision)) return null;
        String updated = ConfigJson5.normalizeEditedFile(path, draft);
        if (updated.length() > MAX_TEXT) throw new IllegalArgumentException("screen.trs.config.files.too_large");
        Runnable install = switch (this) {
            case GENERAL -> TrsSetConfig.prepareText(path, updated);
            case LEVELS -> TidalLevelsConfig.prepareText(path, updated, registries != null);
            case SPIN -> TidalSpinConfig.prepareText(path, updated);
            case POOLS -> TidalPoolsConfig.prepareText(path, updated, registries);
        };
        Path temporary = Files.createTempFile(directory, baseName + "-", ".tmp");
        try {
            Files.writeString(temporary, updated, StandardCharsets.UTF_8);
            if (!read(directory).revision().equals(expectedRevision)) return null;
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
        install.run();
        return new Snapshot(before.fileName(), updated);
    }

    public record Snapshot(String fileName, String text) {
        public String revision() { return ConfigFingerprint.of(fileName, text); }
    }
}
