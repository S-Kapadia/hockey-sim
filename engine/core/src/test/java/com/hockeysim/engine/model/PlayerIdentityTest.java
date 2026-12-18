package com.hockeysim.engine.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class PlayerIdentityTest {

    @Test
    void secondaryPositionFamiliarityDefaultsToZeroWhenNoSecondaryPosition() {
        PlayerIdentity identity = new PlayerIdentity(
            "Erik", "Nilsson", "SWE", java.time.LocalDate.of(2000, 3, 4), "Stockholm", "Stockholm County",
            185, 88, Handedness.LEFT, Position.C, null, 0.0, 97);

        assertNull(identity.secondaryPosition());
        assertEquals(0.0, identity.secondaryPositionFamiliarity());
    }

    @Test
    void rejectsNonZeroFamiliarityWithNoSecondaryPosition() {
        assertThrows(IllegalArgumentException.class, () -> new PlayerIdentity(
            "Erik", "Nilsson", "SWE", java.time.LocalDate.of(2000, 3, 4), "Stockholm", "Stockholm County",
            185, 88, Handedness.LEFT, Position.C, null, 0.5, 97));
    }
}
