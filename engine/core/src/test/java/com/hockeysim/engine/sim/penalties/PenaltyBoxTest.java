package com.hockeysim.engine.sim.penalties;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class PenaltyBoxTest {
    @Test void powerPlayGoalEndsMinorButNotMajor() {
        PenaltyBox box = new PenaltyBox();
        box.add(new PenaltyBox.Penalty(120, true, false));
        assertTrue(box.onPowerPlayGoal());
        assertEquals(0, box.activeCount());
        box.add(new PenaltyBox.Penalty(300, false, false));
        assertFalse(box.onPowerPlayGoal());
        assertEquals(1, box.activeCount());
    }
    @Test void doubleMinorGoalEndsOnlyCurrentHalf() {
        PenaltyBox box = new PenaltyBox();
        box.add(new PenaltyBox.Penalty(240, true, true));
        assertTrue(box.onPowerPlayGoal());
        assertEquals(1, box.activeCount());
        assertTrue(box.isShortHanded());
        assertEquals(120, box.oldestRemainingSeconds());
    }
    @Test void coincidentalMinorsRunWithoutCreatingPowerPlay() {
        PenaltyBox home = new PenaltyBox(), away = new PenaltyBox();
        home.addCoincidentalMinor(); away.addCoincidentalMinor();
        assertFalse(home.isShortHanded()); assertFalse(away.isShortHanded());
        assertEquals(1, home.advance(120)); assertEquals(1, away.advance(120));
    }
    @Test void secondMinorMakesFiveOnThreeThenExpiresInOrder() {
        PenaltyBox box = new PenaltyBox();
        box.add(new PenaltyBox.Penalty(120, true, false));
        box.add(new PenaltyBox.Penalty(120, true, false));
        assertEquals(2, box.activeCount());
        assertEquals(2, box.advance(120));
        assertEquals(0, box.activeCount());
        assertEquals(0, box.advance(120));
        assertEquals(0, box.activeCount());
    }
    @Test void thirdMinorQueuesUntilABoxSpotOpens() {
        PenaltyBox box = new PenaltyBox();
        for (int i=0;i<3;i++) box.add(new PenaltyBox.Penalty(120, true, false));
        assertEquals(2, box.activeCount()); assertEquals(1, box.queuedCount());
        assertEquals(2, box.advance(120));
        assertEquals(1, box.activeCount()); assertEquals(0, box.queuedCount());
    }
}
