package com.hockeysim.engine.sim;

import java.util.OptionalLong;

public record ScoringPlay(
        int period,
        int secondsRemaining,
        long scoringTeamId,
        long scorerId,
        OptionalLong primaryAssistId,
        OptionalLong secondaryAssistId,
        Strength strength,
        String description) {}
