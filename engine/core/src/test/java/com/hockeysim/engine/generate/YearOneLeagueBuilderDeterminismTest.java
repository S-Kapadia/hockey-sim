package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.MigrationRunner;
import com.hockeysim.engine.storage.Migrations;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class YearOneLeagueBuilderDeterminismTest {

    @Test
    void sameSeedProducesByteIdenticalLeagues(@TempDir Path tempDir) throws Exception {
        Params params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));

        Path fileA = tempDir.resolve("a.sqlite");
        Path fileB = tempDir.resolve("b.sqlite");
        buildOne(fileA, params);
        buildOne(fileB, params);

        assertArrayEquals(sha256(Files.readAllBytes(fileA)), sha256(Files.readAllBytes(fileB)));
    }

    private void buildOne(Path file, Params params) throws Exception {
        try (Connection connection = Database.open(file)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            YearOneLeagueBuilder.build(connection, params, 2026, new RngStreams(123L));
        }
    }

    private byte[] sha256(byte[] input) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(input);
    }
}
