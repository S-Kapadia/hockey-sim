package com.hockeysim.engine.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class SkaterRatingsTest {

    @Test
    void clampsEveryFieldToZeroToOneHundred() {
        SkaterRatings ratings = new SkaterRatings(
            150, -10, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50);

        assertEquals(100, ratings.topSpeed());
        assertEquals(0, ratings.acceleration());
    }

    @Test
    void implementsRatingsSnapshot() {
        SkaterRatings ratings = flat(50);
        assertThrows(ClassCastException.class, () -> { GoalieRatings g = (GoalieRatings) (RatingsSnapshot) ratings; });
    }

    private SkaterRatings flat(int v) {
        return new SkaterRatings(v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v);
    }
}
