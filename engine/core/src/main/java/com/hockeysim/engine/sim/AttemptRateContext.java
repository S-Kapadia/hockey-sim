package com.hockeysim.engine.sim;

public record AttemptRateContext(String stateKey, double attack, double defence, double average,
        int segmentSeconds, long minimumSample) {
    public AttemptRateContext {
        if (stateKey == null || stateKey.isBlank() || !Double.isFinite(attack)
                || !Double.isFinite(defence) || !Double.isFinite(average) || segmentSeconds < 0
                || minimumSample < 0) {
            throw new IllegalArgumentException("invalid attempt-rate context");
        }
    }
}
