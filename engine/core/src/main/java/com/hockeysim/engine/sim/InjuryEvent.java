package com.hockeysim.engine.sim;

public record InjuryEvent(long teamId, long playerId, int period, int secondsRemaining, int durationDays) {
    public InjuryEvent {
        if (teamId <= 0 || playerId <= 0 || period <= 0 || secondsRemaining < 0 || durationDays < 1) {
            throw new IllegalArgumentException("invalid in-game injury event");
        }
    }
}
