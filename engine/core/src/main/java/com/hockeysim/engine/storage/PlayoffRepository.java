package com.hockeysim.engine.storage;

import java.util.List;

public interface PlayoffRepository {
    void saveSeries(List<PlayoffSeriesRecord> series);
    void updateSeries(PlayoffSeriesRecord series);
    List<PlayoffSeriesRecord> findSeason(int season);
}
