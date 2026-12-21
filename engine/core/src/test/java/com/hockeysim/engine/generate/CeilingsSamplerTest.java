package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.model.SkaterRatings;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class CeilingsSamplerTest {
    @Test
    void bloomTimingIsAlwaysNull() {
        var ceilings = CeilingsSampler.forSkater(flatRatings(70), 20, 70, new java.util.SplittableRandom(37L));
        assertNull(ceilings.bloomTiming());
    }

    @Test
    void ceilingsAreAtLeastCurrentRatingAndEqualIsRareForYoungPlayers() {
        RandomGenerator rng = new java.util.SplittableRandom(41L);
        int equalCount = 0;
        for (int i = 0; i < 100; i++) {
            var c = CeilingsSampler.forSkaterWithProjectedPotential(flatRatings(70), 19, 70, 85, 6.0, rng);
            int[] groups = groups(c);
            for (int group : groups) {
                assertTrue(group >= 70 && group <= 100);
                if (group == 70) equalCount++;
            }
        }
        assertTrue(equalCount <= 40, "exact-current group ceilings should remain uncommon: " + equalCount);
    }

    @Test
    void headroomShrinksWithAge() {
        RandomGenerator rng = new java.util.SplittableRandom(43L);
        long youngSum = 0;
        long oldSum = 0;
        for (int i = 0; i < 200; i++) {
            youngSum += CeilingsSampler.forSkater(flatRatings(70), 18, 70, rng).shooting();
            oldSum += CeilingsSampler.forSkater(flatRatings(70), 34, 70, rng).shooting();
        }
        assertTrue(youngSum > oldSum);
    }

    @Test
    void projectedPotentialIsNotJustCurrentOvrRestated() {
        RandomGenerator rng = new java.util.SplittableRandom(47L);
        boolean sawGrowth = false;
        for (int i = 0; i < 100; i++) {
            if (CeilingsSampler.forSkater(flatRatings(60), 19, 60, rng).projectedPotentialOvr() > 60) {
                sawGrowth = true;
            }
        }
        assertTrue(sawGrowth);
    }

    @Test
    void projectedPotentialDoesNotPullGroupCeilingsBelowCurrentRatings() {
        RandomGenerator rng = new java.util.SplittableRandom(53L);
        for (int i = 0; i < 100; i++) {
            var c = CeilingsSampler.forSkaterWithProjectedPotential(flatRatings(38), 19, 38, 70, 25.0, rng);
            for (int group : groups(c)) {
                assertTrue(group >= 38 && group <= 100);
            }
            assertTrue(c.projectedPotentialOvr() == 70);
        }
    }

    private static int[] groups(com.hockeysim.engine.model.Ceilings c) {
        return new int[] {c.skating(), c.puckSkills(), c.playmaking(), c.shooting(), c.hockeySense(),
            c.defending(), c.physical(), c.faceoffs()};
    }

    private static SkaterRatings flatRatings(int v) {
        return new SkaterRatings(v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v);
    }
}
