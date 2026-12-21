package com.hockeysim.engine.sim;

public record GoalProbabilityContext(double baseProbability, double shooterRating, double goalieZoneRating,
        double defence, double average, double goalieForm, double shooterCoefficient,
        double goalieCoefficient, double defenceCoefficient) {}
