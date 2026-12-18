package com.hockeysim.engine.generate;

import com.hockeysim.engine.model.Ceilings;
import com.hockeysim.engine.model.GoalieRatings;
import com.hockeysim.engine.model.SkaterRatings;
import java.util.random.RandomGenerator;

public final class CeilingsSampler {
    private static final double REALIZATION_FACTOR = 0.5;

    private CeilingsSampler() {}

    public static Ceilings forSkater(SkaterRatings r, int age, int currentOvr, RandomGenerator rng) {
        int skatingCurrent = avg(r.topSpeed(), r.acceleration(), r.agility(), r.balance(), r.stamina());
        int puckSkillsCurrent = avg(r.stickhandling(), r.puckProtection(), r.handEye());
        int playmakingCurrent = avg(r.passingAccuracy(), r.vision());
        int shootingCurrent = avg(r.wristShotAccuracy(), r.release(), r.slapShotPower(), r.slapShotAccuracy());
        int hockeySenseCurrent = avg(r.offensiveAwareness(), r.defensivePositioning(), r.poise());
        int defendingCurrent = avg(r.stickChecking(), r.shotBlocking(), r.gapControl());
        int physicalCurrent = avg(r.strength(), r.bodyChecking(), r.fighting());
        int faceoffsCurrent = r.faceoffs();

        int[] headrooms = eightHeadrooms(age, rng);
        double avgHeadroom = average(headrooms);

        return new Ceilings(
            skatingCurrent + headrooms[0], puckSkillsCurrent + headrooms[1], playmakingCurrent + headrooms[2],
            shootingCurrent + headrooms[3], hockeySenseCurrent + headrooms[4], defendingCurrent + headrooms[5],
            physicalCurrent + headrooms[6], faceoffsCurrent + headrooms[7],
            null, // decision 23 -- bloom timing open until D2/E4
            projectedPotential(currentOvr, avgHeadroom, rng));
    }

    // Goalies don't have 1:1 analogues for playmaking/shooting/faceoffs --
    // playmaking uses rebound control, shooting uses breakaway composure
    // (the closest "reads a 1-on-1 situation" analogues), faceoffs falls
    // back to currentOvr (headroom only, no specific current rating to
    // anchor to). Flagged for D3 review as an approximation.
    public static Ceilings forGoalie(GoalieRatings r, int age, int currentOvr, RandomGenerator rng) {
        int skatingCurrent = avg(r.lateralMovement(), r.recovery());
        int puckSkillsCurrent = r.puckHandling();
        int playmakingCurrent = r.reboundControl();
        int shootingCurrent = r.breakaways();
        int hockeySenseCurrent = avg(r.angles(), r.tracking());
        int defendingCurrent = avg(r.gloveHigh(), r.gloveLow(), r.blockerHigh(), r.blockerLow(), r.fiveHole());
        int physicalCurrent = avg(r.stamina(), r.poise());
        int faceoffsCurrent = currentOvr;

        int[] headrooms = eightHeadrooms(age, rng);
        double avgHeadroom = average(headrooms);

        return new Ceilings(
            skatingCurrent + headrooms[0], puckSkillsCurrent + headrooms[1], playmakingCurrent + headrooms[2],
            shootingCurrent + headrooms[3], hockeySenseCurrent + headrooms[4], defendingCurrent + headrooms[5],
            physicalCurrent + headrooms[6], faceoffsCurrent + headrooms[7],
            null,
            projectedPotential(currentOvr, avgHeadroom, rng));
    }

