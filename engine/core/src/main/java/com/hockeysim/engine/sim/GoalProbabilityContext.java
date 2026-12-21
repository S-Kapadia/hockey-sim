package com.hockeysim.engine.sim;

import com.hockeysim.engine.sim.shots.DangerTier;

public record GoalProbabilityContext(String stateAndTypeKey, DangerTier dangerTier,
        double shooterRating, double goalieZoneRating, double defence, double average,
        double goalieForm, long minimumSample) {}
