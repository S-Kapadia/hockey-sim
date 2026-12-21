package com.hockeysim.engine.sim;

import java.util.List;

public record GameSummary(List<ScoringPlay> scoringPlays, List<ThreeStar> threeStars, int shootoutHomeGoals,
        int shootoutAwayGoals) {
    public GameSummary {
        scoringPlays = List.copyOf(scoringPlays);
        threeStars = List.copyOf(threeStars);
        if (shootoutHomeGoals < 0 || shootoutAwayGoals < 0 || threeStars.size() > 3) {
            throw new IllegalArgumentException("invalid game summary values");
        }
    }
}
