package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.params.ProspectPoolsParams;
import com.hockeysim.engine.params.RosterTemplatesParams;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.MigrationRunner;
import com.hockeysim.engine.storage.Migrations;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NoRealIdentityLeakTest {

    // Deterministic seed -- a collision here (a generated full name exactly
    // matching a real template/pool name by coincidence) is theoretically
    // possible since both draw first/last names from the same demographic
    // frequency tables, but for THIS fixed seed the result never changes.
    // Task C5 follow-up fix: NameSampler.sampleExcluding now rejects and
    // resamples any full name that matches a real template/pool name, so
    // this is a real zero-collision guarantee, not a statistical tolerance.
    private static final long SEED = 2026_12_17L;

    @Test
    void noGeneratedPlayerSharesARealTemplateOrPoolFullName(@TempDir Path tempDir) throws Exception {
        Params params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));

        Set<String> realFullNames = new HashSet<>();
        realFullNames.addAll(params.realPlayerNames().fullNamesLowercase());
        for (var slots : params.rosterTemplates().teams().values()) {
            for (RosterTemplatesParams.RosterSlot slot : slots) {
                realFullNames.add(slot.name().toLowerCase());
            }
        }
        for (var slots : params.prospectPools().teams().values()) {
            for (ProspectPoolsParams.ProspectSlot slot : slots) {
                realFullNames.add((slot.firstName() + " " + slot.lastName()).toLowerCase());
            }
        }

        Path file = tempDir.resolve("league.sqlite");
        Set<String> generatedFullNames = new HashSet<>();
        try (Connection connection = Database.open(file)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            YearOneLeagueBuilder.build(connection, params, 2026, new RngStreams(SEED));

            try (Statement s = connection.createStatement();
                    ResultSet rs = s.executeQuery("SELECT first_name, last_name FROM players")) {
                while (rs.next()) {
                    String fullName = com.hockeysim.engine.params.RealPlayerNamesParams.normalize(
                        rs.getString("first_name") + " " + rs.getString("last_name"));
                    assertTrue(generatedFullNames.add(fullName),
                        "generated full name '" + fullName + "' is duplicated in the league");
                    assertTrue(!realFullNames.contains(fullName),
                        "generated player name '" + fullName + "' collides with a Reality DB or template/pool name");
                }
            }
        }
    }

    @Test
    void playersTableHasNoColumnThatCouldHoldARealExternalId() throws Exception {
        // A schema-shape check, not a data check: fail fast if a future
        // migration adds a real_player_id-shaped column back onto `players`.
        Params params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        Path file = java.nio.file.Files.createTempFile("schema-check", ".sqlite");
        try (Connection connection = Database.open(file)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            try (Statement s = connection.createStatement();
                    ResultSet rs = s.executeQuery("PRAGMA table_info(players)")) {
                while (rs.next()) {
                    String columnName = rs.getString("name");
                    assertTrue(!columnName.toLowerCase().contains("real_") && !columnName.equalsIgnoreCase("player_id"),
                        "players table has a suspicious real-identity column: " + columnName);
                }
            }
        } finally {
            java.nio.file.Files.deleteIfExists(file);
        }
    }
}
