package com.hockeysim.engine.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ArchetypeTest {

    @Test
    void mapsLabelsFromFittedDataExactly() {
        assertEquals(Archetype.DYNAMIC_PLAYMAKER, Archetype.fromLabel("Dynamic Playmaker"));
        assertEquals(Archetype.ELITE_TWO_WAY, Archetype.fromLabel("Elite Two-Way"));
        assertEquals(Archetype.NET_FRONT_GRINDER, Archetype.fromLabel("Net-Front Grinder"));
        assertEquals(Archetype.PHYSICAL_STAY_AT_HOME, Archetype.fromLabel("Physical Stay-at-Home"));
        assertEquals(Archetype.POSITIONAL, Archetype.fromLabel("Positional"));
    }

    @Test
    void rejectsAnUnknownLabel() {
        assertThrows(IllegalArgumentException.class, () -> Archetype.fromLabel("Not An Archetype"));
    }

    @Test
    void groupsMatchDoc02() {
        assertEquals(PlayerGroup.FORWARD, Archetype.SNIPER.group());
        assertEquals(PlayerGroup.DEFENSE, Archetype.SHUTDOWN_D.group());
        assertEquals(PlayerGroup.GOALIE, Archetype.HYBRID.group());
    }

    @Test
    void shapeKeyMatchesTheAuthoredTomlKeys() {
        assertEquals("forward.sniper", Archetype.SNIPER.shapeKey());
        assertEquals("defense.shutdown_d", Archetype.SHUTDOWN_D.shapeKey());
        assertEquals("goalie.hybrid", Archetype.HYBRID.shapeKey());
    }
}
