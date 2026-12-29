package com.hockeysim.engine.sim;

import com.hockeysim.engine.sim.shots.DangerTier;

public record GoalProbabilityContext(String stateAndTypeKey, DangerTier dangerTier,
        double shooterRating, double goalieZoneRating, double defence, double averageShooter,
        double averageGoalie, double averageDefence,
        double goalieForm, boolean homeShooter, long minimumSample) {
    public GoalProbabilityContext(String stateAndTypeKey, DangerTier dangerTier,
            double shooterRating, double goalieZoneRating, double defence, double averageShooter,
            double averageGoalie, double averageDefence, double goalieForm, long minimumSample) {
        this(stateAndTypeKey, dangerTier, shooterRating, goalieZoneRating, defence, averageShooter,
            averageGoalie, averageDefence, goalieForm, false, minimumSample);
    }
    public GoalProbabilityContext(String stateAndTypeKey, DangerTier dangerTier, double shooterRating,
            double goalieZoneRating, double defence, double average, double goalieForm, long minimumSample) {
        this(stateAndTypeKey, dangerTier, shooterRating, goalieZoneRating, defence, average, average, average,
            goalieForm, false, minimumSample);
    }
}
