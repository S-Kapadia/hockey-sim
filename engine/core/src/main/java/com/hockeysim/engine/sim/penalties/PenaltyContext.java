package com.hockeysim.engine.sim.penalties;

public record PenaltyContext(String stateKey, int segmentSeconds, double discipline, double physicalTendency,
        double average, double opponentAgitatorBlendWeight, long minimumSample) {}
