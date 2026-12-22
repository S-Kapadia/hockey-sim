package com.hockeysim.engine.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

class TeamGamePaceSamplerTest {
    @Test void lognormalPaceHasUnitMeanAndRequestedLogSpread() {
        var random = new SplittableRandom(2026);
        double sum = 0, sumSquares = 0;
        int samples = 100_000;
        for (int i = 0; i < samples; i++) {
            double pace = TeamGamePaceSampler.sample(0.13, random);
            sum += pace; sumSquares += pace * pace;
        }
        double mean = sum / samples;
        double sd = Math.sqrt((sumSquares - samples * mean * mean) / (samples - 1));
        assertEquals(1.0, mean, 0.002);
        assertTrue(sd > 0.128 && sd < 0.132);
    }
}
