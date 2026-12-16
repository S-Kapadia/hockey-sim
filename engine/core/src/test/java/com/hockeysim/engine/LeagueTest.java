package com.hockeysim.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.calendar.AdvanceTarget;
import com.hockeysim.engine.calendar.Phase;
import com.hockeysim.engine.event.DomainEvent;
import com.hockeysim.engine.model.LeagueConfig;
import com.hockeysim.engine.params.ParamsVersion;
import com.hockeysim.engine.storage.CalendarStateRepository;
import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.LeagueRepository;
import com.hockeysim.engine.storage.SqliteCalendarStateRepository;
import com.hockeysim.engine.storage.SqliteLeagueRepository;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LeagueTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-16T00:00:00Z"), ZoneOffset.UTC);

    @Test
    void createWritesAValidEmptySave(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("new-league.sqlite");
        LeagueConfig config = new LeagueConfig("Test League", 42L, 2026, LocalDate.of(2026, 10, 1));
        ParamsVersion paramsVersion = new ParamsVersion("0.1.0", "abc123");

        try (Connection connection = Database.open(dbFile)) {
            League.create(config, paramsVersion, connection, FIXED_CLOCK);

            LeagueRepository leagueRepository = new SqliteLeagueRepository(connection);
            CalendarStateRepository calendarStateRepository = new SqliteCalendarStateRepository(connection);

            assertTrue(leagueRepository.find().isPresent());
            assertEquals("Test League", leagueRepository.find().get().name());
            assertEquals(42L, leagueRepository.find().get().seed());

            assertTrue(calendarStateRepository.find().isPresent());
            assertEquals(LocalDate.of(2026, 10, 1), calendarStateRepository.find().get().currentDate());
            assertEquals(Phase.PRESEASON, calendarStateRepository.find().get().phase());
        }
    }

    @Test
    void advancePersistsTheNewCalendarState(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("advance.sqlite");
        LeagueConfig config = new LeagueConfig("Test League", 42L, 2026, LocalDate.of(2026, 10, 1));
        ParamsVersion paramsVersion = new ParamsVersion("0.1.0", "abc123");

        try (Connection connection = Database.open(dbFile)) {
            League league = League.create(config, paramsVersion, connection, FIXED_CLOCK);
            league.advance(new AdvanceTarget.Days(3));

            CalendarStateRepository calendarStateRepository = new SqliteCalendarStateRepository(connection);
            assertEquals(LocalDate.of(2026, 10, 4), calendarStateRepository.find().get().currentDate());
        }
    }

    @Test
    void subscribeReceivesEventsEmittedByAdvance(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("events.sqlite");
        LeagueConfig config = new LeagueConfig("Test League", 42L, 2026, LocalDate.of(2026, 10, 1));
        ParamsVersion paramsVersion = new ParamsVersion("0.1.0", "abc123");

        try (Connection connection = Database.open(dbFile)) {
            League league = League.create(config, paramsVersion, connection, FIXED_CLOCK);
            List<DomainEvent> seen = new ArrayList<>();
            league.subscribe(seen::add);

            league.advance(new AdvanceTarget.Days(2));

            assertEquals(2, seen.stream().filter(e -> e instanceof DomainEvent.DayAdvanced).count());
        }
    }
}
