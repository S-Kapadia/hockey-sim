package com.hockeysim.engine.ops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.event.DomainEvent;
import com.hockeysim.engine.seam.*;
import com.hockeysim.engine.sim.*;
import com.hockeysim.engine.storage.ScheduleGameRecord;
import com.hockeysim.engine.storage.ScheduleRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class RegularSeasonRunnerTest {
    @Test
    void runsGamesInStableOrderThroughControllerSuppliedLinesAndWritesBeforePublishing() {
        LocalDate date = LocalDate.of(2026, 10, 1);
        List<ScheduleGameRecord> games = List.of(
            new ScheduleGameRecord(9, 2026, date, 1, 2, "evening"),
            new ScheduleGameRecord(3, 2026, date, 3, 4, "afternoon"));
        ScheduleRepository repository = new ScheduleRepository() {
            public void saveAll(List<ScheduleGameRecord> ignored) {}
            public void saveSeasonIfAbsent(int season, List<ScheduleGameRecord> ignored) {}
            public List<ScheduleGameRecord> findByDate(int season, LocalDate day) { return games; }
            public List<ScheduleGameRecord> findSeason(int season) { return games; }
        };
        List<String> order = Collections.synchronizedList(new ArrayList<>());
        GameEngine engine = (input, home, away) -> {
            assertEquals(4, home.chooseLines(input.home()).forwardLines().size());
            assertEquals(GameMode.REGULAR_SEASON, input.mode());
            order.add("sim:" + input.gameId());
            return new GameResult(input.gameId(), input.date(), input.home().teamId(), input.away().teamId(),
                2, 1, false, false, new GameSummary(List.of(), List.of(), 0, 0), List.of(), List.of(), List.of(), List.of());
        };
        try (RegularSeasonRunner runner = new RegularSeasonRunner(repository, engine, id -> controller(id),
                batch -> order.add("write:" + batch.stream().map(GameResult::gameId).toList()), event -> {
                    assertTrue(order.stream().anyMatch(value -> value.startsWith("write:")));
                    order.add("event:" + ((DomainEvent.GameFinal) event).gameId());
                }, 2, false)) {
            var results = runner.runDate(2026, date);
            assertEquals(List.of(3L, 9L), results.stream().map(GameResult::gameId).toList());
        }
        assertEquals("write:[3, 9]", order.stream().filter(value -> value.startsWith("write:")).findFirst().orElseThrow());
        assertEquals(List.of("event:3", "event:9"), order.stream().filter(value -> value.startsWith("event:")).toList());
        assertEquals(2, order.stream().filter(value -> value.startsWith("sim:")).count());
    }

    private static TeamController controller(long id) {
        return new TeamController() {
            public LineAssignment chooseLines(TeamView view) {
                long base = id * 100;
                return new LineAssignment(List.of(List.of(base + 1, base + 2, base + 3),
                    List.of(base + 4, base + 5, base + 6), List.of(base + 7, base + 8, base + 9),
                    List.of(base + 10, base + 11, base + 12)), List.of(List.of(base + 13, base + 14),
                    List.of(base + 15, base + 16), List.of(base + 17, base + 18)), base + 19, base + 20);
            }
            public CallupDecision chooseCallups(TeamView view) { return null; }
            public TradeOutcome respondToTrade(TeamView view, TradeProposal proposal) { return null; }
            public SigningDecision chooseSignings(TeamView view) { return null; }
            public DraftPickDecision chooseDraftPick(TeamView view) { return null; }
        };
    }
}
