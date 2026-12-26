package com.hockeysim.engine.storage;

public record CalibrationRosterPlayer(long playerId, long teamId, String position, int ovr,
        int shotGeneration, int wristShotAccuracy, int defensiveRating, double goalieZoneAverage,
        double playmakingRating, double faceoffRating, String firstName, String lastName,
        String teamAbbrev, String tier, String archetype, double gloveHigh, double gloveLow,
        double blockerHigh, double blockerLow, double fiveHole, String secondaryPosition,
        double secondaryPositionFamiliarity) {
    public CalibrationRosterPlayer(long playerId, long teamId, String position, int ovr,
            int shotGeneration, int wristShotAccuracy, int defensiveRating, double goalieZoneAverage,
            double playmakingRating, double faceoffRating, String firstName, String lastName,
            String teamAbbrev, String tier, String archetype, double gloveHigh, double gloveLow,
            double blockerHigh, double blockerLow, double fiveHole) {
        this(playerId, teamId, position, ovr, shotGeneration, wristShotAccuracy, defensiveRating,
            goalieZoneAverage, playmakingRating, faceoffRating, firstName, lastName, teamAbbrev, tier, archetype,
            gloveHigh, gloveLow, blockerHigh, blockerLow, fiveHole, null, 0);
    }
    public CalibrationRosterPlayer(long playerId, long teamId, String position, int ovr,
            int shotGeneration, int wristShotAccuracy, int defensiveRating, double goalieZoneAverage,
            double playmakingRating, double faceoffRating, String firstName, String lastName,
            String teamAbbrev, String tier, String archetype) {
        this(playerId, teamId, position, ovr, shotGeneration, wristShotAccuracy, defensiveRating,
            goalieZoneAverage, playmakingRating, faceoffRating, firstName, lastName, teamAbbrev, tier, archetype,
            goalieZoneAverage, goalieZoneAverage, goalieZoneAverage, goalieZoneAverage, goalieZoneAverage, null, 0);
    }
    public CalibrationRosterPlayer(long playerId, long teamId, String position, int ovr,
            int shotGeneration, int wristShotAccuracy, int defensiveRating, double goalieZoneAverage) {
        this(playerId, teamId, position, ovr, shotGeneration, wristShotAccuracy, defensiveRating,
            goalieZoneAverage, 70, 70, "Player", Long.toString(playerId), Long.toString(teamId), "", "",
            goalieZoneAverage, goalieZoneAverage, goalieZoneAverage, goalieZoneAverage, goalieZoneAverage);
    }
    public CalibrationRosterPlayer {
        firstName = firstName == null ? "Player" : firstName;
        lastName = lastName == null ? Long.toString(playerId) : lastName;
        teamAbbrev = teamAbbrev == null ? Long.toString(teamId) : teamAbbrev;
        tier = tier == null ? "" : tier;
        archetype = archetype == null ? "" : archetype;
    }
}
