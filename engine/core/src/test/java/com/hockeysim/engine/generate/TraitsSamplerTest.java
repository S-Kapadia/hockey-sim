package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.model.Archetype;
import com.hockeysim.engine.params.TraitsParams;
import java.nio.file.Path;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.tomlj.Toml;

class TraitsSamplerTest {

    private final TraitsParams params = TraitsParams.fromToml(parseToml("authored/traits.toml"));

    private static org.tomlj.TomlParseResult parseToml(String relativePath) {
        try {
            return Toml.parse(Path.of(System.getProperty("paramsDir"), relativePath));
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void highFightingRelativeToOwnOvrCorrelatesWithHotTemperamentOnAverage() {
        RandomGenerator rng = new java.util.SplittableRandom(23L);
        int n = 300;
        double sumHighFighting = 0;
        double sumLowFighting = 0;
        for (int i = 0; i < n; i++) {
            sumHighFighting += TraitsSampler.sample(
                Archetype.ENFORCER, 70, 90, 70, 70, 70, null, rng, params).temperament();
            sumLowFighting += TraitsSampler.sample(
                Archetype.ENFORCER, 70, 10, 70, 70, 70, null, rng, params).temperament();
        }
        assertTrue(sumHighFighting / n < sumLowFighting / n); // higher relative fighting -> lower (hotter) temperament
    }

    @Test
    void agitatorsRunHotterOnAverageThanEliteTwoWayPlayers() {
        RandomGenerator rng = new java.util.SplittableRandom(29L);
        int n = 300;
        double agitatorSum = 0;
        double eliteTwoWaySum = 0;
        for (int i = 0; i < n; i++) {
            agitatorSum += TraitsSampler.sample(
                Archetype.AGITATOR, 70, 70, 70, 70, 70, null, rng, params).temperament();
            eliteTwoWaySum += TraitsSampler.sample(
                Archetype.ELITE_TWO_WAY, 70, 70, 70, 70, 70, null, rng, params).temperament();
        }
        assertTrue(agitatorSum / n < eliteTwoWaySum / n);
    }

    @Test
    void everyTraitStaysInZeroToOneHundred() {
        RandomGenerator rng = new java.util.SplittableRandom(31L);
        for (int i = 0; i < 100; i++) {
            var t = TraitsSampler.sample(Archetype.ENFORCER, 70, 95, 50, 50, 50, null, rng, params);
            assertTrue(t.temperament() >= 0 && t.temperament() <= 100);
            assertTrue(t.greed() >= 0 && t.greed() <= 100);
        }
    }

    @Test
    void nullRatingsAreSkippedNotTreatedAsZero() {
        // A goalie has no fighting/offensive-awareness/defensive-positioning
        // ratings -- passing null for all three must not crash and must not
        // drag temperament/adaptability toward "hot" the way a sentinel 0
        // rating would have under the old implementation.
        RandomGenerator rng = new java.util.SplittableRandom(37L);
        int n = 300;
        double sum = 0;
        for (int i = 0; i < n; i++) {
            sum += TraitsSampler.sample(Archetype.HYBRID, 70, null, 70, null, null, null, rng, params).temperament();
        }
        double mean = sum / n;
        // A null fighting rating must be skipped entirely, leaving temperament at its
        // own unconditioned mean (60, see [trait.temperament] in traits.toml). If a
        // regression silently treated null as 0, the negative temperament/fighting rho
        // (-0.25) would push the z-score sharply positive (since rz = (0-ovr)/15 is a
        // large negative number and the correlation flips its sign), landing well above
        // 60 -- so a tight tolerance around 60 actually discriminates correct behavior
        // from that bug, unlike a loose "> 50" check.
        assertTrue(Math.abs(mean - 60.0) < 3.0,
            "with no fighting correlation applied, temperament should sit near its own mean (60), not skewed hot: was " + mean);
    }

    @Test
    void ratingCorrelationsAreRelativeToThePlayersOwnOvrNotAnAbsoluteScale() {
        RandomGenerator rng = new java.util.SplittableRandom(41L);
        int n = 300;
        double lowOvrNeutralSum = 0;
        double highOvrNeutralSum = 0;
        for (int i = 0; i < n; i++) {
            // fighting == ovr in both cases -- "neutral" relative to own quality,
            // despite one being a 35 OVR tweener and the other a 90 OVR star.
            lowOvrNeutralSum += TraitsSampler.sample(
                Archetype.GRINDER, 35, 35, 35, 35, 35, null, rng, params).temperament();
            highOvrNeutralSum += TraitsSampler.sample(
                Archetype.GRINDER, 90, 90, 90, 90, 90, null, rng, params).temperament();
        }
        assertTrue(Math.abs(lowOvrNeutralSum / n - highOvrNeutralSum / n) < 3.0,
            "relative-neutral fighting should give similar temperament regardless of the player's absolute OVR");
    }

    @Test
    void presetConsistencyIsUsedExactlyAsGiven() {
        RandomGenerator rng = new java.util.SplittableRandom(43L);
        for (int i = 0; i < 20; i++) {
            var t = TraitsSampler.sample(Archetype.POSITIONAL, 70, null, 70, null, null, 77, rng, params);
            assertEquals(77, t.consistency());
        }
    }
}
