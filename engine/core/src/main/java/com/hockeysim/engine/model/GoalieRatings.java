package com.hockeysim.engine.model;

public record GoalieRatings(
        int angles, int tracking,
        int gloveHigh, int gloveLow, int blockerHigh, int blockerLow, int fiveHole,
        int lateralMovement, int recovery,
        int reboundControl, int puckHandling,
        int breakaways,
        int stamina, int poise) implements RatingsSnapshot {

    public GoalieRatings {
        angles = clamp(angles);
        tracking = clamp(tracking);
        gloveHigh = clamp(gloveHigh);
        gloveLow = clamp(gloveLow);
        blockerHigh = clamp(blockerHigh);
        blockerLow = clamp(blockerLow);
        fiveHole = clamp(fiveHole);
        lateralMovement = clamp(lateralMovement);
        recovery = clamp(recovery);
        reboundControl = clamp(reboundControl);
        puckHandling = clamp(puckHandling);
        breakaways = clamp(breakaways);
        stamina = clamp(stamina);
        poise = clamp(poise);
    }

    private static int clamp(int v) { return Math.max(0, Math.min(100, v)); }
}
