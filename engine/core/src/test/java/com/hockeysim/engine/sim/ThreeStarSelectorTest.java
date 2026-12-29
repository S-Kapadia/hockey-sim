package com.hockeysim.engine.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import java.util.List;

class ThreeStarSelectorTest {
    @Test
    void appliesDocumentedGameScoreAndStablePlayerIdTieBreak() {
        var skaters = List.of(
            new SkaterGameStats(1, 1, 12, 1, 1, 0, 2, 0, 0, 1, 900, 900, 0, 0, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
            new SkaterGameStats(1, 1, 11, 1, 1, 0, 2, 0, 0, 1, 900, 900, 0, 0, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0));
        var stars = new ThreeStarSelector().select(1, skaters, List.of());
        assertEquals(List.of(11L, 12L), stars.stream().map(ThreeStar::playerId).toList());
        assertEquals(List.of(1, 2), stars.stream().map(ThreeStar::star).toList());
    }

    @Test
    void goaliesReceiveSavesAndGoalsAgainstGameScore() {
        var goalies = List.of(new GoalieGameStats(1, 1, 2, true, 3600, 30, 29, 1, 2.4, 0, 0, 0, 0));
        var stars = new ThreeStarSelector().select(1, List.of(), goalies);
        assertEquals(2.25, stars.get(0).score(), 1e-9);
        assertEquals(true, stars.get(0).goalie());
    }

    @Test
    void onePlayerCannotReceiveMultipleStarsFromDuplicateGameStatRows() {
        var skaters = List.of(
            new SkaterGameStats(1, 1, 9, 2, 1, 0, 3, 0, 0, 2, 900, 900, 0, 0, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
            new SkaterGameStats(1, 2, 9, 1, 1, 0, 2, 0, 0, 1, 700, 700, 0, 0, 8, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
            new SkaterGameStats(1, 1, 10, 1, 1, 0, 2, 0, 0, 1, 800, 800, 0, 0, 9, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0));
        var stars = new ThreeStarSelector().select(1, skaters, List.of());
        assertEquals(2, stars.size());
        assertEquals(List.of(9L, 10L), stars.stream().map(ThreeStar::playerId).toList());
    }
}
