package com.hockeysim.engine.sim;

public record GoalieGameStats(long gameId, long teamId, long playerId, boolean started, int toiSeconds,
        int shotsAgainst, int saves, int goalsAgainst, double expectedGoalsAgainst, int reboundsAllowed,
        int shutouts, int shootoutAttemptsAgainst, int shootoutSaves) {
    public GoalieGameStats {
        if (gameId <= 0 || teamId <= 0 || playerId <= 0 || toiSeconds < 0 || shotsAgainst < 0 || saves < 0
                || goalsAgainst < 0 || reboundsAllowed < 0 || shutouts < 0 || shootoutAttemptsAgainst < 0
                || shootoutSaves < 0 || !Double.isFinite(expectedGoalsAgainst) || expectedGoalsAgainst < 0) {
            throw new IllegalArgumentException("invalid goalie game stats");
        }
    }
}
