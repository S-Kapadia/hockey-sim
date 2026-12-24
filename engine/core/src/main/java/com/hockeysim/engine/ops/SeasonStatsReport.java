package com.hockeysim.engine.ops;

import com.hockeysim.engine.storage.SeasonStatsTotals;

public record SeasonStatsReport(int season, SeasonStatsTotals totals, long regulationOvertimeGoals,
        boolean teamGoalsReconcile, boolean skaterGoalsReconcile, boolean goalieDecisionsReconcile) {
    public boolean reconciled() { return teamGoalsReconcile && skaterGoalsReconcile && goalieDecisionsReconcile; }
}
