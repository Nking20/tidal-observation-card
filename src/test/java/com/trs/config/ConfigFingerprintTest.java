package com.trs.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ConfigFingerprintTest {
    @Test
    void tracksBothDocumentContentAndBoundaries() {
        assertEquals(ConfigFingerprint.of("潮汐", "pool"), ConfigFingerprint.of("潮汐", "pool"));
        assertNotEquals(ConfigFingerprint.of("levels", "pool"), ConfigFingerprint.of("levels", "changed"));
        assertNotEquals(ConfigFingerprint.of("ab", "c"), ConfigFingerprint.of("a", "bc"));
        assertNotEquals(ConfigFingerprint.of("a"), ConfigFingerprint.of("a", ""));
        assertEquals(64, ConfigFingerprint.of("潮汐").length());
    }
}
