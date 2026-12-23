package com.hockeysim.cli;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CalibrationSmokeGateTest {
    @Test
    void ratesPassAtTwoPercentagePointsAndFailBeyond() {
        assertTrue(SimulateSeasonCommand.withinTolerance(0.20374, 0.22374, 0.02));
        assertTrue(SimulateSeasonCommand.withinTolerance(0.24374, 0.22374, 0.02));
        assertFalse(SimulateSeasonCommand.withinTolerance(0.20373, 0.22374, 0.02));
        assertFalse(SimulateSeasonCommand.withinTolerance(0.24375, 0.22374, 0.02));
    }
}
