package com.hockeysim.engine.storage;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ScheduleRepository {
    void saveAll(List<ScheduleGameRecord> games);
    void saveSeasonIfAbsent(int season, List<ScheduleGameRecord> games);
    List<ScheduleGameRecord> findByDate(int season, LocalDate date);
    List<ScheduleGameRecord> findSeason(int season);
    default Optional<ScheduleGameRecord> findGame(long gameId) { return Optional.empty(); }
    default List<ScheduleGameRecord> findSeasonByPhase(int season, String phase) {
        return findSeason(season).stream().filter(game -> game.phase().equals(phase)).toList();
    }
}
