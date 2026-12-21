package com.hockeysim.engine.sim;

public record AttemptRateContext(double baseAttemptsPer60, double attack, double defence, double average,
        int segmentSeconds, double alpha) {
    public AttemptRateContext {
        if (!Double.isFinite(baseAttemptsPer60) || baseAttemptsPer60 < 0 || !Double.isFinite(attack)
                || !Double.isFinite(defence) || !Double.isFinite(average) || segmentSeconds < 0
                || !Double.isFinite(alpha) || alpha < 0) {
            throw new IllegalArgumentException("invalid attempt-rate context");
        }
    }
}
