package com.hockeysim.engine.sim.shots;

public record ShotContext(String stateKey, double opposingShotBlocking, double shooterAccuracy,
        double average, long minimumSample) {
    public ShotContext {
        if (stateKey == null || stateKey.isBlank() || !Double.isFinite(opposingShotBlocking)
                || !Double.isFinite(shooterAccuracy) || !Double.isFinite(average) || minimumSample < 0) {
            throw new IllegalArgumentException("invalid shot outcome context");
        }
    }
}
