package com.hockeysim.engine.rng;

import java.util.SplittableRandom;
import java.nio.charset.StandardCharsets;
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

    public GameRandom game(int season, long gameId) {
        if (season < 1 || gameId <= 0) {
            throw new IllegalArgumentException("season and gameId must be positive");
        }
        return new GameRandom(this, season, gameId);
    }

    /** Stable diagnostic descriptor for the keyed game stream. */
    public String gameKeyDescriptor(int season, long gameId) {
        if (season < 1 || gameId <= 0) throw new IllegalArgumentException("season and gameId must be positive");
        return masterSeed + ":" + season + ":" + gameId;
    }

    RandomGenerator gameStream(int season, long gameId, Subsystem subsystem, String discriminator) {
        if (season < 1 || gameId <= 0) {
            throw new IllegalArgumentException("season and gameId must be positive");
        }
        long h = combine(masterSeed, season);
        h = combine(h, gameId);
        h = combine(h, stableHash(subsystem.name()));
        if (discriminator != null) {
            h = combine(h, stableHash(discriminator));
        }
        return new SplittableRandom(splitmix64(h));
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

    private static long combine(long seed, long value) {
        return splitmix64(seed ^ splitmix64(value));
    }

    private static long stableHash(String value) {
        long hash = 0xcbf29ce484222325L;
        for (byte next : value.getBytes(StandardCharsets.UTF_8)) {
            hash ^= next & 0xffL;
            hash *= 0x100000001b3L;
        }
        return hash;
    }
}
