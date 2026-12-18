package com.hockeysim.engine.generate;

import com.hockeysim.engine.model.Position;
import java.util.random.RandomGenerator;

public final class SecondaryPositionSampler {
    public record SecondaryPosition(Position position, double familiarity) {}

    private SecondaryPositionSampler() {}

    public static SecondaryPosition sample(Position primary, RandomGenerator rng) {
        double roll = rng.nextDouble();
        return switch (primary) {
            case C -> roll < 0.35
                ? new SecondaryPosition(rng.nextBoolean() ? Position.LW : Position.RW, uniform(rng, 0.4, 0.85))
                : forwardDSwap(primary, roll, 0.35, rng);
            case LW, RW -> {
                Position otherWing = primary == Position.LW ? Position.RW : Position.LW;
                if (roll < 0.20) {
                    yield new SecondaryPosition(otherWing, uniform(rng, 0.5, 0.9));
                } else if (roll < 0.45) {
                    yield new SecondaryPosition(Position.C, uniform(rng, 0.3, 0.7));
                } else {
                    yield forwardDSwap(primary, roll, 0.45, rng);
                }
            }
            case D -> roll < 0.02
                ? new SecondaryPosition(rng.nextBoolean() ? Position.LW : Position.RW, uniform(rng, 0.15, 0.4))
                : new SecondaryPosition(null, 0.0);
            case G -> new SecondaryPosition(null, 0.0); // goalies never carry a secondary position
        };
    }

    // Very rare F/D swing (decision 19, "prime Brent Burns rare") -- only
    // reached for forwards past the common C<->W rolls above, at 1% of the
    // full roll range starting right after `afterThreshold`.
    private static SecondaryPosition forwardDSwap(Position primary, double roll, double afterThreshold, RandomGenerator rng) {
        if (roll < afterThreshold + 0.01) {
            return new SecondaryPosition(Position.D, uniform(rng, 0.15, 0.4));
        }
        return new SecondaryPosition(null, 0.0);
    }

    private static double uniform(RandomGenerator rng, double low, double high) {
        return low + rng.nextDouble() * (high - low);
    }
}
