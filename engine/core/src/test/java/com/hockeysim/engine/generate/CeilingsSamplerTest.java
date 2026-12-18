package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.model.SkaterRatings;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class CeilingsSamplerTest {

    @Test
    void bloomTimingIsAlwaysNull() {
        RandomGenerator rng = new java.util.SplittableRandom(37L);
        var ceilings = CeilingsSampler.forSkater(flatRatings(70), 20, 70, rng);
        assertNull(ceilings.bloomTiming());
    }

    @Test
    void everyGroupCeilingIsAtLeastThatGroupsCurrentRating() {
        RandomGenerator rng = new java.util.SplittableRandom(41L);
        SkaterRatings ratings = flatRatings(70);
        for (int i = 0; i < 100; i++) {
            var c = CeilingsSampler.forSkater(ratings, 20, 70, rng);
            assertTrue(c.skating() >= 70 && c.shooting() >= 70 && c.hockeySense() >= 70);
        }
    }

    @Test
    void headroomShrinksWithAge() {
        RandomGenerator rng = new java.util.SplittableRandom(43L);
        SkaterRatings ratings = flatRatings(70);
        int n = 200;
        long youngSum = 0;
        long oldSum = 0;
        for (int i = 0; i < n; i++) {
            youngSum += CeilingsSampler.forSkater(ratings, 18, 70, rng).shooting();
            oldSum += CeilingsSampler.forSkater(ratings, 34, 70, rng).shooting();
        }
        assertTrue(youngSum > oldSum, "an 18-year-old should have more ceiling headroom than a 34-year-old");
    }

    @Test
    void projectedPotentialIsNotJustCurrentOvrRestated() {
        RandomGenerator rng = new java.util.SplittableRandom(47L);
        SkaterRatings ratings = flatRatings(60);
        boolean sawGrowth = false;
        for (int i = 0; i < 100; i++) {
            if (CeilingsSampler.forSkater(ratings, 19, 60, rng).projectedPotentialOvr() > 60) {
                sawGrowth = true;
            }
        }
        assertTrue(sawGrowth, "a young prospect's projected potential should sometimes exceed current OVR");
    }

    @Test
    void withProjectedPotentialKeepsEveryGroupCeilingRoughlyConsistentWithTheGivenPotential() {
        RandomGenerator rng = new java.util.SplittableRandom(53L);
        int currentOvr = 35;
        int n = 100;
        SkaterRatings ratings = flatRatings(currentOvr);
        long shootingSum = 0;
        long skatingSum = 0;
        for (int i = 0; i < n; i++) {
            var c = CeilingsSampler.forSkaterWithProjectedPotential(ratings, 19, currentOvr, 70, 6.0, rng);
            // Tolerance floor is currentOvr, not an arbitrary margin below the
            // projection: the contaminated-normal mixture's 10%-of-the-time
            // 3x-spread branch can occasionally produce a full "bust" --
            // fatTailedTrueCeiling clamped all the way down to currentOvr --
            // and capAtTrueCeiling then correctly collapses every group
            // ceiling to that same floor (its inner max guarantees a group
            // ceiling is never below that group's own current rating, but
            // nothing stops it from being driven all the way down to it on a
            // severe bust). A fixed "70-25" margin doesn't account for that
            // documented floor and fails intermittently (e.g. i=47 with this
            // exact seed); currentOvr is the true structural guarantee.
            assertTrue(c.shooting() >= currentOvr && c.skating() >= currentOvr,
                "group ceilings should track a given projectedPotentialOvr of 70 (within the fat-tail spread), "
                    + "never below currentOvr");
            assertTrue(c.projectedPotentialOvr() == 70); // the VISIBLE field is never perturbed by the hidden fat tail
            shootingSum += c.shooting();
            skatingSum += c.skating();
        }
        // The per-draw floor above only guards the structural invariant (never
        // below currentOvr) -- it's trivially satisfied even if every ceiling
        // tracked some unrelated low value. Restore the "tracks the GIVEN
        // projection" guarantee with a mean-over-many-draws check: with a
        // tight spread of 6.0, the 90%-branch (sd=6.0) stays close to 70 and
        // only the rare 10%-branch (sd=18.0) pulls it down, clamped at the
        // currentOvr=35 floor. Even a pessimistic mix (e.g. ~90% near 70 and
        // ~10% near the 35 floor) still averages well above 55, which is
        // comfortably clear of currentOvr=35 and meaningfully distinguishes
        // "tracks 70" from "tracks some unrelated low value."
        double meanShooting = (double) shootingSum / n;
        double meanSkating = (double) skatingSum / n;
        assertTrue(meanShooting >= 55.0,
            "mean shooting ceiling over " + n + " draws (" + meanShooting
                + ") should track the given projectedPotentialOvr of 70, not just float near currentOvr");
        assertTrue(meanSkating >= 55.0,
            "mean skating ceiling over " + n + " draws (" + meanSkating
                + ") should track the given projectedPotentialOvr of 70, not just float near currentOvr");
    }

    @Test
    void trueCeilingsAreFatTailedAroundTheProjectionWithRoundDependentSpread() {
        // 2026-12-17 review, third pass: a wide-round-5-to-7 spread (16.0)
        // should occasionally produce a true ceiling far above a modest
        // projection (a "steal"), and a tight top-10 spread (6.0) should
        // occasionally produce one well below its (higher) projection (a
        // "bust") -- both within a large sample, not on every draw.
        RandomGenerator rng = new java.util.SplittableRandom(113L);
        SkaterRatings ratings = flatRatings(38);

        boolean sawALateRoundSteal = false;
        for (int i = 0; i < 500; i++) {
            var c = CeilingsSampler.forSkaterWithProjectedPotential(ratings, 19, 38, 60, 16.0, rng);
            int impliedTrueCeiling = (c.skating() + c.puckSkills() + c.playmaking() + c.shooting()
                + c.hockeySense() + c.defending() + c.physical() + c.faceoffs()) / 8;
            if (impliedTrueCeiling >= 85) {
                sawALateRoundSteal = true;
                break;
            }
        }
        assertTrue(sawALateRoundSteal, "a round 5-7 pick projected at 60 should occasionally ceiling at 85+");

        SkaterRatings topTenRatings = flatRatings(50);
        boolean sawATopTenBust = false;
        for (int i = 0; i < 500; i++) {
            var c = CeilingsSampler.forSkaterWithProjectedPotential(topTenRatings, 19, 50, 83, 6.0, rng);
            int impliedTrueCeiling = (c.skating() + c.puckSkills() + c.playmaking() + c.shooting()
                + c.hockeySense() + c.defending() + c.physical() + c.faceoffs()) / 8;
            if (impliedTrueCeiling < 70) {
                sawATopTenBust = true;
                break;
            }
        }
        assertTrue(sawATopTenBust, "a top-10 pick projected at 83 should occasionally ceiling well below that");
    }

    @Test
    void aBustHasEveryGroupCeilingScaledDownToMatchTheLowTrueCeiling() {
        // Bug this guards against: eightHeadroomsConsistentWith originally
        // only ever scaled headroom UP, never down -- a bust (a low sampled
        // true ceiling, well under a high projection) left every group's
        // headroom at its full unscaled age-based size, so group ceilings
        // silently overshot the true ceiling instead of matching it.
        // capAtTrueCeiling now makes "every group ceiling at or below the
        // true ceiling" a hard guarantee, not just an average-case outcome
        // of the scaling -- this test's tolerance exists for the (rare,
        // flat-ratings-only) case where a group's own current rating sits
        // above the true ceiling, in which case that group's cap is its own
        // current rating instead, per capAtTrueCeiling's inner max.
        RandomGenerator rng = new java.util.SplittableRandom(131L);
        SkaterRatings ratings = flatRatings(60); // every group's current rating is 60

        boolean checkedABust = false;
        for (int i = 0; i < 500 && !checkedABust; i++) {
            var c = CeilingsSampler.forSkaterWithProjectedPotential(ratings, 19, 60, 83, 25.0, rng);
            int[] groups = {c.skating(), c.puckSkills(), c.playmaking(), c.shooting(),
                c.hockeySense(), c.defending(), c.physical(), c.faceoffs()};
            double avgCeiling = java.util.Arrays.stream(groups).average().orElseThrow();
            if (avgCeiling < 70) { // a bust: well below the 83 projection
                checkedABust = true;
                int maxCeiling = java.util.Arrays.stream(groups).max().orElseThrow();
                assertTrue(maxCeiling <= avgCeiling + 5,
                    "every group ceiling should be scaled down together on a bust, not left at full unscaled headroom");
            }
        }
        assertTrue(checkedABust, "never saw a bust in 500 draws -- widen the loop or the spread");
    }

    private SkaterRatings flatRatings(int v) {
        return new SkaterRatings(v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v, v);
    }
}
