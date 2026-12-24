package com.hockeysim.engine.storage;

import com.hockeysim.engine.sim.GameResult;
import java.util.Optional;
import java.util.List;
import java.time.LocalDate;

public interface GameRepository {
    void saveGame(GameRecord game);
    void saveGoalEvents(GameResult result);
    void saveReboundEvents(GameResult result);
    void saveTeamStats(GameResult result);
    void saveThreeStars(GameResult result);
    Optional<GameRecord> findGame(long gameId);
    List<GameRecord> findSeason(int season);
    List<GameRecord> findSeasonByPhase(int season, String phase);
    List<GoalieStartRecord> findGoalieStarts(int season, LocalDate fromInclusive, LocalDate toExclusive);
    List<GoalieSeasonLeaderRecord> findTopGoalieSeasonLeaders(int season, int limit);
    void saveInjuryEvents(GameResult result);
    List<InjuryRecord> findInjuries(int season);
    List<InjuryRecord> findInjuriesForDate(int season, java.time.LocalDate date);
}
