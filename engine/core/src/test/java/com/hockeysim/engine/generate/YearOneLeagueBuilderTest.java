package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertEquals;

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

class YearOneLeagueBuilderTest {

    @Test
    void buildsThirtyTwoTeamsAndTheRightTopLevelCounts(@TempDir Path tempDir) throws Exception {
        Params params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        RngStreams rngStreams = new RngStreams(99L);

        try (Connection connection = Database.open(tempDir.resolve("league.sqlite"))) {
            new MigrationRunner().migrate(connection, Migrations.ALL);

            var summary = YearOneLeagueBuilder.build(connection, params, 2026, rngStreams);

            assertEquals(32, summary.teamCount());
            assertEquals(params.faPool().skaterCount() + params.faPool().goalieCount(), summary.faPoolCount());
            // params/authored/rivalries.toml has 32 [[rivalry]] entries, not 28 --
            // verified directly against the authored source file.
            assertEquals(32, summary.rivalryCount());
            try (Statement statement = connection.createStatement();
                    ResultSet rs = statement.executeQuery("""
                        SELECT COUNT(*)
                        FROM players p
                        LEFT JOIN prospect_pool pp ON pp.player_id = p.id
                        LEFT JOIN roster_slots roster ON roster.player_id = p.id
                        LEFT JOIN skater_ratings sr ON sr.player_id = p.id AND sr.season = 2026
                        LEFT JOIN goalie_ratings gr ON gr.player_id = p.id AND gr.season = 2026
                        WHERE pp.player_id IS NULL AND roster.player_id IS NULL
                          AND p.birth_date <= '2003-10-01'
                          AND ((p.primary_position = 'G' AND gr.ovr < 45)
                            OR (p.primary_position <> 'G' AND sr.ovr < 40))
                        """)) {
                rs.next();
                assertEquals(0, rs.getInt(1), "age-23+ free agents must meet the OVR floor");
            }
        }
    }
}
