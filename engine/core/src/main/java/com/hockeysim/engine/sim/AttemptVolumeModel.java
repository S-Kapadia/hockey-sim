package com.hockeysim.engine.sim;

import com.hockeysim.engine.sim.shots.PoissonSampler;
import java.util.random.RandomGenerator;

public interface AttemptVolumeModel {
    double expectedAttempts(AttemptRateContext context);

    default int sampleAttempts(AttemptRateContext context, RandomGenerator random) {
        return PoissonSampler.sample(expectedAttempts(context), random);
    }
}