    // Revised again (2026-12-17 review, third pass): projectedPotentialOvr
    // (the visible, doc-05-shaped consensus estimate from ProspectOvrSampler,
    // Task B13) is NOT the hidden true ceiling -- doc 02: "True ceilings are
    // hidden... Projected Potential is the league's noisy consensus estimate
    // of future OVR... compared against actual peak to label busts/steals."
    // The 8 group ceiling fields below are built around a separately-sampled
    // TRUE ceiling (fat-tailed around the projection, spread widening by
    // round via ceilingSpreadSd), while the stored projectedPotentialOvr
    // field stays exactly the given consensus estimate, unperturbed.
    public static Ceilings forSkaterWithProjectedPotential(
            SkaterRatings r, int age, int currentOvr, int projectedPotentialOvr, double ceilingSpreadSd,
            RandomGenerator rng) {
        int trueCeilingOvr = fatTailedTrueCeiling(projectedPotentialOvr, ceilingSpreadSd, currentOvr, rng);
        int[] headrooms = eightHeadroomsConsistentWith(age, currentOvr, trueCeilingOvr, rng);
        // Decision (2026-12-17 review, fifth pass): the average-headroom
        // scaling above makes the MEAN group ceiling track trueCeilingOvr,
        // but with 8 independently-noised headroom draws some individual
        // group can still land above it after scaling. Cap each group
        // explicitly so EVERY group ceiling is structurally guaranteed at or
        // below the true ceiling (never below that group's own current
        // rating either, via the inner max).
        return new Ceilings(
            capAtTrueCeiling(avg(r.topSpeed(), r.acceleration(), r.agility(), r.balance(), r.stamina()), headrooms[0], trueCeilingOvr),
            capAtTrueCeiling(avg(r.stickhandling(), r.puckProtection(), r.handEye()), headrooms[1], trueCeilingOvr),
            capAtTrueCeiling(avg(r.passingAccuracy(), r.vision()), headrooms[2], trueCeilingOvr),
            capAtTrueCeiling(avg(r.wristShotAccuracy(), r.release(), r.slapShotPower(), r.slapShotAccuracy()), headrooms[3], trueCeilingOvr),
            capAtTrueCeiling(avg(r.offensiveAwareness(), r.defensivePositioning(), r.poise()), headrooms[4], trueCeilingOvr),
            capAtTrueCeiling(avg(r.stickChecking(), r.shotBlocking(), r.gapControl()), headrooms[5], trueCeilingOvr),
            capAtTrueCeiling(avg(r.strength(), r.bodyChecking(), r.fighting()), headrooms[6], trueCeilingOvr),
            capAtTrueCeiling(r.faceoffs(), headrooms[7], trueCeilingOvr),
            null, projectedPotentialOvr);
    }

    public static Ceilings forGoalieWithProjectedPotential(
            GoalieRatings r, int age, int currentOvr, int projectedPotentialOvr, double ceilingSpreadSd,
            RandomGenerator rng) {
        int trueCeilingOvr = fatTailedTrueCeiling(projectedPotentialOvr, ceilingSpreadSd, currentOvr, rng);
        int[] headrooms = eightHeadroomsConsistentWith(age, currentOvr, trueCeilingOvr, rng);
        return new Ceilings(
            capAtTrueCeiling(avg(r.lateralMovement(), r.recovery()), headrooms[0], trueCeilingOvr),
            capAtTrueCeiling(r.puckHandling(), headrooms[1], trueCeilingOvr),
            capAtTrueCeiling(r.reboundControl(), headrooms[2], trueCeilingOvr),
            capAtTrueCeiling(r.breakaways(), headrooms[3], trueCeilingOvr),
            capAtTrueCeiling(avg(r.angles(), r.tracking()), headrooms[4], trueCeilingOvr),
            capAtTrueCeiling(avg(r.gloveHigh(), r.gloveLow(), r.blockerHigh(), r.blockerLow(), r.fiveHole()), headrooms[5], trueCeilingOvr),
            capAtTrueCeiling(avg(r.stamina(), r.poise()), headrooms[6], trueCeilingOvr),
            capAtTrueCeiling(currentOvr, headrooms[7], trueCeilingOvr),
            null, projectedPotentialOvr);
    }

