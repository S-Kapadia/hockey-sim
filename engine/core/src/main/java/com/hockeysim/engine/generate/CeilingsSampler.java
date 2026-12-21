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
        // Each hidden group ceiling follows the same fat-tailed true-talent
        // draw, with only small group-level variation. The current-rating
        // floor is applied to the rare group draws that land below ability.
        return new Ceilings(
            ceilingWithCurrentFloor(avg(r.topSpeed(), r.acceleration(), r.agility(), r.balance(), r.stamina()),
                trueCeilingOvr, rng),
            ceilingWithCurrentFloor(avg(r.stickhandling(), r.puckProtection(), r.handEye()), trueCeilingOvr, rng),
            ceilingWithCurrentFloor(avg(r.passingAccuracy(), r.vision()), trueCeilingOvr, rng),
            ceilingWithCurrentFloor(avg(r.wristShotAccuracy(), r.release(), r.slapShotPower(), r.slapShotAccuracy()),
                trueCeilingOvr, rng),
            ceilingWithCurrentFloor(avg(r.offensiveAwareness(), r.defensivePositioning(), r.poise()),
                trueCeilingOvr, rng),
            ceilingWithCurrentFloor(avg(r.stickChecking(), r.shotBlocking(), r.gapControl()),
                trueCeilingOvr, rng),
            ceilingWithCurrentFloor(avg(r.strength(), r.bodyChecking(), r.fighting()), trueCeilingOvr, rng),
            ceilingWithCurrentFloor(r.faceoffs(), trueCeilingOvr, rng),
            null, projectedPotentialOvr);
    }

    public static Ceilings forGoalieWithProjectedPotential(
            GoalieRatings r, int age, int currentOvr, int projectedPotentialOvr, double ceilingSpreadSd,
            RandomGenerator rng) {
        int trueCeilingOvr = fatTailedTrueCeiling(projectedPotentialOvr, ceilingSpreadSd, currentOvr, rng);
        return new Ceilings(
            ceilingWithCurrentFloor(avg(r.lateralMovement(), r.recovery()), trueCeilingOvr, rng),
            ceilingWithCurrentFloor(r.puckHandling(), trueCeilingOvr, rng),
            ceilingWithCurrentFloor(r.reboundControl(), trueCeilingOvr, rng),
            ceilingWithCurrentFloor(r.breakaways(), trueCeilingOvr, rng),
            ceilingWithCurrentFloor(avg(r.angles(), r.tracking()), trueCeilingOvr, rng),
            ceilingWithCurrentFloor(avg(r.gloveHigh(), r.gloveLow(), r.blockerHigh(), r.blockerLow(), r.fiveHole()),
                trueCeilingOvr, rng),
            ceilingWithCurrentFloor(avg(r.stamina(), r.poise()), trueCeilingOvr, rng),
            ceilingWithCurrentFloor(currentOvr, trueCeilingOvr, rng),
            null, projectedPotentialOvr);
    }

    private static int ceilingWithCurrentFloor(int groupCurrent, int trueCeilingOvr, RandomGenerator rng) {
        int sampledCeiling = (int) Math.round(trueCeilingOvr + rng.nextGaussian() * 1.5);
        if (sampledCeiling <= groupCurrent) {
            int growth = rng.nextInt(100) == 0 ? 0 : 1 + rng.nextInt(3);
            return Math.max(groupCurrent, Math.min(100, groupCurrent + growth));
        }
        return Math.max(groupCurrent, Math.min(100, sampledCeiling));
    }

    // Fat tail via a contaminated-normal mixture: 90% of the time a draw at
    // the given (round-dependent) spread, 10% of the time a draw at 3x that
    // spread -- cheap way to get occasional large outliers in both
    // directions (steals AND busts) without a heavier-tailed distribution
    // implementation. Clamped to [currentOvr, 100] -- a ceiling can't be
    // below current ability.
    private static int fatTailedTrueCeiling(
            int projectedPotentialOvr, double spreadSd, int currentOvr, RandomGenerator rng) {
        // Round one keeps its downside tail while thinning positive outliers.
        // Later rounds shift the center down slightly and use a smooth exponential
        // upside tail: roughly 10/3/1.5/0.5 percent at +10/+20/+25/+30.
        if (spreadSd <= 10.0) {
            double delta;
            if (rng.nextDouble() < 0.10) {
                delta = -Math.abs(rng.nextGaussian()) * spreadSd * 3.0;
            } else {
                delta = rng.nextGaussian() * Math.min(6.0, spreadSd);
            }
            return Math.max(currentOvr, Math.min(100,
                (int) Math.round(projectedPotentialOvr - 1.5 + delta)));
        }
        if (spreadSd <= 12.0) {
            double delta = -3.0 + rng.nextGaussian() * 4.2;
            return Math.max(currentOvr, Math.min(100,
                (int) Math.round(projectedPotentialOvr + delta)));
        }
        double roll = rng.nextDouble();
        double mean;
        if (roll < 0.10) mean = projectedPotentialOvr + 8.0;
        else if (roll < 0.13) mean = projectedPotentialOvr + 17.0;
        else if (roll < 0.165) mean = projectedPotentialOvr + 23.0;
        else if (roll < 0.17) mean = projectedPotentialOvr + 30.0;
        else mean = projectedPotentialOvr - 5.0;
        double delta = mean - projectedPotentialOvr + rng.nextGaussian() * 5.0;
        return Math.max(currentOvr, Math.min(100,
            (int) Math.round(projectedPotentialOvr + delta)));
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
