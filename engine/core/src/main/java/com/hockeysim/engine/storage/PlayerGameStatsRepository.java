package com.hockeysim.engine.storage;

import com.hockeysim.engine.sim.GameResult;

public interface PlayerGameStatsRepository {
    void saveSkaterStats(GameResult result);
    void saveGoalieStats(GameResult result);
}
