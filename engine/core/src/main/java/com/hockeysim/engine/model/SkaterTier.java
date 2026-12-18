package com.hockeysim.engine.model;

import java.util.Map;

public enum SkaterTier {
    GENERATIONAL(97, 100), ELITE(90, 96), STAR(85, 89), TOP_LINE(75, 84), MIDDLE_SIX(65, 74),
    DEPTH(55, 64), FRINGE(50, 54), TWEENER(45, 49), AHL_AND_JUNIOR(25, 44);
    // Floor corrected 2026-12-17 (doc 02 update, second pass): the skater
    // scale floor is 25 -- nothing is ever generated below it, including
    // raw 18-year-old late-round picks. Draft-age targets by slot are in 05.

    private final int minOvr;
    private final int maxOvr;

    SkaterTier(int minOvr, int maxOvr) {
        this.minOvr = minOvr;
        this.maxOvr = maxOvr;
    }

    public int minOvr() { return minOvr; }
    public int maxOvr() { return maxOvr; }

    public static SkaterTier fromOvr(int ovr) {
        for (SkaterTier tier : values()) {
            if (ovr >= tier.minOvr && ovr <= tier.maxOvr) {
                return tier;
            }
        }
        throw new IllegalArgumentException("OVR out of range: " + ovr);
    }

    private static final Map<String, SkaterTier> BY_PROXY_LABEL = Map.ofEntries(
        Map.entry("Generational", GENERATIONAL),
        Map.entry("Elite", ELITE),
        Map.entry("Star", STAR),
        Map.entry("Top-line", TOP_LINE),
        Map.entry("Middle-six", MIDDLE_SIX),
        Map.entry("Depth", DEPTH),
        Map.entry("Fringe", FRINGE),
        Map.entry("Tweener", TWEENER),
        Map.entry("AHL and junior", AHL_AND_JUNIOR));

    public static SkaterTier fromProxyLabel(String label) {
        SkaterTier tier = BY_PROXY_LABEL.get(label);
        if (tier == null) {
            throw new IllegalArgumentException("Unknown skater tier proxy label: " + label);
        }
        return tier;
    }
}
