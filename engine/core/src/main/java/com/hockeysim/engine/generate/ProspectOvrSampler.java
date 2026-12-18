package com.hockeysim.engine.generate;

import com.hockeysim.engine.params.DraftAgeTargetsParams;
import java.util.random.RandomGenerator;

public final class ProspectOvrSampler {
    public record ProspectOvr(int currentOvr, int projectedPotentialOvr, int ovrAt18, double ceilingSpreadSd) {}

    private static final int SKATER_FLOOR = 25;
    private static final int GOALIE_FLOOR = 30;

    // Doc 05 addendum (2026-12-17, third pass): true-ceiling spread widens
    // by round -- tight for players already well-scouted near the top of
    // the draft, wide for the mid/late rounds where a true-talent read is
    // much noisier. Consumed by CeilingsSampler's fat-tail mixture (Task B11).
    private static final java.util.Map<String, Double> CEILING_SPREAD_SD_BY_SLOT = java.util.Map.of(
        "generational", 4.0,
        "top_3", 6.0,
        "rest_of_top_10", 8.0,
        "late_1st", 10.0,
        "round_2", 12.0,
        "rounds_3_to_5", 16.0,
        "rounds_6_to_7", 18.0);

    private ProspectOvrSampler() {}

    public static ProspectOvr sample(
            Integer draftOverallPick, int age, boolean isGoalie, RandomGenerator rng, DraftAgeTargetsParams params) {
        String slotKey = slotFor(draftOverallPick, rng);
        var slot = params.slot(slotKey);
        int floor = isGoalie ? GOALIE_FLOOR : SKATER_FLOOR;

        int ovrAt18 = Math.max(floor,
            slot.ovrAt18Min() + rng.nextInt(slot.ovrAt18Max() - slot.ovrAt18Min() + 1));
        int projectedPotential = Math.max(ovrAt18,
            slot.projectedPotentialMin() + rng.nextInt(slot.projectedPotentialMax() - slot.projectedPotentialMin() + 1));

        double growthPerYear = params.growthPerYearMin()
            + rng.nextDouble() * (params.growthPerYearMax() - params.growthPerYearMin());
        int yearsSinceDraft = Math.max(0, age - 18);
        int grownOvr = ovrAt18 + (int) Math.round(growthPerYear * yearsSinceDraft);

        int currentOvr = Math.max(floor, Math.min(projectedPotential, grownOvr));
        return new ProspectOvr(currentOvr, projectedPotential, ovrAt18, CEILING_SPREAD_SD_BY_SLOT.get(slotKey));
    }

    // Decision: no draft info (endpoint-only prospects) falls back to the
    // rounds_3_to_5 row. "Generational" is deliberately rare even for the
    // actual #1 pick -- only a 10% roll on pick 1 clears it, otherwise pick 1
    // is "top_3" like picks 2-3. Bands are 32-pick rounds (7 rounds x 32).
    private static String slotFor(Integer overallPick, RandomGenerator rng) {
        if (overallPick == null) {
            return "rounds_3_to_5";
        }
        if (overallPick == 1) {
            return rng.nextDouble() < 0.10 ? "generational" : "top_3";
        }
        if (overallPick <= 3) return "top_3";
        if (overallPick <= 10) return "rest_of_top_10";
        if (overallPick <= 32) return "late_1st";
        if (overallPick <= 64) return "round_2";
        if (overallPick <= 160) return "rounds_3_to_5";
        return "rounds_6_to_7";
    }
}
