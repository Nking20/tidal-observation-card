package com.trs.client;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RingSectorGeometryTest {
    @Test
    void cachedSectorsCoverRingExactlyOnceAndMatchHitTesting() {
        int inner = 13;
        int outer = 29;
        Map<Long, Integer> coverage = new HashMap<>();
        for (int sector = 0; sector < 4; sector++) {
            List<RingSectorGeometry.Span> spans = RingSectorGeometry.spans(inner, outer, sector);
            assertSame(spans, RingSectorGeometry.spans(inner, outer, sector));
            for (RingSectorGeometry.Span span : spans) {
                assertTrue(span.width() > 0);
                for (int x = span.x(); x < span.x() + span.width(); x++) {
                    assertEquals(sector, RingSectorGeometry.sectorAt(x, span.y()));
                    coverage.merge(key(x, span.y()), 1, Integer::sum);
                }
            }
        }
        for (int y = -outer; y <= outer; y++) {
            for (int x = -outer; x <= outer; x++) {
                int square = x * x + y * y;
                int expected = square >= inner * inner && square <= outer * outer ? 1 : 0;
                assertEquals(expected, coverage.getOrDefault(key(x, y), 0));
            }
        }
    }

    @Test
    void cardinalDirectionsMatchTheFourOrbActions() {
        assertEquals(0, RingSectorGeometry.sectorAt(0, -1));
        assertEquals(1, RingSectorGeometry.sectorAt(1, 0));
        assertEquals(2, RingSectorGeometry.sectorAt(0, 1));
        assertEquals(3, RingSectorGeometry.sectorAt(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> RingSectorGeometry.spans(-1, 10, 0));
        assertThrows(IllegalArgumentException.class, () -> RingSectorGeometry.spans(11, 10, 0));
        assertThrows(IllegalArgumentException.class, () -> RingSectorGeometry.spans(1, 257, 0));
    }

    @Test
    void carvedJadePetalsHaveEvenGapsAndNoOverlappingPixels() {
        int inner = 34;
        int outer = 84;
        int gap = 3;
        Map<Long, Integer> coverage = new HashMap<>();
        int expectedArea = -1;
        for (int sector = 0; sector < 4; sector++) {
            List<RingSectorGeometry.Span> spans = RingSectorGeometry.spans(inner, outer, sector, gap);
            assertSame(spans, RingSectorGeometry.spans(inner, outer, sector, gap));
            int area = 0;
            for (RingSectorGeometry.Span span : spans) {
                for (int x = span.x(); x < span.x() + span.width(); x++) {
                    int y = span.y();
                    assertEquals(sector, RingSectorGeometry.sectorAt(x, y));
                    assertTrue(Math.abs(Math.abs(x) - Math.abs(y)) >= gap * Math.sqrt(2));
                    assertNull(coverage.put(key(x, y), sector));
                    area++;
                }
            }
            if (expectedArea == -1) expectedArea = area;
            assertEquals(expectedArea, area);
        }
        assertTrue(expectedArea > 4000);
        assertFalse(coverage.containsKey(key(42, 42)));
        assertFalse(coverage.containsKey(key(-42, -42)));
    }

    private static long key(int x, int y) { return ((long) x << 32) | (y & 0xffffffffL); }
}
