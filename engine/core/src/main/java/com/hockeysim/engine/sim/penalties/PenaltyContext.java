package com.hockeysim.engine.sim.penalties;

public record PenaltyContext(double baseRatePer60, int segmentSeconds, double discipline, double physicalTendency,
        double average, double agitatorBlendWeight) {}
