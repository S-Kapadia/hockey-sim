package com.hockeysim.engine.sim;

import java.util.Objects;
import java.util.OptionalLong;

public record GoalEvent(
        long gameId,
        int sequence,
        int period,
        int secondsRemaining,
        long scoringTeamId,
        long scorerId,
        OptionalLong primaryAssistId,
        OptionalLong secondaryAssistId,
        Strength strength,
        String shotType,
        String shotLocation,
        boolean overtime,
        boolean emptyNet,
        boolean gameWinning,
        boolean gameTying,
        boolean goAhead) {

    public GoalEvent {
        if (gameId <= 0 || sequence <= 0 || period <= 0 || secondsRemaining < 0 || scoringTeamId <= 0 || scorerId <= 0) {
            throw new IllegalArgumentException("goal event identifiers and clock values are invalid");
        }
        Objects.requireNonNull(primaryAssistId, "primaryAssistId");
        Objects.requireNonNull(secondaryAssistId, "secondaryAssistId");
        Objects.requireNonNull(strength, "strength");
        Objects.requireNonNull(shotType, "shotType");
        Objects.requireNonNull(shotLocation, "shotLocation");
    }
}
