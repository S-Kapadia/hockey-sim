package com.hockeysim.engine.storage;

public record CalibrationRosterPlayer(long playerId, long teamId, String position, int ovr,
        int shotGeneration, int wristShotAccuracy, int defensiveRating, double goalieZoneAverage) {}
