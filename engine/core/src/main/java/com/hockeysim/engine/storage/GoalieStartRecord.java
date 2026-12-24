package com.hockeysim.engine.storage;

import java.time.LocalDate;

public record GoalieStartRecord(long playerId, LocalDate date, long teamId) {
    public GoalieStartRecord(long playerId, LocalDate date) { this(playerId, date, 1); }
    public GoalieStartRecord {
        if (playerId <= 0 || teamId <= 0 || date == null) throw new IllegalArgumentException("invalid goalie start record");
    }
}
