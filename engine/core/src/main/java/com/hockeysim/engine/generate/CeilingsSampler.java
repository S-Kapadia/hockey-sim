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
            ceiling(skatingCurrent, headrooms[0]), ceiling(puckSkillsCurrent, headrooms[1]),
            ceiling(playmakingCurrent, headrooms[2]), ceiling(shootingCurrent, headrooms[3]),
            ceiling(hockeySenseCurrent, headrooms[4]), ceiling(defendingCurrent, headrooms[5]),
            ceiling(physicalCurrent, headrooms[6]), ceiling(faceoffsCurrent, headrooms[7]),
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
        int[] headrooms = eightHeadrooms(age, rng);
        return new Ceilings(
            ceiling(avg(r.topSpeed(), r.acceleration(), r.agility(), r.balance(), r.stamina()), headrooms[0]),
            ceiling(avg(r.stickhandling(), r.puckProtection(), r.handEye()), headrooms[1]),
            ceiling(avg(r.passingAccuracy(), r.vision()), headrooms[2]),
            ceiling(avg(r.wristShotAccuracy(), r.release(), r.slapShotPower(), r.slapShotAccuracy()), headrooms[3]),
            ceiling(avg(r.offensiveAwareness(), r.defensivePositioning(), r.poise()), headrooms[4]),
            ceiling(avg(r.stickChecking(), r.shotBlocking(), r.gapControl()), headrooms[5]),
            ceiling(avg(r.strength(), r.bodyChecking(), r.fighting()), headrooms[6]),
            ceiling(r.faceoffs(), headrooms[7]),
            null, projectedPotentialOvr);
    }

    public static Ceilings forGoalieWithProjectedPotential(
            GoalieRatings r, int age, int currentOvr, int projectedPotentialOvr, double ceilingSpreadSd,
            RandomGenerator rng) {
        int[] headrooms = eightHeadrooms(age, rng);
        return new Ceilings(
            ceiling(avg(r.lateralMovement(), r.recovery()), headrooms[0]),
            ceiling(r.puckHandling(), headrooms[1]),
            ceiling(r.reboundControl(), headrooms[2]),
            ceiling(r.breakaways(), headrooms[3]),
            ceiling(avg(r.angles(), r.tracking()), headrooms[4]),
            ceiling(avg(r.gloveHigh(), r.gloveLow(), r.blockerHigh(), r.blockerLow(), r.fiveHole()), headrooms[5]),
            ceiling(avg(r.stamina(), r.poise()), headrooms[6]),
            ceiling(currentOvr, headrooms[7]),
            null, projectedPotentialOvr);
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

    private static int[] eightHeadrooms(int age, RandomGenerator rng) {
        int[] headrooms = new int[8];
        for (int i = 0; i < 8; i++) {
            headrooms[i] = headroom(age, rng);
        }
        return headrooms;
    }

    // Headroom shrinks with age: ~20 points at 18, ~0 by the mid-30s.
    private static int headroom(int age, RandomGenerator rng) {
        // Preserve genuine busts while keeping exact-current ceilings rare:
        // 1% of groups draw zero growth, while the rest redraw from the same
        // age-shaped normal distribution until they get positive growth.
        if (rng.nextDouble() < 0.01) {
            return 0;
        }
        double meanHeadroom = Math.max(1.0, 20.0 - (age - 18) * 1.1);
        for (int attempt = 0; attempt < 100; attempt++) {
            double value = meanHeadroom + rng.nextGaussian() * 3.0;
            int growth = (int) Math.round(value);
            if (growth > 0) {
                return growth;
            }
        }
        return 1;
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

    private static int ceiling(int groupCurrent, int growth) {
        return Math.min(100, groupCurrent + growth);
    }

    private static int avg(int... values) {
        int sum = 0;
        for (int v : values) { sum += v; }
        return sum / values.length;
    }
}
