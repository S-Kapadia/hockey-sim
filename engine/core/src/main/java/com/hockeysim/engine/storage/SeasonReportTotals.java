package com.hockeysim.engine.storage;

public record SeasonReportTotals(long games, long goals, long shots, long powerPlayOpportunities,
        long powerPlayGoals, long overtimeGames, long shootoutGames, long emptyNetGoals,
        long rebounds, long goalieShots, long goalieSaves) {}
