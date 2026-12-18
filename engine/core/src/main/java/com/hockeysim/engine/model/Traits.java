package com.hockeysim.engine.model;

public record Traits(
        int clutch, int consistency, int injuryProne, int leadership, int workEthic,
        int temperament, int adaptability, int loyalty, int greed, int spotlightComfort) {

    public Traits {
        clutch = clamp(clutch); consistency = clamp(consistency); injuryProne = clamp(injuryProne);
        leadership = clamp(leadership); workEthic = clamp(workEthic); temperament = clamp(temperament);
        adaptability = clamp(adaptability); loyalty = clamp(loyalty); greed = clamp(greed);
        spotlightComfort = clamp(spotlightComfort);
    }

    private static int clamp(int v) { return Math.max(0, Math.min(100, v)); }
}
