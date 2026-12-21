package com.hockeysim.engine.sim;

import com.hockeysim.engine.params.GamePlayParams;
import java.util.random.RandomGenerator;

public final class GoalieFormModel {
    private final GamePlayParams params;

    public GoalieFormModel(GamePlayParams params) {
        this.params = params;
    }

    public double initial(double composure, double average, RandomGenerator random) {
        double spreadScale = Math.max(0.25, Math.min(1.75, 1.0 - (composure - average) / 100.0));
        return random.nextGaussian() * params.goalieFormSpread() * spreadScale;
    }

    public double afterEvent(double form, boolean goalAgainst, boolean softGoal, double consistency) {
        double drift = params.goalieFormDrift() * Math.max(0, Math.min(1, 1.0 - consistency / 100.0));
        if (goalAgainst) return form - drift * (softGoal ? 1.5 : 1.0);
        return form + drift;
    }
}
