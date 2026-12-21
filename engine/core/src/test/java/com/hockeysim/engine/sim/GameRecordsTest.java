package com.hockeysim.engine.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.seam.TeamView;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class GameRecordsTest {
    @Test
    void gameInputRejectsSameTeamOnBothSides() {
        assertThrows(IllegalArgumentException.class, () -> new GameInput(1, 2026, LocalDate.of(2026, 10, 1),
            new TeamView(7), new TeamView(7), GameMode.REGULAR_SEASON));
    }

    @Test
    void gameResultCopiesItsCollections() {
        List<GoalEvent> goals = new ArrayList<>();
        List<SkaterGameStats> skaters = new ArrayList<>();
        GameResult result = new GameResult(1, LocalDate.of(2026, 10, 1), 7, 8, 0, 0, false, false,
            new GameSummary(List.of(), List.of(), 0, 0), goals, skaters, List.of(), List.of());
        goals.add(new GoalEvent(1, 1, 1, 10, 7, 11, java.util.OptionalLong.empty(),
            java.util.OptionalLong.empty(), Strength.EVEN_STRENGTH, "wrist", "slot", false, false,
            false, false, false));
        assertTrue(result.goals().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> result.goals().clear());
        assertEquals(0, result.skaterStats().size());
    }

    @Test
    void gameSummaryCopiesScoringAndThreeStarLists() {
        List<ScoringPlay> plays = new ArrayList<>();
        GameSummary summary = new GameSummary(plays, List.of(), 0, 0);
        assertThrows(UnsupportedOperationException.class, () -> summary.scoringPlays().add(null));
    }
}
