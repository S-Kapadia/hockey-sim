package com.hockeysim.engine.storage;

public record PlayerSeasonStatsRecord(
        int season,
        long teamId,
        int gamesPlayed,
        int goals,
        int assists,
        int points,
        int plusMinus,
        int wins,
        int losses,
        int overtimeLosses,
        int saves,
        int shotsAgainst) {}
