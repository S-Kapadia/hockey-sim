package com.hockeysim.engine.model;

public record Ceilings(
        int skating, int puckSkills, int playmaking, int shooting, int hockeySense, int defending,
        int physical, int faceoffs, Integer bloomTiming, int projectedPotentialOvr) {

    public Ceilings {
        skating = clamp(skating); puckSkills = clamp(puckSkills); playmaking = clamp(playmaking);
        shooting = clamp(shooting); hockeySense = clamp(hockeySense); defending = clamp(defending);
        physical = clamp(physical); faceoffs = clamp(faceoffs);
        projectedPotentialOvr = clamp(projectedPotentialOvr);
        // bloomTiming deliberately NOT clamped/validated here -- decision 23:
        // always null in E1, see CeilingsSampler. Open until D2/E4 (doc 13).
    }

    private static int clamp(int v) { return Math.max(0, Math.min(100, v)); }
}
