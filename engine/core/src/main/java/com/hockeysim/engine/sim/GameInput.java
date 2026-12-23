package com.hockeysim.engine.sim;

import com.hockeysim.engine.seam.TeamView;
import com.hockeysim.engine.storage.ScheduleGameRecord;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public record GameInput(long gameId, int season, LocalDate date, TeamView home, TeamView away, GameMode mode,
        List<ScheduleGameRecord> seasonSchedule, Map<Long, List<LocalDate>> goalieStartDates) {
    public GameInput(long gameId, int season, LocalDate date, TeamView home, TeamView away, GameMode mode) {
        this(gameId, season, date, home, away, mode, List.of(), Map.of());
    }

    public GameInput {
        if (gameId <= 0 || season < 1) {
            throw new IllegalArgumentException("gameId must be positive and season must be positive");
        }
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(home, "home");
        Objects.requireNonNull(away, "away");
        Objects.requireNonNull(mode, "mode");
        seasonSchedule = List.copyOf(seasonSchedule);
        goalieStartDates = goalieStartDates.entrySet().stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
            Map.Entry::getKey, entry -> List.copyOf(entry.getValue())));
        if (home.teamId() == away.teamId()) {
            throw new IllegalArgumentException("home and away teams must differ");
        }
    }
}
