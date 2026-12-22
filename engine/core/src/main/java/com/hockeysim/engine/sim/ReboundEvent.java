package com.hockeysim.engine.sim;

public record ReboundEvent(int period, int secondsRemaining, long defendingTeamId, long goalieId,
        long shooterId, String shotType, String shotLocation) {
    public ReboundEvent {
        if (period <= 0 || secondsRemaining < 0 || defendingTeamId <= 0 || goalieId <= 0 || shooterId <= 0
                || shotType == null || shotLocation == null) throw new IllegalArgumentException("invalid rebound event");
    }
}
