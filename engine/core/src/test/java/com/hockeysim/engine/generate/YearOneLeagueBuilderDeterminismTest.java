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

    // Cross-process-equivalent determinism check (final-review Finding 1).
    //
    // The test above builds both leagues from the SAME in-memory Params object,
    // so it never exercises the real bug: Map.copyOf/Map.of/Map.ofEntries (the
    // ImmutableCollections family) randomize their iteration order via a salt
    // read ONCE from System.nanoTime() at JVM class-init time. Two separate CLI
    // invocations -- two separate JVMs -- each get their own salt, so a map built
    // from the identical TOML/JSON source can iterate in a different order in
    // each process. Several generators walk such maps in an RNG-driven
    // cumulative-probability loop (weightedNationality, ArchetypeBlendSampler,
    // YearOneLeagueBuilder.weightedTier, TraitsSampler's per-trait nextGaussian
    // sequence, RatingsGenerator's per-rating noise draw) -- same RNG draws, but
    // a different map iteration order picks a different outcome, so the same
    // --seed produces a different league in a different process.
    //
    // This test approximates a second process by calling ParamsLoader.load(...)
    // TWICE, independently, producing two Params trees built from two freshly
    // parsed TOML/JSON documents and freshly constructed Map instances. This is
    // NOT a perfect substitute for a real second JVM: Map.copyOf's SALT32L is
    // static per-classloader, so two loads in the SAME process still share the
    // SAME (unchanged-until-fixed) salt, and would NOT have caught this bug on
    // their own before the fix. What this test DOES prove is the actual
    // invariant the fix relies on: two independently-parsed-and-wrapped
    // LinkedHashMap instances, built from the same source order, iterate in
    // IDENTICAL order regardless of object identity or any JVM-level salt --
    // which is the property a real second process needs to see the same
    // outcome. The genuinely cross-process proof is the separate `create
    // league` CLI smoke test (two real OS processes) run alongside this suite;
    // see the final-review-fix-report for that result.
    @Test
    void sameSeedProducesByteIdenticalLeaguesAcrossIndependentlyLoadedParams(@TempDir Path tempDir) throws Exception {
        Params paramsA = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        Params paramsB = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));

        Path fileA = tempDir.resolve("independent-a.sqlite");
        Path fileB = tempDir.resolve("independent-b.sqlite");
        buildOne(fileA, paramsA);
        buildOne(fileB, paramsB);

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
