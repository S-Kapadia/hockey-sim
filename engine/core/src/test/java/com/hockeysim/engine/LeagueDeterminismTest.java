package com.hockeysim.engine;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import com.hockeysim.engine.calendar.AdvanceTarget;
import com.hockeysim.engine.model.LeagueConfig;
import com.hockeysim.engine.params.ParamsVersion;
import com.hockeysim.engine.storage.Database;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LeagueDeterminismTest {

    /**
     * Proves that identical inputs (seed, params, clock, advance calls) produce byte-identical SQLite output.
     * This test does NOT yet exercise RNG consumption — in E0, nothing in League.advance draws from an RngStream
     * (the calendar only walks dates/phases). True seed-determinism for stochastic outcomes will be proven
     * in E1+ once a subsystem actually consumes from RngStreams and has a test for it.
     */
    @Test
    void sameSeedAndParamsProduceByteIdenticalSaves(@TempDir Path tempDir) throws Exception {
        LeagueConfig config = new LeagueConfig("Test League", 42L, 2026, LocalDate.of(2026, 10, 1));
        ParamsVersion paramsVersion = new ParamsVersion("0.1.0", "deadbeef");
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-16T00:00:00Z"), ZoneOffset.UTC);

        Path fileA = tempDir.resolve("a.sqlite");
        Path fileB = tempDir.resolve("b.sqlite");

        createAndAdvance(config, paramsVersion, fileA, fixedClock);
        createAndAdvance(config, paramsVersion, fileB, fixedClock);

        assertArrayEquals(sha256(Files.readAllBytes(fileA)), sha256(Files.readAllBytes(fileB)));
    }

    private void createAndAdvance(LeagueConfig config, ParamsVersion paramsVersion, Path file, Clock clock)
            throws SQLException {
        try (Connection connection = Database.open(file)) {
            League league = League.create(config, paramsVersion, connection, clock);
            league.advance(new AdvanceTarget.Days(10));
        }
    }

    private byte[] sha256(byte[] input) throws NoSuchAlgorithmException {
        return MessageDigest.getInstance("SHA-256").digest(input);
    }
}
