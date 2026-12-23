package com.hockeysim.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.hockeysim.engine.calendar.AdvanceTarget;
import com.hockeysim.engine.calendar.Phase;
import com.hockeysim.engine.event.DomainEvent;
import com.hockeysim.engine.model.LeagueConfig;
import com.hockeysim.engine.ops.RegularSeasonDayAdvanceHandler;
import com.hockeysim.engine.ops.RegularSeasonRunner;
import com.hockeysim.engine.params.ParamsVersion;
import com.hockeysim.engine.seam.*;
import com.hockeysim.engine.sim.*;
import com.hockeysim.engine.storage.*;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LeagueDailyAdvanceTest {
    @Test
    void advanceRunsTheDateBatchBeforePublishingAndCheckpointsTheNewDay(@TempDir Path dir) throws SQLException {
        LocalDate firstGameDate = LocalDate.of(2026, 9, 29);
        var scheduled = new ScheduleGameRecord(2026L << 32 | 1, 2026, firstGameDate, 1, 2, "evening");
        ScheduleRepository schedules = new ScheduleRepository() {
            public void saveAll(List<ScheduleGameRecord> games) {}
            public void saveSeasonIfAbsent(int season, List<ScheduleGameRecord> games) {}
            public List<ScheduleGameRecord> findByDate(int season, LocalDate date) {
                return date.equals(firstGameDate) ? List.of(scheduled) : List.of();
            }
            public List<ScheduleGameRecord> findSeason(int season) { return List.of(scheduled); }
        };
        List<GameResult> savedBatch = new ArrayList<>();
        try (Connection connection = Database.open(dir.resolve("daily-advance.sqlite"));
             RegularSeasonRunner runner = new RegularSeasonRunner(schedules,
                 (input, home, away) -> new GameResult(input.gameId(), input.date(), input.home().teamId(),
                     input.away().teamId(), 2, 1, false, false, new GameSummary(List.of(), List.of(), 0, 0),
                     List.of(), List.of(), List.of(), List.of()),
                 id -> controller(id), savedBatch::addAll, event -> {}, 2, false)) {
            League league = League.create(new LeagueConfig("Test", 2026, 2026,
                    LocalDate.of(2026, 9, 15)), new ParamsVersion("0.1.0", "abc"), connection,
                Clock.fixed(java.time.Instant.EPOCH, ZoneOffset.UTC), new RegularSeasonDayAdvanceHandler(runner));
            List<DomainEvent> events = new ArrayList<>();
            league.subscribe(events::add);

            league.advance(new AdvanceTarget.Days(14));

            assertEquals(Phase.REGULAR_SEASON, league.calendar().currentPhase());
            assertEquals(firstGameDate, league.calendar().currentDate());
            assertEquals(1, savedBatch.size());
            assertEquals(1, events.stream().filter(event -> event instanceof DomainEvent.GameFinal).count());
            assertEquals(firstGameDate, new SqliteCalendarStateRepository(connection).find().orElseThrow().currentDate());
            assertEquals(Phase.REGULAR_SEASON, new SqliteCalendarStateRepository(connection).find().orElseThrow().phase());
        }
    }

    private static TeamController controller(long id) {
        long base = id * 100;
        LineAssignment lines = new LineAssignment(List.of(List.of(base + 1, base + 2, base + 3),
            List.of(base + 4, base + 5, base + 6), List.of(base + 7, base + 8, base + 9),
            List.of(base + 10, base + 11, base + 12)), List.of(List.of(base + 13, base + 14),
            List.of(base + 15, base + 16), List.of(base + 17, base + 18)), base + 19, base + 20);
        return new TeamController() {
            public LineAssignment chooseLines(TeamView view) { return lines; }
            public CallupDecision chooseCallups(TeamView view) { return new CallupDecision(); }
            public TradeOutcome respondToTrade(TeamView view, TradeProposal proposal) { return null; }
            public SigningDecision chooseSignings(TeamView view) { return new SigningDecision(); }
            public DraftPickDecision chooseDraftPick(TeamView view) { return new DraftPickDecision(); }
        };
    }
}
