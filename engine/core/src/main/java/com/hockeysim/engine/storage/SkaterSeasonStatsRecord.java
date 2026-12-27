package com.hockeysim.engine.storage;

public record SkaterSeasonStatsRecord(long playerId, String name, String nationality, String position,
        long teamId, String teamAbbreviation, int gamesPlayed, int goals, int assists, int points,
        int plusMinus, int penaltyMinutes, int shots, double shootingPercentage, double toiPerGameMinutes,
        int powerPlayPoints, int shortHandedPoints, int hits, int blocks) {}
