package com.hockeysim.engine.model;

public record SkaterTendencies(double shootVsPass, double activation, double physicalPlay) {
    public SkaterTendencies {
        shootVsPass = clamp(shootVsPass);
        activation = clamp(activation);
        physicalPlay = clamp(physicalPlay);
    }
    private static double clamp(double v) { return Math.max(0.0, Math.min(1.0, v)); }
}
