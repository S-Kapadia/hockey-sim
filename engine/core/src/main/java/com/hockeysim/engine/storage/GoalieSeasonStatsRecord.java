package com.hockeysim.engine.storage;

public record GoalieSeasonStatsRecord(long playerId, String name, String nationality, long teamId,
        String teamAbbreviation, int gamesPlayed, int starts, int wins, int losses, int overtimeLosses,
        double savePercentage, double goalsAgainstAverage, int shutouts) {}
