package com.hockeysim.engine.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.generate.DraftInfoGenerator;
import com.hockeysim.engine.model.Archetype;
import com.hockeysim.engine.model.ArchetypeBlend;
import com.hockeysim.engine.model.Ceilings;
import com.hockeysim.engine.model.GeneratedPlayer;
import com.hockeysim.engine.model.GoalieRatings;
import com.hockeysim.engine.model.GoalieTendencies;
import com.hockeysim.engine.model.Handedness;
import com.hockeysim.engine.model.PlayerIdentity;
import com.hockeysim.engine.model.Position;
import com.hockeysim.engine.model.SkaterRatings;
import com.hockeysim.engine.model.SkaterTendencies;
import com.hockeysim.engine.model.Traits;
import com.hockeysim.engine.params.CompositeWeightsParams;
import com.hockeysim.engine.params.OvrWeightsParams;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.tomlj.Toml;

class SqlitePlayerRepositoryTest {

    private CompositeWeightsParams compositeWeights() throws Exception {
        return CompositeWeightsParams.fromToml(
            Toml.parse(Path.of(System.getProperty("paramsDir"), "authored/composite_weights.toml")));
    }

    private OvrWeightsParams ovrWeights() throws Exception {
        return OvrWeightsParams.fromToml(
            Toml.parse(Path.of(System.getProperty("paramsDir"), "authored/ovr_weights.toml")));
    }

    private GeneratedPlayer skater() {
        PlayerIdentity identity = new PlayerIdentity(
            "Erik", "Nilsson", "SWE", LocalDate.of(2000, 3, 4), "Stockholm", "Stockholm County",
            185, 88, Handedness.LEFT, Position.C, Position.LW, 0.3, 97);
        SkaterRatings ratings = new SkaterRatings(
            70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70);
        ArchetypeBlend blend = new ArchetypeBlend(Archetype.DYNAMIC_PLAYMAKER, 0.7, Archetype.SNIPER, 0.3);
        Traits traits = new Traits(60, 60, 20, 60, 60, 60, 60, 60, 60, 60);
        SkaterTendencies tendencies = new SkaterTendencies(0.5, 0.5, 0.5);
        Ceilings ceilings = new Ceilings(70, 70, 70, 70, 70, 70, 70, 70, null, 80);
        DraftInfoGenerator.DraftInfo draftInfo = new DraftInfoGenerator.DraftInfo(false, 2018, 1, 5);
        return new GeneratedPlayer(identity, ratings, blend, traits, tendencies, null, ceilings, draftInfo, 72);
    }

    private GeneratedPlayer goalie() {
        PlayerIdentity identity = new PlayerIdentity(
            "Lars", "Berg", "SWE", LocalDate.of(1998, 1, 1), "Malmo", "Skane County",
            191, 90, Handedness.LEFT, Position.G, null, 0.0, 30);
        GoalieRatings ratings = new GoalieRatings(70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70, 70);
        ArchetypeBlend blend = new ArchetypeBlend(Archetype.POSITIONAL, 1.0, null, 0.0);
        Traits traits = new Traits(60, 60, 20, 60, 60, 60, 60, 60, 60, 60);
        GoalieTendencies tendencies = new GoalieTendencies(0.5, 0.5);
        Ceilings ceilings = new Ceilings(70, 70, 70, 70, 70, 70, 70, 70, null, 75);
        DraftInfoGenerator.DraftInfo draftInfo = new DraftInfoGenerator.DraftInfo(true, null, null, null);
        return new GeneratedPlayer(identity, ratings, blend, traits, null, tendencies, ceilings, draftInfo, 71);
    }

    @Test
    void savingASkaterRoundTripsIntoAllTables(@TempDir Path tempDir) throws Exception {
        Path dbFile = tempDir.resolve("players.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            PlayerRepository repository = new SqlitePlayerRepository(connection);

            long playerId = repository.save(skater(), 2026, compositeWeights(), ovrWeights());
            assertTrue(playerId > 0);

            try (Statement statement = connection.createStatement()) {
                assertRowCount(statement, "SELECT * FROM players WHERE id = " + playerId, 1);
                assertRowCount(statement, "SELECT * FROM skater_ratings WHERE player_id = " + playerId, 1);
                assertRowCount(statement, "SELECT * FROM goalie_ratings WHERE player_id = " + playerId, 0);
                assertRowCount(statement, "SELECT * FROM player_archetypes WHERE player_id = " + playerId, 1);
                assertRowCount(statement, "SELECT * FROM player_traits WHERE player_id = " + playerId, 1);
                assertRowCount(statement, "SELECT * FROM skater_tendencies WHERE player_id = " + playerId, 1);
                assertRowCount(statement, "SELECT * FROM goalie_tendencies WHERE player_id = " + playerId, 0);
                assertRowCount(statement, "SELECT * FROM player_ceilings WHERE player_id = " + playerId, 1);
                assertRowCount(statement, "SELECT * FROM player_projections WHERE player_id = " + playerId, 1);

                try (var resultSet = statement.executeQuery(
                        "SELECT first_name, last_name FROM players WHERE id = " + playerId)) {
                    resultSet.next();
                    assertEquals("Erik", resultSet.getString("first_name"));
                    assertEquals("Nilsson", resultSet.getString("last_name"));
                }
            }
        }
    }

    @Test
    void savingAGoalieRoundTripsIntoGoalieTables(@TempDir Path tempDir) throws Exception {
        Path dbFile = tempDir.resolve("goalies.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            PlayerRepository repository = new SqlitePlayerRepository(connection);

            long playerId = repository.save(goalie(), 2026, compositeWeights(), ovrWeights());

            try (Statement statement = connection.createStatement()) {
                assertRowCount(statement, "SELECT * FROM goalie_ratings WHERE player_id = " + playerId, 1);
                assertRowCount(statement, "SELECT * FROM skater_ratings WHERE player_id = " + playerId, 0);
                assertRowCount(statement, "SELECT * FROM goalie_tendencies WHERE player_id = " + playerId, 1);
                assertRowCount(statement, "SELECT * FROM skater_tendencies WHERE player_id = " + playerId, 0);
            }
        }
    }

    @Test
    void playersTableIsEmptyOnAFreshDatabase(@TempDir Path tempDir) throws SQLException {
        Path dbFile = tempDir.resolve("empty.sqlite");

        try (Connection connection = Database.open(dbFile)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);

            try (Statement statement = connection.createStatement()) {
                assertRowCount(statement, "SELECT * FROM players", 0);
            }
        }
    }

    private void assertRowCount(Statement statement, String sql, int expected) throws SQLException {
        try (var resultSet = statement.executeQuery(sql)) {
            int count = 0;
            while (resultSet.next()) {
                count++;
            }
            assertEquals(expected, count, "unexpected row count for: " + sql);
        }
    }
}
