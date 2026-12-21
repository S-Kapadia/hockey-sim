package com.hockeysim.engine.sim;

import java.util.List;
import java.util.Map;
import com.hockeysim.engine.sim.shots.DangerTier;

public record GameSummary(List<ScoringPlay> scoringPlays, List<ThreeStar> threeStars, int shootoutHomeGoals,
        int shootoutAwayGoals, Map<DangerTier, Integer> shotsByDangerTier, int homeAttempts, int awayAttempts,
        int homeShots, int awayShots, int overtimeSeconds, int overtimeSkatersPerSide,
        int powerPlayOpportunities, int powerPlayGoals, int emptyNetGoals, int goaliePulls,
        List<InjuryEvent> injuries) {
    public GameSummary(List<ScoringPlay> scoringPlays, List<ThreeStar> threeStars, int shootoutHomeGoals,
            int shootoutAwayGoals) {
        this(scoringPlays, threeStars, shootoutHomeGoals, shootoutAwayGoals, Map.of(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, List.of());
    }
    public GameSummary {
        scoringPlays = List.copyOf(scoringPlays);
        threeStars = List.copyOf(threeStars);
        shotsByDangerTier = Map.copyOf(shotsByDangerTier);
        injuries = List.copyOf(injuries);
        if (shootoutHomeGoals < 0 || shootoutAwayGoals < 0 || threeStars.size() > 3 || homeAttempts < 0
                || awayAttempts < 0 || homeShots < 0 || awayShots < 0 || overtimeSeconds < 0
                || powerPlayOpportunities < 0 || powerPlayGoals < 0 || emptyNetGoals < 0 || goaliePulls < 0
                || (overtimeSkatersPerSide != 0 && overtimeSkatersPerSide != 3 && overtimeSkatersPerSide != 5)) {
            throw new IllegalArgumentException("invalid game summary values");
        }
    }
}
