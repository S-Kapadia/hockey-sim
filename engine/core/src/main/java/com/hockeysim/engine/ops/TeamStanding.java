package com.hockeysim.engine.ops;

public record TeamStanding(long teamId, int gamesPlayed, int wins, int regulationWins, int regulationPlusOvertimeWins,
        int losses, int overtimeLosses, int points, int goalsFor, int goalsAgainst,
        double headToHeadPointsPercentage, int lastTenWins, int lastTenLosses, int lastTenOvertimeLosses) {
    public TeamStanding {
        if (teamId <= 0 || gamesPlayed < 0 || wins < 0 || regulationWins < 0
                || regulationPlusOvertimeWins < 0 || losses < 0 || overtimeLosses < 0 || points < 0) {
            throw new IllegalArgumentException("invalid team standing");
        }
    }

    public int goalDifferential() { return goalsFor - goalsAgainst; }
    public String record() { return wins + "-" + losses + "-" + overtimeLosses; }
    public String lastTen() { return lastTenWins + "-" + lastTenLosses + "-" + lastTenOvertimeLosses; }
}
