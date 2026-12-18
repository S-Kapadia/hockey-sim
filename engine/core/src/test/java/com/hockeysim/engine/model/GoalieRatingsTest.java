package com.hockeysim.engine.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GoalieRatingsTest {

    @Test
    void clampsEveryFieldToZeroToOneHundred() {
        GoalieRatings ratings = new GoalieRatings(150, -10, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50, 50);

        assertEquals(100, ratings.angles());
        assertEquals(0, ratings.tracking());
    }
}
