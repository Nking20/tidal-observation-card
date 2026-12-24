package com.trs.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EditorScrollbarTest {
    @Test
    void dragKeepsTheGrabPointAndClampsAtBothEnds() {
        var scrollbar = new EditorScrollbar(20, 30, 144, 6);
        int max = 23;
        int scroll = 9;
        int thumbTop = scrollbar.thumbTop(scroll, max);
        assertTrue(scrollbar.contains(22, thumbTop + 4));
        assertEquals(scroll, scrollbar.press(thumbTop + 4, scroll, max));
        assertEquals(scroll, scrollbar.drag(thumbTop + 4, max));
        assertEquals(max, scrollbar.drag(1000, max));
        assertEquals(0, scrollbar.drag(0, max));
        scrollbar.release();
        assertFalse(scrollbar.dragging());
    }

    @Test
    void trackClickJumpsAndAnEmptyRangeDoesNotStartDragging() {
        var scrollbar = new EditorScrollbar(20, 30, 144, 6);
        assertEquals(0, scrollbar.press(170, 0, 0));
        assertFalse(scrollbar.dragging());
        assertEquals(23, scrollbar.press(170, 0, 23));
        assertTrue(scrollbar.dragging());
    }
}
