package com.hockeysim.engine.generate;

import com.hockeysim.engine.model.Position;
import com.hockeysim.engine.params.DemographicsParams;
import com.hockeysim.engine.params.SizeSpreadParams;
import java.util.random.RandomGenerator;

public final class SizeSampler {
    public record SizeSample(int heightCm, int weightKg, double heightZScore) {}

    private SizeSampler() {}

    public static SizeSample sample(
            Position position, RandomGenerator rng, DemographicsParams demographics, SizeSpreadParams spread) {
        String key = position.name().equals("LW") || position.name().equals("RW")
            ? (position == Position.LW ? "L" : "R")
            : position.name();
        double meanHeight = demographics.heightCmByPosition().get(key);
        double meanWeight = demographics.weightKgByPosition().get(key);

        // Minor fix (2026-12-17 review): height and weight are correlated
        // (taller players tend to be heavier), rho ~ 0.6 -- not independent
        // draws. weightZ blends toward heightZ instead of being its own
        // independent Gaussian.
        double heightZ = rng.nextGaussian();
        double independentWeightZ = rng.nextGaussian();
        double weightZ = HEIGHT_WEIGHT_RHO * heightZ + Math.sqrt(1 - HEIGHT_WEIGHT_RHO * HEIGHT_WEIGHT_RHO) * independentWeightZ;

        int height = (int) Math.round(meanHeight + heightZ * spread.heightCmSd());
        int weight = (int) Math.round(meanWeight + weightZ * spread.weightKgSd());
        return new SizeSample(height, weight, heightZ);
    }

    private static final double HEIGHT_WEIGHT_RHO = 0.6;
}
