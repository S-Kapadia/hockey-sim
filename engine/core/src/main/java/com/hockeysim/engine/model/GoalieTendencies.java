package com.hockeysim.engine.model;

public record GoalieTendencies(double depth, double puckPlaying) {
    public GoalieTendencies {
        depth = clamp(depth);
        puckPlaying = clamp(puckPlaying);
    }
    private static double clamp(double v) { return Math.max(0.0, Math.min(1.0, v)); }
}
