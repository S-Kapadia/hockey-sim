package com.hockeysim.engine.model;

import java.util.Map;

public enum GoalieTier {
    GENERATIONAL(95, 100), ELITE(90, 94), STAR(84, 89), ESTABLISHED_NO_1(77, 83), TANDEM_AVERAGE_STARTER(70, 76),
    QUALITY_BACKUP(63, 69), BACKUP(56, 62), FRINGE_NHL_AHL_STARTER(50, 55), AHL_AND_JUNIOR_DEPTH(30, 49);
    // Floor corrected 2026-12-17 (doc 02 update, second pass): the goalie
    // scale floor is 30.
    // STAR added 2026-12-19 (doc 02 D2 review): "Top starter, All-Star
    // level" -- sits between Elite (Vezina contender) and Established No. 1
    // (clear starter), narrowing Elite's old 88-94 band down to 90-94.

    private final int minOvr;
    private final int maxOvr;

    GoalieTier(int minOvr, int maxOvr) {
        this.minOvr = minOvr;
        this.maxOvr = maxOvr;
    }

    public int minOvr() { return minOvr; }
    public int maxOvr() { return maxOvr; }

    public static GoalieTier fromOvr(int ovr) {
        for (GoalieTier tier : values()) {
            if (ovr >= tier.minOvr && ovr <= tier.maxOvr) {
                return tier;
            }
        }
        throw new IllegalArgumentException("OVR out of range: " + ovr);
    }

    private static final Map<String, GoalieTier> BY_PROXY_LABEL = Map.ofEntries(
        Map.entry("Generational", GENERATIONAL),
        Map.entry("Elite", ELITE),
        Map.entry("Star", STAR),
        Map.entry("Established No. 1", ESTABLISHED_NO_1),
        Map.entry("Tandem / average starter", TANDEM_AVERAGE_STARTER),
        Map.entry("Quality backup", QUALITY_BACKUP),
        Map.entry("Backup", BACKUP),
        Map.entry("Fringe NHL / AHL starter", FRINGE_NHL_AHL_STARTER),
        Map.entry("AHL and junior depth", AHL_AND_JUNIOR_DEPTH));

    public static GoalieTier fromProxyLabel(String label) {
        GoalieTier tier = BY_PROXY_LABEL.get(label);
        if (tier == null) {
            throw new IllegalArgumentException("Unknown goalie tier proxy label: " + label);
        }
        return tier;
    }
}
