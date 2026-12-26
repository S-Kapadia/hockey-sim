package com.hockeysim.engine.sim.shots;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class D2cScoringAttributionModelTest {
    @Test
    void dAssistShareFactorScalesFittedOdds() {
        double fitted = 0.266;
        double factor = 0.9;
        double expectedOdds = fitted / (1 - fitted) * factor;
        double expected = expectedOdds / (1 + expectedOdds);

        assertEquals(expected, D2cScoringAttributionModel.adjustDShare(fitted, factor), 1e-12);
        assertTrue(D2cScoringAttributionModel.adjustDShare(fitted, factor) < fitted);
        assertEquals(fitted, D2cScoringAttributionModel.adjustDShare(fitted, 1.0), 1e-12);
    }
}
