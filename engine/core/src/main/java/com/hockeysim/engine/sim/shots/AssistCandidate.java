package com.hockeysim.engine.sim.shots;

public record AssistCandidate(long playerId, double toiShare, double playmaking,
        double pairChemistry, boolean defenseman) {}
