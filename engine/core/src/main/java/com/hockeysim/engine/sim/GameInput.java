package com.hockeysim.engine.sim;

import com.hockeysim.engine.seam.TeamView;
import java.time.LocalDate;
import java.util.Objects;

public record GameInput(long gameId, int season, LocalDate date, TeamView home, TeamView away, GameMode mode) {
    public GameInput {
        if (gameId <= 0 || season < 1) {
            throw new IllegalArgumentException("gameId must be positive and season must be positive");
        }
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(home, "home");
        Objects.requireNonNull(away, "away");
        Objects.requireNonNull(mode, "mode");
        if (home.teamId() == away.teamId()) {
            throw new IllegalArgumentException("home and away teams must differ");
        }
    }
}
