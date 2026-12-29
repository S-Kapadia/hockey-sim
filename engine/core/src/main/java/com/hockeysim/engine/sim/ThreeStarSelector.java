package com.hockeysim.engine.sim;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Computes the documented game-score leaders with stable player-ID tie breaks. */
public final class ThreeStarSelector {
    public List<ThreeStar> select(long winningTeamId, List<SkaterGameStats> skaters,
            List<GoalieGameStats> goalies) {
        List<ThreeStar> candidates = new ArrayList<>();
        for (SkaterGameStats s : skaters) {
            double score = s.goals() + .7 * s.primaryAssists() + .5 * s.secondaryAssists()
                + .075 * s.shots() + .05 * s.blocks() + .15 * s.plusMinus();
            if (s.teamId() == winningTeamId) score += .1;
            candidates.add(new ThreeStar(1, s.playerId(), false, score));
        }
        for (GoalieGameStats g : goalies) {
            double score = .1 * g.saves() - .75 * g.goalsAgainst();
            if (g.teamId() == winningTeamId) score += .1;
            candidates.add(new ThreeStar(1, g.playerId(), true, score));
        }
        java.util.Set<Long> selectedPlayers = new java.util.HashSet<>();
        List<ThreeStar> ranked = candidates.stream().sorted(Comparator.comparingDouble(ThreeStar::score).reversed()
            .thenComparingLong(ThreeStar::playerId)).filter(star -> selectedPlayers.add(star.playerId())).limit(3).toList();
        List<ThreeStar> result = new ArrayList<>(ranked.size());
        for (int i = 0; i < ranked.size(); i++) {
            ThreeStar star = ranked.get(i);
            result.add(new ThreeStar(i + 1, star.playerId(), star.goalie(), star.score()));
        }
        return List.copyOf(result);
    }
}
