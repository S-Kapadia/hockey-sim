package com.hockeysim.engine.ops;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.storage.SeasonStatsRepository;
import com.hockeysim.engine.storage.SeasonStatsTotals;
import org.junit.jupiter.api.Test;

class SeasonStatsServiceTest {
    @Test
    void reconcilesGoalLinesWhenSavedFinalScoreIncludesShootoutDisplayGoals() {
        SeasonStatsRepository totals = season -> new SeasonStatsTotals(1, 5, 1, 3, 3, 3, 3,
            1, 3600, 1, 1, 1, 0);
        SeasonStatsReport report = new SeasonStatsService(totals).reconcile(2026);
        assertTrue(report.reconciled());
        assertTrue(report.teamGoalsReconcile());
        assertTrue(report.skaterGoalsReconcile());
    }
}
