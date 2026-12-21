package com.hockeysim.engine.sim;

import com.hockeysim.engine.params.GamePlayParams;
import java.util.random.RandomGenerator;

public final class InGameInjuryModel {
    private final GamePlayParams params;

    public InGameInjuryModel(GamePlayParams params) {
        this.params = params;
    }

    public boolean injured(int segmentSeconds, double physicalTendency, double ageFactor,
            double proneness, RandomGenerator random) {
        double hazard = params.injuryHazardPer60() * segmentSeconds / 3600.0
            * Math.max(0, physicalTendency) * Math.max(0, ageFactor) * Math.max(0, proneness);
        return random.nextDouble() < 1 - Math.exp(-hazard);
    }
}
