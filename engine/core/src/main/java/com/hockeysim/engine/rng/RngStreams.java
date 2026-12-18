package com.hockeysim.engine.rng;

import java.util.SplittableRandom;
import java.util.random.RandomGenerator;

public final class RngStreams {
    private final long masterSeed;

    public RngStreams(long masterSeed) {
        this.masterSeed = masterSeed;
    }

    public RandomGenerator stream(Subsystem subsystem, int season) {
        return new SplittableRandom(deriveSeed(subsystem, season));
    }

    public RandomGenerator stream(Subsystem subsystem, int season, String discriminator) {
        return new SplittableRandom(deriveSeed(subsystem, season, discriminator));
    }

    // Pure function of (masterSeed, subsystem, season) -- no shared state --
    // so the result never depends on what else has been requested, or in
    // what order.
    private long deriveSeed(Subsystem subsystem, int season) {
        long h = splitmix64(masterSeed ^ (subsystem.name().hashCode() * 0x9E3779B97F4A7C15L));
        return splitmix64(h ^ ((long) season * 0xBF58476D1CE4E5B9L));
    }

    private long deriveSeed(Subsystem subsystem, int season, String discriminator) {
        long h = deriveSeed(subsystem, season);
        return splitmix64(h ^ (discriminator.hashCode() * 0xD6E8FEB86659FD93L));
    }

    private static long splitmix64(long seed) {
        long z = seed + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
