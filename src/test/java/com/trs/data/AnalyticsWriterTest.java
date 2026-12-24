package com.trs.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AnalyticsWriterTest {
    @TempDir Path directory;

    @Test
    void shutdownFlushesOrderedObservationsAndLatestPlayerTotals() throws IOException {
        Path stats = directory.resolve("stats.csv");
        Path observations = directory.resolve("observations.csv");
        UUID active = UUID.randomUUID();
        UUID absent = UUID.randomUUID();
        String previous = absent + ",previous,7,0,0,0,old";
        List<IOException> errors = Collections.synchronizedList(new ArrayList<>());
        AnalyticsWriter writer = new AnalyticsWriter(stats, observations, Map.of(absent, previous), errors::add);
        try (writer) {
            for (int i = 0; i < 1000; i++) {
                assertTrue(writer.append(active, active + ",current," + i + ",0,0,0,now", "event-" + i + "\n"));
            }
        }
        assertTrue(errors.isEmpty(), errors::toString);
        List<String> lines = Files.readAllLines(observations);
        assertEquals(1000, lines.size());
        for (int i = 0; i < lines.size(); i++) assertEquals("event-" + i, lines.get(i));
        List<String> totals = Files.readAllLines(stats);
        assertEquals(3, totals.size());
        assertTrue(totals.contains(previous));
        assertTrue(totals.contains(active + ",current,999,0,0,0,now"));
        assertFalse(writer.append(active, "late", "late\n"));
        writer.close();
        try (var files = Files.list(directory)) {
            assertFalse(files.anyMatch(path -> path.toString().endsWith(".tmp")));
        }
    }

    @Test
    void failedStatsReplacementPreservesExistingTargetAndReportsError() throws IOException {
        Path target = Files.createDirectory(directory.resolve("stats.csv"));
        Path original = target.resolve("original");
        Files.writeString(original, "keep");
        List<IOException> errors = Collections.synchronizedList(new ArrayList<>());
        UUID id = UUID.randomUUID();
        try (AnalyticsWriter writer = new AnalyticsWriter(target, directory.resolve("observations.csv"), Map.of(), errors::add)) {
            assertTrue(writer.append(id, "new stats", "event\n"));
        }
        assertEquals("keep", Files.readString(original));
        assertFalse(errors.isEmpty());
        assertEquals("event\n", Files.readString(directory.resolve("observations.csv")));
    }
}
