package com.hockeysim.engine.storage;

public record CalibrationRosterPlayer(long playerId, long teamId, String position, int ovr,
        int shotGeneration, int wristShotAccuracy, int defensiveRating, double goalieZoneAverage,
        double playmakingRating, double faceoffRating, String firstName, String lastName,
        String teamAbbrev, String tier, String archetype) {
    public CalibrationRosterPlayer(long playerId, long teamId, String position, int ovr,
            int shotGeneration, int wristShotAccuracy, int defensiveRating, double goalieZoneAverage) {
        this(playerId, teamId, position, ovr, shotGeneration, wristShotAccuracy, defensiveRating,
            goalieZoneAverage, 70, 70, "Player", Long.toString(playerId), Long.toString(teamId), "", "");
    }
    public CalibrationRosterPlayer {
        firstName = firstName == null ? "Player" : firstName;
        lastName = lastName == null ? Long.toString(playerId) : lastName;
        teamAbbrev = teamAbbrev == null ? Long.toString(teamId) : teamAbbrev;
        tier = tier == null ? "" : tier;
        archetype = archetype == null ? "" : archetype;
    }
}
