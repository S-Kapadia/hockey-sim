package com.hockeysim.engine.storage;

import java.time.LocalDate;

public record InjuryRecord(long gameId, LocalDate date, long teamId, long playerId, int durationDays) {
    public InjuryRecord {
        if (gameId <= 0 || date == null || teamId <= 0 || playerId <= 0 || durationDays < 1) {
            throw new IllegalArgumentException("invalid injury record");
        }
    }
}
