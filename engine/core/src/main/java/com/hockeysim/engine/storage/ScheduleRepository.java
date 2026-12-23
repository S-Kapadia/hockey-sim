package com.hockeysim.engine.storage;

import java.time.LocalDate;
import java.util.List;

public interface ScheduleRepository {
    void saveAll(List<ScheduleGameRecord> games);
    void saveSeasonIfAbsent(int season, List<ScheduleGameRecord> games);
    List<ScheduleGameRecord> findByDate(int season, LocalDate date);
    List<ScheduleGameRecord> findSeason(int season);
}
