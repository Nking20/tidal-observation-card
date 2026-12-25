package com.trs.network;

import java.util.ArrayDeque;

/** Spaces short feedback so multiple messages in one tick do not overwrite one another. */
final class ActionBarQueue<T> {
    static final int DISPLAY_TICKS = 40;
    static final int MAX_PENDING = 64;
    private final ArrayDeque<T> pending = new ArrayDeque<>();
    private long nextAllowedTick = Long.MIN_VALUE;

    void offer(T message) {
        // Keep the newest feedback if pathological traffic fills the bounded queue.
        if (pending.size() >= MAX_PENDING) pending.removeFirst();
        pending.addLast(message);
    }

    T poll(long tick) {
        if (pending.isEmpty() || tick < nextAllowedTick) return null;
        nextAllowedTick = tick + DISPLAY_TICKS;
        return pending.removeFirst();
    }

    boolean isIdle(long tick) {
        return pending.isEmpty() && tick >= nextAllowedTick;
    }
}
