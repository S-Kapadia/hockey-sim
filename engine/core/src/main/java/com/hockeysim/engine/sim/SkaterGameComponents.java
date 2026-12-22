package com.hockeysim.engine.sim;

import java.util.Map;

/** Extended per-game skater components populated from E2 shot, faceoff and goal events. */
public record SkaterGameComponents(int powerPlayGoals, int powerPlayAssists, int shortHandedGoals,
        int shortHandedAssists, int gameWinningGoals, int overtimeGoals, int emptyNetGoals,
        int gameTyingGoals, int goAheadGoals, int thirdPeriodGoals, double individualXg,
        Map<String, Integer> goalsByShotType, Map<String, Integer> shotsByShotType,
        int fiveOnFiveAttemptsFor, int fiveOnFiveAttemptsAgainst, int fiveOnFiveShotsFor,
        int fiveOnFiveShotsAgainst, double fiveOnFiveXgFor, double fiveOnFiveXgAgainst,
        int fiveOnFiveGoalsFor, int fiveOnFiveGoalsAgainst, int offensiveZoneStarts,
        int defensiveZoneStarts, int neutralZoneStarts, int offensiveFaceoffsWon,
        int offensiveFaceoffsLost, int defensiveFaceoffsWon, int defensiveFaceoffsLost,
        int neutralFaceoffsWon, int neutralFaceoffsLost) {
    public SkaterGameComponents {
        goalsByShotType = Map.copyOf(goalsByShotType);
        shotsByShotType = Map.copyOf(shotsByShotType);
    }
    public static SkaterGameComponents empty() {
        return new SkaterGameComponents(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            Map.of(), Map.of(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }
}
