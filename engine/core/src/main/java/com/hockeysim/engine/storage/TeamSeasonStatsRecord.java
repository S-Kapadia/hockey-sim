package com.hockeysim.engine.storage;

public record TeamSeasonStatsRecord(long teamId, String abbreviation, String name, int gamesPlayed,
        int points, int goalsFor, int goalsAgainst, double powerPlayPercentage, double penaltyKillPercentage,
        double shotsForPerGame, double shotsAgainstPerGame) {}
