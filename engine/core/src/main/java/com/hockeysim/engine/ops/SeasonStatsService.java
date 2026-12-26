package com.hockeysim.engine.ops;

import com.hockeysim.engine.storage.SeasonStatsRepository;
import java.util.Objects;

/** Idempotent season totals are recomputed from persisted game lines on every request. */
public final class SeasonStatsService {
    private final SeasonStatsRepository repository;
    public SeasonStatsService(SeasonStatsRepository repository) { this.repository = Objects.requireNonNull(repository); }

    public SeasonStatsReport reconcile(int season) {
        var totals = repository.aggregate(season);
        long normalGoals = totals.teamGoalsFor();
        return new SeasonStatsReport(season, totals, normalGoals,
            totals.teamGoalsFor() == totals.teamGoalsAgainst(),
            totals.skaterGoals() == normalGoals && totals.goalEvents() == normalGoals,
            totals.goalieWins() + totals.goalieLosses() + totals.goalieOvertimeLosses() == totals.games() * 2);
    }

    public com.hockeysim.engine.storage.ScoringAuditTotals scoringAudit(int season) {
        return repository.scoringAudit(season);
    }
}
