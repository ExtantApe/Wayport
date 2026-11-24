package com.extantape.wayport;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StillTrackerTest {
    @Test
    void standingStillForLongEnoughCounts() {
        StillTracker t = new StillTracker();
        assertFalse(t.look(1, 64, 1));
        assertFalse(t.look(1, 64, 1));
        assertFalse(t.look(1.02, 64, 1));
        assertTrue(t.look(1, 64, 1));
    }

    @Test
    void walkingThroughNeverCounts() {
        StillTracker t = new StillTracker();
        for (int i = 0; i < 40; i++) assertFalse(t.look(1 + i * 0.2, 64, 1));
    }

    @Test
    void movingAgainStartsTheWaitOver() {
        StillTracker t = new StillTracker();
        for (int i = 0; i < 4; i++) t.look(1, 64, 1);
        assertFalse(t.look(2, 64, 1));
        assertFalse(t.look(2, 64, 1));
        assertFalse(t.look(2, 64, 1));
        assertTrue(t.look(2, 64, 1));
    }
}
