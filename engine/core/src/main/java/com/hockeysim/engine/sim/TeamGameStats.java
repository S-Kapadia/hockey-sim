package com.hockeysim.engine.sim;

public record TeamGameStats(long gameId, long teamId, int goalsFor, int goalsAgainst, int attempts, int shots,
        double expectedGoalsFor, double expectedGoalsAgainst, int powerPlayOpportunities, int powerPlayGoals,
        int penaltyKillOpportunities, int penaltyKillGoalsAgainst, int faceoffsWon, int faceoffsLost,
        int hits, int blocks, int penaltyMinutes, TeamGameComponents components) {
    public TeamGameStats(long gameId, long teamId, int goalsFor, int goalsAgainst, int attempts, int shots,
            double expectedGoalsFor, double expectedGoalsAgainst, int powerPlayOpportunities, int powerPlayGoals,
            int penaltyKillOpportunities, int penaltyKillGoalsAgainst, int faceoffsWon, int faceoffsLost,
            int hits, int blocks, int penaltyMinutes) {
        this(gameId, teamId, goalsFor, goalsAgainst, attempts, shots, expectedGoalsFor, expectedGoalsAgainst,
            powerPlayOpportunities, powerPlayGoals, penaltyKillOpportunities, penaltyKillGoalsAgainst,
            faceoffsWon, faceoffsLost, hits, blocks, penaltyMinutes, TeamGameComponents.empty());
    }
    public TeamGameStats {
        if (components == null) throw new IllegalArgumentException("team components are required");
        if (gameId <= 0 || teamId <= 0 || goalsFor < 0 || goalsAgainst < 0 || attempts < 0 || shots < 0
                || !Double.isFinite(expectedGoalsFor) || expectedGoalsFor < 0 || !Double.isFinite(expectedGoalsAgainst)
                || expectedGoalsAgainst < 0 || powerPlayOpportunities < 0 || powerPlayGoals < 0
                || penaltyKillOpportunities < 0 || penaltyKillGoalsAgainst < 0 || faceoffsWon < 0
                || faceoffsLost < 0 || hits < 0 || blocks < 0 || penaltyMinutes < 0) {
            throw new IllegalArgumentException("invalid team game stats");
        }
    }
}
