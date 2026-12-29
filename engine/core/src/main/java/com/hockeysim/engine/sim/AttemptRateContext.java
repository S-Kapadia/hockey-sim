package com.hockeysim.engine.sim;

public record AttemptRateContext(String stateKey, double attack, double defence,
        double averageAttack, double averageDefence,
        int segmentSeconds, long minimumSample) {
    public AttemptRateContext {
        if (stateKey == null || stateKey.isBlank() || !Double.isFinite(attack)
                || !Double.isFinite(defence) || !Double.isFinite(averageAttack)
                || !Double.isFinite(averageDefence) || segmentSeconds < 0
                || minimumSample < 0) {
            throw new IllegalArgumentException("invalid attempt-rate context");
        }
    }
}
