package com.hockeysim.engine.storage;

import java.time.LocalDate;

public record GoalieStartRecord(long playerId, LocalDate date) {
    public GoalieStartRecord {
        if (playerId <= 0 || date == null) throw new IllegalArgumentException("invalid goalie start record");
    }
}
