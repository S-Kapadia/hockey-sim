package com.hockeysim.engine.storage;

import java.time.LocalDate;
import java.util.Objects;

public record ScheduleGameRecord(long id, int season, LocalDate date, long homeTeamId, long awayTeamId,
        String startSlot) {
    public ScheduleGameRecord {
        if (id <= 0 || season <= 0 || homeTeamId <= 0 || awayTeamId <= 0 || homeTeamId == awayTeamId) {
            throw new IllegalArgumentException("invalid schedule game identifiers");
        }
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(startSlot, "startSlot");
    }
}
