package com.hockeysim.engine.storage;

public interface SeasonStatsRepository {
    SeasonStatsTotals aggregate(int season);
}