    // groupCurrent + headroom, capped so it never exceeds the true ceiling --
    // unless the true ceiling is itself below this group's current rating,
    // in which case the group's current rating wins (a ceiling can never be
    // below current ability; see the forSkater/forGoalie "never below
    // current ratings" invariant this preserves even under the cap).
    private static int capAtTrueCeiling(int groupCurrent, int headroom, int trueCeilingOvr) {
        return Math.min(groupCurrent + headroom, Math.max(groupCurrent, trueCeilingOvr));
    }

    // Fat tail via a contaminated-normal mixture: 90% of the time a draw at
    // the given (round-dependent) spread, 10% of the time a draw at 3x that
    // spread -- cheap way to get occasional large outliers in both
    // directions (steals AND busts) without a heavier-tailed distribution
    // implementation. Clamped to [currentOvr, 100] -- a ceiling can't be
    // below current ability.
    private static int fatTailedTrueCeiling(
            int projectedPotentialOvr, double spreadSd, int currentOvr, RandomGenerator rng) {
        double sd = rng.nextDouble() < 0.1 ? spreadSd * 3.0 : spreadSd;
        double delta = rng.nextGaussian() * sd;
        return Math.max(currentOvr, Math.min(100, (int) Math.round(projectedPotentialOvr + delta)));
    }

    private static int[] eightHeadroomsConsistentWith(
            int age, int currentOvr, int trueCeilingOvr, RandomGenerator rng) {
        int[] headrooms = eightHeadrooms(age, rng);
        double requiredAvgHeadroom = Math.max(0, trueCeilingOvr - currentOvr);
        double actualAvg = average(headrooms);
        // Fix (2026-12-17 review, fourth pass): scale in BOTH directions.
        // The original only scaled UP when required > actual, so a bust (a
        // low sampled true ceiling, well under a high projection) left every
        // group's headroom at its full unscaled age-based size -- group
        // ceilings silently overshot the true ceiling instead of matching
        // it. Scaling down too makes a bust's group ceilings track the low
        // true ceiling just as faithfully as a steal's track the high one.
        if (actualAvg > 0) {
            double scale = requiredAvgHeadroom / actualAvg;
            for (int i = 0; i < headrooms.length; i++) {
                headrooms[i] = (int) Math.round(headrooms[i] * scale);
            }
        } else if (requiredAvgHeadroom > 0) {
            // All 8 unscaled draws happened to round to 0 (possible at old
            // ages where mean headroom is tiny) -- distribute the required
            // headroom flatly instead of dividing by zero.
            for (int i = 0; i < headrooms.length; i++) {
                headrooms[i] = (int) Math.round(requiredAvgHeadroom);
            }
        }
        return headrooms;
    }

    private static int[] eightHeadrooms(int age, RandomGenerator rng) {
        int[] headrooms = new int[8];
        for (int i = 0; i < 8; i++) {
            headrooms[i] = headroom(age, rng);
        }
        return headrooms;
    }

    // Headroom shrinks with age: ~20 points at 18, ~0 by the mid-30s.
    private static int headroom(int age, RandomGenerator rng) {
        double meanHeadroom = Math.max(1.0, 20.0 - (age - 18) * 1.1);
        double value = meanHeadroom + rng.nextGaussian() * 3.0;
        return Math.max(0, (int) Math.round(value));
    }

    // Projected Potential (doc 02): a noisy consensus estimate of future OVR
    // for young/prospect players, not current OVR restated -- realizes only
    // about half the average ceiling headroom (most players fall short of
    // their theoretical ceiling), plus noise. Naturally converges toward
    // currentOvr for veterans since headroom itself is ~0 by then.
    private static int projectedPotential(int currentOvr, double avgHeadroom, RandomGenerator rng) {
        int growth = (int) Math.round(avgHeadroom * REALIZATION_FACTOR + rng.nextGaussian() * 4.0);
        return Math.max(currentOvr, Math.min(100, currentOvr + Math.max(0, growth)));
    }

    private static double average(int[] values) {
        int sum = 0;
        for (int v : values) { sum += v; }
        return sum / (double) values.length;
    }

    private static int avg(int... values) {
        int sum = 0;
        for (int v : values) { sum += v; }
        return sum / values.length;
    }
}
