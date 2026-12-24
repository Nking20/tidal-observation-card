package com.trs.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReleaseClickTest {
    @Test
    void onlyThePressedTargetCanTriggerAndOnlyOnce() {
        var click = new ReleaseClick<String>();
        assertTrue(click.press("observe"));
        assertTrue(click.isPressed("observe"));
        assertFalse(click.release("redeem"));
        assertFalse(click.release("observe"));
        click.press("observe");
        assertTrue(click.release("observe"));
        assertFalse(click.release("observe"));
    }

    @Test
    void cancelledPressDoesNotTrigger() {
        var click = new ReleaseClick<String>();
        click.press("observe");
        click.cancel();
        assertFalse(click.release("observe"));
    }
}
