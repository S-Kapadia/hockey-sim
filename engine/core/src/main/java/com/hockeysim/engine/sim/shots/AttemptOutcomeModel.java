package com.hockeysim.engine.sim.shots;

import java.util.random.RandomGenerator;

public interface AttemptOutcomeModel {
    AttemptOutcome sample(ShotContext context, RandomGenerator random);
}
