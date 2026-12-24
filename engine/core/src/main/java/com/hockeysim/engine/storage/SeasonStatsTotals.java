package com.hockeysim.engine.storage;

public record SeasonStatsTotals(long games, long gameGoals, long shootoutGames, long teamGoalsFor,
        long teamGoalsAgainst, long skaterGoals, long goalEvents, long assists, long skaterToiSeconds,
        long goalieStarts, long goalieWins, long goalieLosses, long goalieOvertimeLosses) {}
