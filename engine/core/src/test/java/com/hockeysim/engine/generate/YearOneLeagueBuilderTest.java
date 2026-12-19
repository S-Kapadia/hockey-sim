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
        }
    }
}
