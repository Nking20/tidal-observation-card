package com.trs.network;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ActionBarQueueTest {
    @Test void simultaneousFeedbackIsDisplayedInOrderWithoutOverwrite() {
        ActionBarQueue<String> queue = new ActionBarQueue<>();
        queue.offer("refresh");
        queue.offer("passive");
        queue.offer("compensation");
        assertEquals("refresh", queue.poll(100));
        assertNull(queue.poll(100));
        assertNull(queue.poll(139));
        assertEquals("passive", queue.poll(140));
        assertEquals("compensation", queue.poll(180));
        assertFalse(queue.isIdle(219));
        assertTrue(queue.isIdle(220));
    }

    @Test void identicalRewardsFromDistinctTransactionsAreNotDropped() {
        ActionBarQueue<String> queue = new ActionBarQueue<>();
        queue.offer("compensation");
        queue.offer("compensation");
        assertEquals("compensation", queue.poll(1));
        assertNull(queue.poll(2));
        assertEquals("compensation", queue.poll(41));
    }

    @Test void backlogIsBounded() {
        ActionBarQueue<Integer> queue = new ActionBarQueue<>();
        for (int i = 0; i <= ActionBarQueue.MAX_PENDING; i++) queue.offer(i);
        assertEquals(Integer.valueOf(1), queue.poll(0));
    }
}
