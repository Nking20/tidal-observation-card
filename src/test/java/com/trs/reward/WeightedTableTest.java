package com.trs.reward;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class WeightedTableTest {
    private record Entry(String name, int weight) {}

    @Test
    void allTicketsRespectConfiguredWeightsAndBoundaryEntries() {
        WeightedTable<Entry> table = new WeightedTable<>(List.of(
                new Entry("first", 2), new Entry("second", 3), new Entry("last", 1)), Entry::weight);
        assertEquals(6L, table.totalWeight());
        assertEquals(List.of("first", "first", "second", "second", "second", "last"),
                java.util.stream.LongStream.range(0, table.totalWeight()).mapToObj(t -> table.pick(t).name()).toList());
        assertThrows(IllegalArgumentException.class, () -> table.pick(-1));
        assertThrows(IllegalArgumentException.class, () -> table.pick(6));
    }

    @Test
    void totalWeightCanExceedIntegerRange() {
        WeightedTable<Entry> table = new WeightedTable<>(List.of(
                new Entry("first", Integer.MAX_VALUE), new Entry("last", Integer.MAX_VALUE)), Entry::weight);
        assertEquals(2L * Integer.MAX_VALUE, table.totalWeight());
        assertEquals("first", table.pick(Integer.MAX_VALUE - 1L).name());
        assertEquals("last", table.pick(Integer.MAX_VALUE).name());
        assertEquals("last", table.pick(table.totalWeight() - 1L).name());
        assertTrue(table.entries().contains(table.roll(new Random(12))));
    }

    @Test
    void takesImmutableSnapshotAndRejectsInvalidPools() {
        ArrayList<Entry> source = new ArrayList<>(List.of(new Entry("only", 1)));
        WeightedTable<Entry> table = new WeightedTable<>(source, Entry::weight);
        source.clear();
        assertEquals("only", table.pick(0).name());
        assertThrows(UnsupportedOperationException.class, () -> table.entries().clear());
        assertThrows(IllegalArgumentException.class,
                () -> new WeightedTable<>(List.of(new Entry("invalid", 0)), Entry::weight));
        WeightedTable<Entry> empty = new WeightedTable<>(List.of(), Entry::weight);
        assertEquals(0, empty.totalWeight());
        assertThrows(IllegalArgumentException.class, () -> empty.roll(new Random(1)));
    }
}
