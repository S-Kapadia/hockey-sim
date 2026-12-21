package com.hockeysim.engine.sim.shots;

import java.util.List;
import java.util.random.RandomGenerator;

public interface ShooterSelector {
    long select(List<ShotCandidate> candidates, double reference, double g, RandomGenerator random);
}
