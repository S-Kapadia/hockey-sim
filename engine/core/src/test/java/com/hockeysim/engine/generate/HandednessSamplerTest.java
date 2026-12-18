package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hockeysim.engine.model.Handedness;
import com.hockeysim.engine.model.Position;
import com.hockeysim.engine.params.DemographicsParams;
import java.nio.file.Path;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class HandednessSamplerTest {

    private static DemographicsParams loadDemographics() throws Exception {
        var root = new ObjectMapper().readTree(
            Path.of(System.getProperty("paramsDir"), "fitted/demographics.json").toFile());
        return DemographicsParams.fromJson(root);
    }

    @Test
    void skaterLeftShareMatchesThePositionShareWithinTolerance() throws Exception {
        DemographicsParams params = loadDemographics();
        RandomGenerator rng = new java.util.SplittableRandom(23L);

        int n = 2000;
        int leftCount = 0;
        for (int i = 0; i < n; i++) {
            if (HandednessSampler.sampleSkater(Position.D, rng, params) == Handedness.LEFT) {
                leftCount++;
            }
        }
        double observed = leftCount / (double) n;
        double expected = params.shootsLeftShareByPosition().get("D");

        assertTrue(Math.abs(observed - expected) < 0.05,
            "observed left share " + observed + " should be close to expected " + expected);
    }

    @Test
    void sampleSkaterThrowsForGoalie() throws Exception {
        DemographicsParams params = loadDemographics();
        RandomGenerator rng = new java.util.SplittableRandom(29L);

        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
            () -> HandednessSampler.sampleSkater(Position.G, rng, params));
    }

    @Test
    void goalieCatchesRightShareMatchesTheParamWithinTolerance() throws Exception {
        DemographicsParams params = loadDemographics();
        RandomGenerator rng = new java.util.SplittableRandom(31L);

        int n = 2000;
        int rightCount = 0;
        for (int i = 0; i < n; i++) {
            if (HandednessSampler.sampleGoalie(rng, params) == Handedness.RIGHT) {
                rightCount++;
            }
        }
        double observed = rightCount / (double) n;
        double expected = params.goalieCatchesRightShare();

        assertTrue(Math.abs(observed - expected) < 0.03,
            "observed right-catch share " + observed + " should be close to expected " + expected);
    }
}
