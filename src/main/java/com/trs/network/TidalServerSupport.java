package com.trs.network;

import java.util.Random;

/** Shared server-side helpers for card and spin actions. */
final class TidalServerSupport {
    private TidalServerSupport() {}

    static final Random RANDOM = new Random();

    static int saturatingAdd(int left, int right) {
        return (int) Math.min(Integer.MAX_VALUE, (long) Math.max(0, left) + Math.max(0, right));
    }
}
