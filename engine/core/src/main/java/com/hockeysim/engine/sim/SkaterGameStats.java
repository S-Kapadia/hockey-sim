package com.hockeysim.engine.sim;

public record SkaterGameStats(long gameId, long teamId, long playerId, int goals, int primaryAssists,
        int secondaryAssists, int shots, int missedShots, int blockedShots, int plusMinus, int totalToiSeconds,
        int evToiSeconds, int ppToiSeconds, int shToiSeconds, int shifts, int hits, int hitsTaken,
        int blocks, int takeaways, int giveaways, int penaltyMinutes, int penaltiesTaken, int penaltiesDrawn,
        int shootoutAttempts, int shootoutGoals, SkaterGameComponents components) {
    public SkaterGameStats(long gameId, long teamId, long playerId, int goals, int primaryAssists,
            int secondaryAssists, int shots, int missedShots, int blockedShots, int plusMinus, int totalToiSeconds,
            int evToiSeconds, int ppToiSeconds, int shToiSeconds, int shifts, int hits, int hitsTaken,
            int blocks, int takeaways, int giveaways, int penaltyMinutes, int penaltiesTaken, int penaltiesDrawn,
            int shootoutAttempts, int shootoutGoals) {
        this(gameId, teamId, playerId, goals, primaryAssists, secondaryAssists, shots, missedShots, blockedShots,
            plusMinus, totalToiSeconds, evToiSeconds, ppToiSeconds, shToiSeconds, shifts, hits, hitsTaken, blocks,
            takeaways, giveaways, penaltyMinutes, penaltiesTaken, penaltiesDrawn, shootoutAttempts, shootoutGoals,
            SkaterGameComponents.empty());
    }
    public SkaterGameStats {
        if (components == null) throw new IllegalArgumentException("skater components are required");
        if (gameId <= 0 || teamId <= 0 || playerId <= 0) {
            throw new IllegalArgumentException("stat identifiers must be positive");
        }
        if (goals < 0 || primaryAssists < 0 || secondaryAssists < 0 || shots < 0 || missedShots < 0
                || blockedShots < 0 || totalToiSeconds < 0 || evToiSeconds < 0 || ppToiSeconds < 0
                || shToiSeconds < 0 || shifts < 0 || hits < 0 || hitsTaken < 0 || blocks < 0
                || takeaways < 0 || giveaways < 0 || penaltyMinutes < 0 || penaltiesTaken < 0
                || penaltiesDrawn < 0 || shootoutAttempts < 0 || shootoutGoals < 0) {
            throw new IllegalArgumentException("counting stats and time cannot be negative");
        }
    }
}
