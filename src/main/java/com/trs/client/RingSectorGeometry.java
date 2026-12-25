package com.trs.client;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/** Immutable scanlines; geometry is calculated once, never per rendered frame. */
public final class RingSectorGeometry {
    private static final ConcurrentHashMap<Key, List<Span>> CACHE = new ConcurrentHashMap<>();
    private RingSectorGeometry() {}

    public static List<Span> spans(int inner, int outer, int sector) {
        return spans(inner, outer, sector, 0);
    }

    /** A real diagonal seam between carved jade segments. The ungapped overload
     *  remains the logical ring mask for hit testing. */
    public static List<Span> spans(int inner, int outer, int sector, int gap) {
        if (inner < 0 || outer < inner || outer > 256 || sector < 0 || sector > 3 || gap < 0 || gap > outer) {
            throw new IllegalArgumentException("Invalid ring geometry");
        }
        return CACHE.computeIfAbsent(new Key(inner, outer, sector, gap), RingSectorGeometry::build);
    }

    public static int sectorAt(double x, double y) {
        double angle = Math.toDegrees(Math.atan2(y, x));
        if (angle < -135.0D) angle += 360.0D;
        return Math.min(3, (int) ((angle + 135.0D) / 90.0D));
    }

    private static List<Span> build(Key key) {
        List<Span> spans = new ArrayList<>();
        for (int y = -key.outer; y <= key.outer; y++) {
            int start = Integer.MIN_VALUE;
            for (int x = -key.outer; x <= key.outer + 1; x++) {
                int distance = x * x + y * y;
                boolean inside = x <= key.outer && distance >= key.inner * key.inner
                        && distance <= key.outer * key.outer && sectorAt(x, y) == key.sector
                        && (key.gap == 0 || Math.abs(Math.abs(x) - Math.abs(y)) >= key.gap * Math.sqrt(2.0));
                if (inside && start == Integer.MIN_VALUE) start = x;
                if (!inside && start != Integer.MIN_VALUE) {
                    spans.add(new Span(start, y, x - start));
                    start = Integer.MIN_VALUE;
                }
            }
        }
        return List.copyOf(spans);
    }

    private record Key(int inner, int outer, int sector, int gap) {}
    public record Span(int x, int y, int width) {}
}
