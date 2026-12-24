package com.trs.reward;

import java.util.List;
import java.util.Random;
import java.util.function.ToIntFunction;

/** A precompiled weighted pool with overflow-safe totals and logarithmic selection. */
public final class WeightedTable<T> {
    private final List<T> entries;
    private final long[] limits;

    public WeightedTable(List<T> entries, ToIntFunction<T> weight) {
        this.entries = List.copyOf(entries);
        limits = new long[this.entries.size()];
        long total = 0L;
        for (int i = 0; i < limits.length; i++) {
            int value = weight.applyAsInt(this.entries.get(i));
            if (value <= 0) throw new IllegalArgumentException("Weights must be positive");
            total = Math.addExact(total, value);
            limits[i] = total;
        }
    }

    public long totalWeight() { return limits.length == 0 ? 0L : limits[limits.length - 1]; }
    public List<T> entries() { return entries; }
    public T roll(Random random) { return pick(random.nextLong(totalWeight())); }

    public T pick(long ticket) {
        if (ticket < 0L || ticket >= totalWeight()) throw new IllegalArgumentException("Ticket outside pool");
        int low = 0;
        int high = limits.length - 1;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (ticket < limits[middle]) high = middle;
            else low = middle + 1;
        }
        return entries.get(low);
    }
}
