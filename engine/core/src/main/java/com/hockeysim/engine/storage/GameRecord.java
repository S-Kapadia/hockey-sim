package com.hockeysim.engine.storage;

import java.time.LocalDate;
import java.util.Objects;

public record GameRecord(long id, LocalDate date, long homeTeamId, long awayTeamId, int homeGoals,
        int awayGoals, boolean wentToOvertime, boolean wentToShootout, int shootoutHomeGoals, int shootoutAwayGoals) {
    public GameRecord {
        if (id <= 0 || homeTeamId <= 0 || awayTeamId <= 0 || homeTeamId == awayTeamId
                || homeGoals < 0 || awayGoals < 0 || shootoutHomeGoals < 0 || shootoutAwayGoals < 0) {
            throw new IllegalArgumentException("invalid game record");
        }
        Objects.requireNonNull(date, "date");
    }
}
