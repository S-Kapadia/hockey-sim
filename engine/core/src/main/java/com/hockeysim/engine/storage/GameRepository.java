package com.hockeysim.engine.storage;

import com.hockeysim.engine.sim.GameResult;
import java.util.Optional;

public interface GameRepository {
    void saveGame(GameRecord game);
    void saveGoalEvents(GameResult result);
    void saveReboundEvents(GameResult result);
    void saveTeamStats(GameResult result);
    void saveThreeStars(GameResult result);
    Optional<GameRecord> findGame(long gameId);
}
