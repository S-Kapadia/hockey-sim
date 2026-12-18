package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.DraftAgeTargetsParams;
import java.nio.file.Path;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.tomlj.Toml;

class ProspectOvrSamplerTest {

    private final DraftAgeTargetsParams params = loadParams();

    private static DraftAgeTargetsParams loadParams() {
        try {
            return DraftAgeTargetsParams.fromToml(
                Toml.parse(Path.of(System.getProperty("paramsDir"), "authored/draft_age_targets.toml")));
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void pickFiveFallsInTheRestOfTopTenBand() {
        RandomGenerator rng = new java.util.SplittableRandom(97L);
        for (int i = 0; i < 100; i++) {
            var result = ProspectOvrSampler.sample(5, 18, false, rng, params);
            assertTrue(result.ovrAt18() >= 46 && result.ovrAt18() <= 55);
            assertTrue(result.projectedPotentialOvr() >= 78 && result.projectedPotentialOvr() <= 88);
        }
    }

    @Test
    void lateRoundPicksFallInTheRounds6To7Band() {
        RandomGenerator rng = new java.util.SplittableRandom(101L);
        for (int i = 0; i < 100; i++) {
            var result = ProspectOvrSampler.sample(200, 18, false, rng, params);
            assertTrue(result.ovrAt18() >= 25 && result.ovrAt18() <= 32);
        }
    }

    @Test
    void noDraftLinkageFallsBackToRounds3To5() {
        RandomGenerator rng = new java.util.SplittableRandom(103L);
        for (int i = 0; i < 100; i++) {
            var result = ProspectOvrSampler.sample(null, 18, false, rng, params);
            assertTrue(result.ovrAt18() >= 30 && result.ovrAt18() <= 38);
        }
    }

    @Test
    void currentOvrGrowsWithYearsSinceDraftButNeverExceedsProjectedPotential() {
        RandomGenerator rng = new java.util.SplittableRandom(107L);
        for (int i = 0; i < 100; i++) {
            var at18 = ProspectOvrSampler.sample(65, 18, false, rng, params);
            var at22 = ProspectOvrSampler.sample(65, 22, false, rng, params);
            assertTrue(at22.currentOvr() >= at18.currentOvr() - 2); // same band, growth should trend up
            assertTrue(at22.currentOvr() <= at22.projectedPotentialOvr());
        }
    }

    @Test
    void goalieResultsNeverFallBelowTheGoalieFloor() {
        RandomGenerator rng = new java.util.SplittableRandom(109L);
        for (int i = 0; i < 100; i++) {
            var result = ProspectOvrSampler.sample(200, 18, true, rng, params);
            assertTrue(result.currentOvr() >= 30 && result.ovrAt18() >= 30);
        }
    }
}
