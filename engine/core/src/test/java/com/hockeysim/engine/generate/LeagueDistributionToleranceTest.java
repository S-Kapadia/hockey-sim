package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.MigrationRunner;
import com.hockeysim.engine.storage.Migrations;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LeagueDistributionToleranceTest {

    @Test
    void leagueWideNationalityHandednessAndHeightMatchTheFittedFileWithinTolerance(@TempDir Path tempDir)
            throws Exception {
        Params params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        Path file = tempDir.resolve("league.sqlite");

        try (Connection connection = Database.open(file)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            YearOneLeagueBuilder.build(connection, params, 2026, new RngStreams(211L));

            int total = count(connection, "SELECT COUNT(*) FROM players");

            // Nationality: CAN and USA are the two largest shares in
            // demographics.json (0.41 and 0.29) -- +-5pp over several
            // thousand draws is a generous but meaningful tolerance.
            double canShare = count(connection, "SELECT COUNT(*) FROM players WHERE nationality = 'CAN'")
                / (double) total;
            double usaShare = count(connection, "SELECT COUNT(*) FROM players WHERE nationality = 'USA'")
                / (double) total;
            assertTrue(Math.abs(canShare - params.demographics().nationalityShare().get("CAN")) < 0.05);
            assertTrue(Math.abs(usaShare - params.demographics().nationalityShare().get("USA")) < 0.05);

            // Handedness: centers' shoots-left share (demographics.json: ~0.64).
            double centerShootsLeftShare = count(connection,
                "SELECT COUNT(*) FROM players WHERE primary_position = 'C' AND handedness = 'LEFT'")
                / (double) count(connection, "SELECT COUNT(*) FROM players WHERE primary_position = 'C'");
            assertTrue(Math.abs(centerShootsLeftShare
                - params.demographics().shootsLeftShareByPosition().get("C")) < 0.07);

            // Height: D mean height (demographics.json: ~187.6cm).
            double meanDHeight;
            try (Statement s = connection.createStatement();
                    ResultSet rs = s.executeQuery(
                        "SELECT AVG(height_cm) AS mean_height FROM players WHERE primary_position = 'D'")) {
                rs.next();
                meanDHeight = rs.getDouble("mean_height");
            }
            assertTrue(Math.abs(meanDHeight - params.demographics().heightCmByPosition().get("D")) < 2.0);
        }
    }

    private int count(Connection connection, String sql) throws Exception {
        try (Statement s = connection.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
