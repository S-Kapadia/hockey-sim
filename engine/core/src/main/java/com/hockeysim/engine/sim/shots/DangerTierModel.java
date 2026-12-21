package com.hockeysim.engine.sim.shots;

import java.util.random.RandomGenerator;

public interface DangerTierModel {
    DangerTier sample(DangerContext context, RandomGenerator random);
}
