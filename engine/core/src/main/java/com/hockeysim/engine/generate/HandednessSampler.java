package com.hockeysim.engine.generate;

import com.hockeysim.engine.model.Handedness;
import com.hockeysim.engine.model.Position;
import com.hockeysim.engine.params.DemographicsParams;
import java.util.random.RandomGenerator;

public final class HandednessSampler {
    private HandednessSampler() {}

    public static Handedness sampleSkater(Position position, RandomGenerator rng, DemographicsParams params) {
        String key = switch (position) {
            case C -> "C"; case LW -> "L"; case RW -> "R"; case D -> "D";
            case G -> throw new IllegalArgumentException("Use sampleGoalie for goalies");
        };
        double shootsLeftShare = params.shootsLeftShareByPosition().get(key);
        return rng.nextDouble() < shootsLeftShare ? Handedness.LEFT : Handedness.RIGHT;
    }

    public static Handedness sampleGoalie(RandomGenerator rng, DemographicsParams params) {
        return rng.nextDouble() < params.goalieCatchesRightShare() ? Handedness.RIGHT : Handedness.LEFT;
    }
}
