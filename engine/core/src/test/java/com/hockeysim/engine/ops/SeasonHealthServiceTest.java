package com.hockeysim.engine.ops;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.storage.*;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SeasonHealthServiceTest {
    @Test
    void reportsBrokenFixtureWithMachineReadableFailedChecks(@TempDir Path dir) throws Exception {
        try (Connection connection = Database.open(dir.resolve("corrupt-season.sqlite"))) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            var teams = new SqliteTeamRepository(connection);
            var rows = new ArrayList<TeamRecord>();
            for (int i = 0; i < 32; i++) rows.add(new TeamRecord("T" + i, "Team " + i,
                i < 16 ? "East" : "West", (i < 16 ? "E" : "W") + (i % 4)));
            teams.saveAll(rows);
            var schedules = new SqliteScheduleRepository(connection);
            var games = new SqliteGameRepository(connection);
            LocalDate date = LocalDate.of(2026, 10, 1);
            schedules.saveAll(java.util.List.of(
                new ScheduleGameRecord(1, 2026, date, 1, 2, "evening"),
                new ScheduleGameRecord(2, 2026, date, 1, 3, "evening")));
            games.saveGame(new GameRecord(1, date, 1, 2, 1, 0, false, false, 0, 0));
            var rosterHistory = new SqliteDailyRosterHistoryRepository(connection);
            rosterHistory.save(2026, date, "PRE_GAME", LongStream.rangeClosed(1, 32)
                .mapToObj(teamId -> new RosterCountPeak(teamId, teamId == 7 ? 23 : 22, date, "PRE_GAME")).toList());
            rosterHistory.save(2026, date, "POST_GAME", LongStream.rangeClosed(1, 32)
                .mapToObj(teamId -> new RosterCountPeak(teamId, 22, date, "POST_GAME")).toList());
            SeasonHealthReport report = new SeasonHealthService().inspect(2026, teams, schedules, games,
                new SeasonStatsService(new SqliteSeasonStatsRepository(connection)),
                new SqliteRosterSlotRepository(connection), new SqliteInjuredReserveRepository(connection),
                new SqliteFreeAgentRepository(connection), new SqlitePlayoffRepository(connection),
                new SqliteDailyRosterHistoryRepository(connection),
                LocalDate.of(2026, 10, 1), LocalDate.of(2027, 4, 30));
            assertFalse(report.healthy());
            assertTrue(report.checks().stream().anyMatch(c -> c.name().equals("schedule_timing") && !c.passed()));
            assertTrue(report.checks().stream().anyMatch(c -> c.name().equals("active_roster_daily_limit") && c.passed()
                && c.details().contains("max_active=23 team=7")));
            assertTrue(report.toJson().contains("\"healthy\":false"));
            rosterHistory.save(2026, date.plusDays(1), "PRE_GAME", LongStream.rangeClosed(1, 32)
                .mapToObj(teamId -> new RosterCountPeak(teamId, teamId == 8 ? 24 : 22, date.plusDays(1), "PRE_GAME")).toList());
            SeasonHealthReport overLimit = new SeasonHealthService().inspect(2026, teams, schedules, games,
                new SeasonStatsService(new SqliteSeasonStatsRepository(connection)),
                new SqliteRosterSlotRepository(connection), new SqliteInjuredReserveRepository(connection),
                new SqliteFreeAgentRepository(connection), new SqlitePlayoffRepository(connection), rosterHistory,
                LocalDate.of(2026, 10, 1), LocalDate.of(2027, 4, 30));
            assertTrue(overLimit.checks().stream().anyMatch(c -> c.name().equals("active_roster_daily_limit") && !c.passed()
                && c.details().contains("max_active=24 team=8")));
        }
    }
}
