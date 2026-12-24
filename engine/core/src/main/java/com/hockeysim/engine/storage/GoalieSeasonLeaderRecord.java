package com.hockeysim.engine.storage;

public record GoalieSeasonLeaderRecord(long playerId, long teamId, int starts,
        int backToBackStarts, long saves, long shotsAgainst) {
    public double savePercentage() { return shotsAgainst == 0 ? 0 : (double) saves / shotsAgainst; }
}
