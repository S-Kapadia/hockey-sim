package com.hockeysim.engine.sim.shots;

import java.util.random.RandomGenerator;

public final class PoissonSampler {
    private PoissonSampler() {}

    public static int sample(double mean, RandomGenerator random) {
        if (!Double.isFinite(mean) || mean < 0) throw new IllegalArgumentException("Poisson mean must be nonnegative");
        if (mean == 0) return 0;
        if (mean > 40) return sampleBySummation(mean, random);
        double limit = Math.exp(-mean);
        int count = 0;
        double product = 1.0;
        do {
            count++;
            product *= random.nextDouble();
        } while (product > limit);
        return count - 1;
    }

    private static int sampleBySummation(double mean, RandomGenerator random) {
        int count = 0;
        double time = 0;
        while ((time += -Math.log1p(-random.nextDouble()) / mean) < 1.0) count++;
        return count;
    }
}
