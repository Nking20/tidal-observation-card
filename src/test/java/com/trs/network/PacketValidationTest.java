package com.trs.network;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PacketValidationTest {
    @Test
    void cardAndBatchRequestsMustTargetVisibleSlotsAndValidLevels() {
        assertTrue(new InteractCardPayload(11, 3, 0).validFor(12, 12));
        assertFalse(new InteractCardPayload(12, 3, 0).validFor(12, 12));
        assertFalse(new InteractCardPayload(-1, 4, 0).validFor(12, 12));
        assertFalse(new InteractCardPayload(Integer.MAX_VALUE, 7, 0).validFor(24, 12));
        assertFalse(new InteractCardPayload(0, 1, -1).validFor(12, 12));
        assertFalse(new InteractCardPayload(0, 1, 6).validFor(12, 12));
        assertTrue(new InteractCardPayload(12, 5, 2).validFor(24, 12));
        assertFalse(new InteractCardPayload(13, 5, 2).validFor(24, 12));
        assertFalse(new InteractCardPayload(-1, 6, 4).validFor(24, 12));
    }

    @Test
    void closingRequiresASpecificActiveView() {
        int close = InteractCardPayload.ACTION_CLOSE;
        assertTrue(new InteractCardPayload(-1, close, 0, 42, 3).validFor(12, 12));
        assertFalse(new InteractCardPayload(-1, close, 0).validFor(12, 12));
        assertFalse(new InteractCardPayload(-1, close, 0, 42, 0).validFor(12, 12));
        assertFalse(new InteractCardPayload(0, close, 0, 42, 3).validFor(12, 12));
    }

    @Test
    void spinRejectsInvalidActionsAndOrbArguments() {
        assertTrue(new TidalSpinActionPayload(10, 3, 32).validArguments());
        assertFalse(new TidalSpinActionPayload(-1, 4, 0).validArguments());
        assertFalse(new TidalSpinActionPayload(10, 3, 11).validArguments());
        assertFalse(new TidalSpinActionPayload(10, 3, Integer.MAX_VALUE).validArguments());
        assertFalse(new TidalSpinActionPayload(10, 2, 4).validArguments());
        assertFalse(new TidalSpinActionPayload(10, 4, -1).validArguments());
    }
}
