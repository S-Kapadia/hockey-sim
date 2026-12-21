package com.hockeysim.engine.sim.shots;

public record DangerContext(String stateContextKey, double offense, double defence, double risk,
        double average, long minimumSample) {
    public DangerContext {
        if (stateContextKey == null || stateContextKey.isBlank() || minimumSample < 0) {
            throw new IllegalArgumentException("invalid danger context");
        }
    }
}
