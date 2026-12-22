package com.hockeysim.engine.sim;

/** Additional team totals; per-game aggregates are derived from authoritative events. */
public record TeamGameComponents(int powerPlayShots, int penaltyKillShotsAgainst) {
    public static TeamGameComponents empty() { return new TeamGameComponents(0, 0); }
}
