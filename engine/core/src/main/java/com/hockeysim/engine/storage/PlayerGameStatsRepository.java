package com.hockeysim.engine.storage;

import com.hockeysim.engine.sim.GameResult;
import java.util.Optional;

public interface PlayerGameStatsRepository {
    void saveSkaterStats(GameResult result);
    void saveGoalieStats(GameResult result);
    default java.util.List<PlayerSeasonStatsRecord> findSeasonTotals(long playerId) { return java.util.List.of(); }
    default Optional<Long> findTeamIdForGame(long gameId, long playerId) { return Optional.empty(); }
    default java.util.List<SkaterSeasonStatsRecord> findSkaterSeason(int season) { return java.util.List.of(); }
    default java.util.List<GoalieSeasonStatsRecord> findGoalieSeason(int season) { return java.util.List.of(); }
    default java.util.List<TeamSeasonStatsRecord> findTeamSeason(int season) { return java.util.List.of(); }
}
