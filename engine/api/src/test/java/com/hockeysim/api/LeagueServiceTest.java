package com.hockeysim.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.hockeysim.engine.calendar.Phase;
import com.hockeysim.engine.params.ParamsVersion;
import com.hockeysim.engine.storage.CalendarStateRecord;
import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.LeagueRecord;
import com.hockeysim.engine.storage.MigrationRunner;
import com.hockeysim.engine.storage.Migrations;
import com.hockeysim.engine.storage.SqliteCalendarStateRepository;
import com.hockeysim.engine.storage.SqliteLeagueRepository;
import com.hockeysim.engine.storage.SqliteRosterSlotRepository;
import com.hockeysim.engine.storage.GameRecord;
import com.hockeysim.engine.storage.SqliteGameRepository;
import com.hockeysim.engine.storage.RosterSlotRecord;
import java.sql.Connection;
import java.time.Instant;
import java.time.LocalDate;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LeagueServiceTest {
    @TempDir Path temp;

    @Test
    void createsListsOpensAndComputesStandingsForGeneratedLeague() throws Exception {
        Path saves = temp.resolve("saves");
        Path params = Path.of(System.getProperty("paramsDir")).toAbsolutePath();
        LeagueService service = new LeagueService(saves, params);

        var created = service.create("Test_League-1", 42L);
        Files.writeString(saves.resolve("Broken.sqlite"), "not a sqlite database");

        assertEquals("Test_League-1", created.id());
        assertEquals("Test_League-1", service.open(created.id()).name());
        assertEquals(1, service.list().size());
        var standings = service.standings(created.id(), created.season());
        assertEquals(32, standings.teams().size());
        assertEquals(1, standings.teams().getFirst().rank());
        assertEquals(0, standings.teams().getFirst().gp());
        assertEquals(0, standings.teams().getFirst().l10Wins());
        var freshStats = service.seasonStats(created.id(), created.season());
        assertEquals(0, freshStats.skaters().size());
        assertEquals(0, freshStats.goalies().size());
        assertEquals(0, freshStats.teams().size());
        try (var files = Files.list(saves)) {
            assertEquals(List.of("Broken.sqlite", "Test_League-1.sqlite"),
                files.filter(path -> path.getFileName().toString().endsWith(".sqlite"))
                    .map(path -> path.getFileName().toString()).sorted().toList());
        }
    }

    @Test
    void rejectsUnsafeNameBeforeResolvingSavePath() {
        LeagueService service = new LeagueService(temp.resolve("saves"), Path.of(System.getProperty("paramsDir")));
        assertThrows(IllegalArgumentException.class, () -> service.create("../outside", 1));
        assertThrows(IllegalArgumentException.class, () -> service.open("bad/name"));
    }

    @Test
    void explicitOpenMigratesAnOlderSaveBeforeReadRequests() throws Exception {
        Path saves = temp.resolve("legacy-saves");
        Files.createDirectories(saves);
        Path oldSave = saves.resolve("Legacy.sqlite");
        try (Connection connection = Database.open(oldSave)) {
            new MigrationRunner().migrate(connection, Migrations.ALL.subList(0, 6));
            new SqliteLeagueRepository(connection).save(new LeagueRecord("Legacy", 71, 2026,
                LocalDate.of(2026, 9, 15), new ParamsVersion("test", "hash"), Instant.EPOCH));
            new SqliteCalendarStateRepository(connection).save(
                new CalendarStateRecord(LocalDate.of(2026, 9, 15), Phase.PRESEASON, 2026, 20));
        }
        LeagueService service = new LeagueService(saves, Path.of(System.getProperty("paramsDir")));

        assertEquals("Legacy", service.openForSimulation("Legacy").name());
        try (Connection connection = Database.open(oldSave)) {
            assertEquals(15, new MigrationRunner().schemaVersion(connection));
        }
    }

    @Test
    void explicitOpenReportsAnUnmigratableSaveAsIncompatible() throws Exception {
        Path saves = temp.resolve("broken-saves");
        Files.createDirectories(saves);
        try (Connection connection = Database.open(saves.resolve("Broken.sqlite"));
                var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE schema_migrations (version INTEGER PRIMARY KEY)");
            statement.execute("INSERT INTO schema_migrations (version) VALUES (6)");
        }
        LeagueService service = new LeagueService(saves, Path.of(System.getProperty("paramsDir")));

        assertThrows(SaveIncompatibleException.class, () -> service.openForSimulation("Broken"));
    }

    @Test
    void generatedLeagueProvidesScheduleRosterAndPlayerReadPages() throws Exception {
        Path saves = temp.resolve("read-pages");
        LeagueService service = new LeagueService(saves, Path.of(System.getProperty("paramsDir")));
        var league = service.create("ReadPages", 123L);

        var schedule = service.schedule(league.id(), league.season(), null, null, null);
        assertFalse(schedule.games().isEmpty());
        assertEquals("SCHEDULED", schedule.games().getFirst().status());
        assertNotNull(schedule.games().getFirst().home().name());

        long teamId = schedule.games().getFirst().home().teamId();
        var roster = service.teamRoster(league.id(), teamId, league.season());
        assertFalse(roster.players().isEmpty());
        var player = roster.players().getFirst();
        var profile = service.playerPage(league.id(), player.playerId(), league.season());
        assertEquals(player.name(), profile.player().name());
        assertFalse(profile.bio().nationality().isBlank());
        assertNotNull(profile.archetypes());
        assertNotNull(profile.seasonStats());
        assertFalse(service.schedule(league.id(), league.season(), teamId, null, null).games().isEmpty());

        var firstGame = schedule.games().getFirst();
        try (Connection connection = Database.open(saves.resolve(league.id() + ".sqlite"))) {
            new SqliteGameRepository(connection).saveGame(new GameRecord(firstGame.gameId(), firstGame.date(),
                firstGame.home().teamId(), firstGame.away().teamId(), 1, 0, false, false, 0, 0));
            try (var statement = connection.prepareStatement("""
                    INSERT INTO goal_events (game_id, sequence, period, seconds_remaining, scoring_team_id,
                        scorer_id, primary_assist_id, secondary_assist_id, strength, shot_type, shot_location,
                        overtime, empty_net, game_winning, game_tying, go_ahead)
                    VALUES (?, 1, 1, 945, ?, ?, ?, NULL, 'POWER_PLAY', 'WRIST', 'SLOT', 0, 0, 1, 0, 1)
                    """)) {
                List<RosterSlotRecord> homePlayers = new SqliteRosterSlotRepository(connection).findByTeam(firstGame.home().teamId());
                long scorer = homePlayers.get(0).playerId();
                long assist = homePlayers.get(1).playerId();
                statement.setLong(1, firstGame.gameId());
                statement.setLong(2, firstGame.home().teamId());
                statement.setLong(3, scorer);
                statement.setLong(4, assist);
                statement.executeUpdate();
                try (var star = connection.prepareStatement(
                        "INSERT INTO game_three_stars (game_id, star, player_id, goalie, score) VALUES (?, 1, ?, 0, 2.5)")) {
                    star.setLong(1, firstGame.gameId());
                    star.setLong(2, scorer);
                    star.executeUpdate();
                }
            }
        }
        var summary = service.gameSummary(league.id(), firstGame.gameId());
        assertEquals(1, summary.homeScore());
        assertEquals("1st", summary.scoring().getFirst().periodLabel());
        assertEquals("4:15", summary.scoring().getFirst().time());
        assertEquals("POWER_PLAY", summary.scoring().getFirst().strength());
        assertEquals(1, summary.scoring().getFirst().assists().size());
        assertEquals(1, summary.threeStars().getFirst().rank());
    }

    @Test
    void simulationRunsInBackgroundAndRejectsASecondOwnerForTheSameLeague() throws Exception {
        Path saves = temp.resolve("simulations");
        LeagueService service = new LeagueService(saves, Path.of(System.getProperty("paramsDir")));
        var league = service.create("SimTest", 8L);
        try (SimulationCoordinator simulations = new SimulationCoordinator(service)) {
            assertEquals("RUNNING", simulations.start(league.id(), SimulationCoordinator.Operation.DAY).state());
            assertThrows(SimulationConflictException.class,
                () -> simulations.start(league.id(), SimulationCoordinator.Operation.DAY));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
            SimulationCoordinator.Progress progress;
            do {
                progress = simulations.progress(league.id());
                if (!progress.state().equals("RUNNING")) break;
                Thread.sleep(50);
            } while (System.nanoTime() < deadline);
            assertEquals("SUCCEEDED", progress.state());
            assertEquals(1, progress.completedDays());
        }
    }

    @Test
    void seasonStatsAndPlayerStatsLoadFromAFullSeasonSave() throws Exception {
        Path saves = temp.resolve("full-season-stats");
        LeagueService service = new LeagueService(saves, Path.of(System.getProperty("paramsDir")));
        var league = service.create("FullSeasonStats", 42L);
        try (SimulationCoordinator simulations = new SimulationCoordinator(service)) {
            assertEquals("RUNNING", simulations.start(league.id(), SimulationCoordinator.Operation.REGULAR_SEASON).state());
            long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(5);
            SimulationCoordinator.Progress progress;
            do {
                progress = simulations.progress(league.id());
                if (!progress.state().equals("RUNNING")) break;
                Thread.sleep(100);
            } while (System.nanoTime() < deadline);
            assertEquals("SUCCEEDED", progress.state(), progress.message());
        }

        var seasonStats = service.seasonStats(league.id(), league.season());
        assertFalse(seasonStats.skaters().isEmpty());
        assertFalse(seasonStats.goalies().isEmpty());
        assertEquals(32, seasonStats.teams().size());
        var playerStats = service.playerPage(league.id(), seasonStats.skaters().getFirst().playerId(), league.season());
        assertFalse(playerStats.seasonStats().isEmpty());
    }

}
