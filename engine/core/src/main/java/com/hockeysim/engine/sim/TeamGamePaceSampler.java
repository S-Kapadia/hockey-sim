package com.hockeysim.engine.sim;

import java.util.random.RandomGenerator;

/** Mean-corrected lognormal multiplier shared by every segment in one team-game. */
public final class TeamGamePaceSampler {
    private TeamGamePaceSampler() {}

    public static double sample(double sigma, RandomGenerator random) {
        if (!Double.isFinite(sigma) || sigma < 0) throw new IllegalArgumentException("pace sigma must be non-negative");
        if (sigma == 0) return 1.0;
        return Math.exp(sigma * random.nextGaussian() - 0.5 * sigma * sigma);
    }
}
