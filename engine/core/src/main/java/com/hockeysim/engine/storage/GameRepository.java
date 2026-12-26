package com.hockeysim.engine.storage;

import com.hockeysim.engine.sim.GameResult;
import java.util.Optional;
import java.util.List;
import java.time.LocalDate;
import com.hockeysim.engine.sim.GoalEvent;

public interface GameRepository {
    void saveGame(GameRecord game);
    void saveGoalEvents(GameResult result);
    void saveReboundEvents(GameResult result);
    void saveTeamStats(GameResult result);
    void saveThreeStars(GameResult result);
    Optional<GameRecord> findGame(long gameId);
    List<GoalEvent> findGoalEvents(long gameId);
    List<ThreeStarRecord> findThreeStars(long gameId);
    List<GameRecord> findSeason(int season);
    List<GameRecord> findAllSeasonResults(int season);
    List<GameRecord> findSeasonByPhase(int season, String phase);
    default List<ShortLineupRecord> findShortLineups(int season) { return List.of(); }
    List<GoalieStartRecord> findGoalieStarts(int season, LocalDate fromInclusive, LocalDate toExclusive);
    List<GoalieSeasonLeaderRecord> findTopGoalieSeasonLeaders(int season, int limit);
    void saveInjuryEvents(GameResult result);
    List<InjuryRecord> findInjuries(int season);
    List<InjuryRecord> findInjuriesForDate(int season, java.time.LocalDate date);
}
