package com.hockeysim.engine.storage;

public interface SeasonStatsRepository {
    SeasonStatsTotals aggregate(int season);
    default ScoringAuditTotals scoringAudit(int season) {
        return new ScoringAuditTotals(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }
}
