package com.hockeysim.engine.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GoalieTierTest {

    @Test
    void mapsTheExactProxyLabelsFromRosterTemplates() {
        assertEquals(GoalieTier.ESTABLISHED_NO_1, GoalieTier.fromProxyLabel("Established No. 1"));
        assertEquals(GoalieTier.TANDEM_AVERAGE_STARTER, GoalieTier.fromProxyLabel("Tandem / average starter"));
        assertEquals(GoalieTier.AHL_AND_JUNIOR_DEPTH, GoalieTier.fromProxyLabel("AHL and junior depth"));
    }

    @Test
    void thirtyIsTheGoalieHardFloorNothingIsGeneratedBelowIt() {
        assertEquals(GoalieTier.AHL_AND_JUNIOR_DEPTH, GoalieTier.fromOvr(30));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> GoalieTier.fromOvr(29));
    }
}
