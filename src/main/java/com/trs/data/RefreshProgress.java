package com.trs.data;

import java.util.EnumMap;

/** Stores the newest automatic boundary seen in each time source. */
public final class RefreshProgress {
    public enum Clock { WORLD, REAL_DAY, INTERVAL }

    private final EnumMap<Clock, Long> boundaries = new EnumMap<>(Clock.class);

    public boolean advance(Clock clock, long boundary) {
        if (boundary <= boundary(clock)) return false;
        remember(clock, boundary);
        return true;
    }

    public long boundary(Clock clock) {
        return boundaries.getOrDefault(clock, Long.MIN_VALUE);
    }

    public void remember(Clock clock, long boundary) {
        if (boundary != Long.MIN_VALUE) boundaries.merge(clock, boundary, Math::max);
    }

    public boolean isEmpty() {
        return boundaries.isEmpty();
    }
}
