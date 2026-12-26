package com.hockeysim.engine.ops;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.storage.*;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SeasonHealthServiceTest {
    @Test
    void scoringHealthChecksFlagPpStatDriftAndTiedShootoutTally(@TempDir Path dir) throws Exception {
        try (Connection connection = Database.open(dir.resolve("scoring-audit.sqlite"))) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            var teams = new SqliteTeamRepository(connection);
            teams.saveAll(List.of(new TeamRecord("AAA", "A", "A", "A"), new TeamRecord("BBB", "B", "B", "B")));
            try (PreparedStatement player = connection.prepareStatement("""
                    INSERT INTO players (id, first_name, last_name, nationality, birth_date, birthplace_city,
                        birthplace_region, height_cm, weight_kg, handedness, primary_position,
                        secondary_position_familiarity, preferred_jersey_number, is_udfa)
                    VALUES (100, 'Test', 'Scorer', 'CAN', '2000-01-01', 'Toronto', 'ON', 180, 80, 'L', 'C', 0, 1, 1)
                    """)) { player.executeUpdate(); }
            var roster = new SqliteRosterSlotRepository(connection);
            roster.assign(1, 100, com.hockeysim.engine.model.RosterStatus.ACTIVE, null);
            roster.assign(2, 100, com.hockeysim.engine.model.RosterStatus.ACTIVE, null);
            LocalDate date = LocalDate.of(2026, 10, 1);
            var schedules = new SqliteScheduleRepository(connection);
            schedules.saveAll(List.of(new ScheduleGameRecord(1, 2026, date, 1, 2, "evening"),
                new ScheduleGameRecord(2, 2026, date.plusDays(1), 1, 2, "evening")));
            var goal = new com.hockeysim.engine.sim.GoalEvent(1, 1, 1, 600, 1, 100,
                java.util.OptionalLong.empty(), java.util.OptionalLong.empty(),
                com.hockeysim.engine.sim.Strength.POWER_PLAY, "wrist", "slot", false, false, false, false, true);
            var scorer = new com.hockeysim.engine.sim.SkaterGameStats(1, 1, 100, 1, 0, 0, 1, 0, 0,
                0, 300, 0, 300, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
            var teamsStats = List.of(new com.hockeysim.engine.sim.TeamGameStats(1, 1, 1, 0, 1, 1, 0, 0,
                    1, 0, 1, 0, 0, 0, 0, 0, 0),
                new com.hockeysim.engine.sim.TeamGameStats(1, 2, 0, 1, 0, 0, 0, 0,
                    0, 0, 1, 1, 0, 0, 0, 0, 0));
            new GameResultWriter(connection).write(new com.hockeysim.engine.sim.GameResult(1, date, 1, 2, 1, 0,
                false, false, new com.hockeysim.engine.sim.GameSummary(List.of(), List.of(), 0, 0),
                List.of(goal), List.of(scorer), List.of(), teamsStats));
            new SqliteGameRepository(connection).saveGame(new GameRecord(2, date.plusDays(1), 1, 2,
                1, 0, true, true, 1, 1));

            SeasonHealthReport report = new SeasonHealthService().inspect(2026, teams, schedules,
                new SqliteGameRepository(connection), new SeasonStatsService(new SqliteSeasonStatsRepository(connection)),
                new SqliteRosterSlotRepository(connection), new SqliteInjuredReserveRepository(connection),
                new SqliteFreeAgentRepository(connection), new SqlitePlayoffRepository(connection),
                new SqliteDailyRosterHistoryRepository(connection), date, date.plusDays(2));

            assertFalse(report.checks().stream().filter(check -> check.name().equals("special_teams_goal_reconciliation"))
                .findFirst().orElseThrow().passed());
            assertFalse(report.checks().stream().filter(check -> check.name().equals("shootout_final_score_reconciliation"))
                .findFirst().orElseThrow().passed());
            assertFalse(report.checks().stream().filter(check -> check.name().equals("active_players_have_one_team"))
                .findFirst().orElseThrow().passed());
            assertTrue(report.warnings().stream().anyMatch(warning -> warning.contains("short lineup: team 1")));
            assertTrue(report.toJson().contains("\"warnings\":[\"short lineup:"));
            assertTrue(report.checks().stream().noneMatch(check -> check.name().equals("short_lineup")));
        }
    }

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
