package com.hockeysim.engine.storage;

import java.time.LocalDate;
import java.util.Objects;

public record ScheduleGameRecord(long id, int season, LocalDate date, long homeTeamId, long awayTeamId,
        String startSlot, String phase, Long seriesId, int seriesGameNumber) {
    public ScheduleGameRecord(long id, int season, LocalDate date, long homeTeamId, long awayTeamId, String startSlot) {
        this(id, season, date, homeTeamId, awayTeamId, startSlot, "REGULAR_SEASON", null, 0);
    }
    public ScheduleGameRecord {
        if (id <= 0 || season <= 0 || homeTeamId <= 0 || awayTeamId <= 0 || homeTeamId == awayTeamId) {
            throw new IllegalArgumentException("invalid schedule game identifiers");
        }
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(startSlot, "startSlot");
        if (!phase.equals("REGULAR_SEASON") && !phase.equals("PLAYOFF")) throw new IllegalArgumentException("invalid game phase");
        if (phase.equals("REGULAR_SEASON") && (seriesId != null || seriesGameNumber != 0)) throw new IllegalArgumentException("regular game cannot have series metadata");
        if (phase.equals("PLAYOFF") && (seriesId == null || seriesId <= 0 || seriesGameNumber < 1)) throw new IllegalArgumentException("playoff game requires series metadata");
    }
}
