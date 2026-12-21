package com.hockeysim.engine.sim;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

public record GameResult(long gameId, LocalDate date, long homeTeamId, long awayTeamId, int homeGoals,
        int awayGoals, boolean wentToOvertime, boolean wentToShootout, GameSummary summary,
        List<GoalEvent> goals, List<SkaterGameStats> skaterStats, List<GoalieGameStats> goalieStats,
        List<TeamGameStats> teamStats) {
    public GameResult {
        if (gameId <= 0 || homeTeamId <= 0 || awayTeamId <= 0 || homeTeamId == awayTeamId
                || homeGoals < 0 || awayGoals < 0) {
            throw new IllegalArgumentException("invalid game result identifiers or score");
        }
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(summary, "summary");
        goals = List.copyOf(goals);
        skaterStats = List.copyOf(skaterStats);
        goalieStats = List.copyOf(goalieStats);
        teamStats = List.copyOf(teamStats);
    }
}
