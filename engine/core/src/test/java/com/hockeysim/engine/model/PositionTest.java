package com.hockeysim.engine.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class PositionTest {

    @Test
    void normalizesRosterLetterCodes() {
        assertEquals(Position.LW, Position.normalize("L"));
        assertEquals(Position.RW, Position.normalize("R"));
        assertEquals(Position.C, Position.normalize("C"));
        assertEquals(Position.D, Position.normalize("D"));
        assertEquals(Position.G, Position.normalize("G"));
    }

    @Test
    void normalizesProspectTwoLetterCodes() {
        assertEquals(Position.LW, Position.normalize("LW"));
        assertEquals(Position.RW, Position.normalize("RW"));
    }

    @Test
    void rejectsAnUnknownCode() {
        assertThrows(IllegalArgumentException.class, () -> Position.normalize("X"));
    }

    @Test
    void groupsPositionsCorrectly() {
        assertEquals(PlayerGroup.FORWARD, Position.C.group());
        assertEquals(PlayerGroup.DEFENSE, Position.D.group());
        assertEquals(PlayerGroup.GOALIE, Position.G.group());
    }
}
