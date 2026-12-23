package com.hockeysim.engine.ops;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.hockeysim.engine.event.DomainEvent;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.seam.*;
import com.hockeysim.engine.sim.DefaultGameEngine;
import com.hockeysim.engine.sim.GameResult;
import com.hockeysim.engine.storage.ScheduleGameRecord;
import com.hockeysim.engine.storage.ScheduleRepository;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class ParallelRegularSeasonRunnerTest {
    @Test
    void sequentialAndParallelDateBatchesProduceIdenticalResultsAndOrderedWrites() {
        var schedule = schedule();
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        var engine = new DefaultGameEngine(params, new RngStreams(22441));
        List<GameResult> sequential = run(schedule, engine, true);
        List<GameResult> parallel = run(schedule, engine, false);

        assertEquals(sequential, parallel);
        assertEquals(schedule.stream().map(ScheduleGameRecord::id).sorted().toList(),
            parallel.stream().map(GameResult::gameId).toList());
    }

    private static List<GameResult> run(List<ScheduleGameRecord> schedule,
            DefaultGameEngine engine, boolean forceSequential) {
        ScheduleRepository repository = new ScheduleRepository() {
            public void saveAll(List<ScheduleGameRecord> ignored) {}
            public void saveSeasonIfAbsent(int season, List<ScheduleGameRecord> ignored) {}
            public List<ScheduleGameRecord> findByDate(int season, LocalDate date) { return schedule; }
            public List<ScheduleGameRecord> findSeason(int season) { return schedule; }
        };
        List<GameResult> written = new java.util.ArrayList<>();
        try (RegularSeasonRunner runner = new RegularSeasonRunner(repository, engine,
                teamId -> controller(teamId), batch -> written.addAll(batch), event -> {}, 4, forceSequential)) {
            List<GameResult> results = runner.runDate(2026, schedule.getFirst().date());
            assertEquals(results, written);
            return results;
        }
    }

    private static List<ScheduleGameRecord> schedule() {
        LocalDate date = LocalDate.of(2026, 10, 1);
        return java.util.stream.IntStream.range(0, 16).mapToObj(index ->
            new ScheduleGameRecord(2026L << 32 | (index + 1), 2026, date,
                2L * index + 1, 2L * index + 2, index % 3 == 0 ? "afternoon" : "evening")).toList();
    }

    private static TeamController controller(long base) {
        LineAssignment lines = new LineAssignment(
            List.of(List.of(base + 1, base + 2, base + 3), List.of(base + 4, base + 5, base + 6),
                List.of(base + 7, base + 8, base + 9), List.of(base + 10, base + 11, base + 12)),
            List.of(List.of(base + 13, base + 14), List.of(base + 15, base + 16),
                List.of(base + 17, base + 18)), base + 19, base + 20);
        return new TeamController() {
            public LineAssignment chooseLines(TeamView view) { return lines; }
            public CallupDecision chooseCallups(TeamView view) { return new CallupDecision(); }
            public TradeOutcome respondToTrade(TeamView view, TradeProposal proposal) { return null; }
            public SigningDecision chooseSignings(TeamView view) { return new SigningDecision(); }
            public DraftPickDecision chooseDraftPick(TeamView view) { return new DraftPickDecision(); }
        };
    }
}
