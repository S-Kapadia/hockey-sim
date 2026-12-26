package com.hockeysim.engine.storage;

import java.time.LocalDate;
import java.util.List;

public interface DailyRosterHistoryRepository {
    void save(int season, LocalDate date, String operationPoint, List<RosterCountPeak> counts);
    List<RosterCountPeak> findPeaks(int season);
    List<RosterCountPeak> findAll(int season);
}
