package com.hockeysim.engine.sim.shots;

public record ShotCandidate(long playerId, double toiShare, double shootTendency, double shotGeneration,
        boolean defenseman) {
    public ShotCandidate {
        if (playerId <= 0 || !Double.isFinite(toiShare) || toiShare < 0 || !Double.isFinite(shootTendency)
                || shootTendency < 0 || !Double.isFinite(shotGeneration)) {
            throw new IllegalArgumentException("invalid shooter candidate");
        }
    }
}
