package com.hockeysim.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// Final-review Finding 1 follow-up (see docs/PROGRESS.md "Known issues" / decisions
// log 2026-12-18): proves --seed reproducibility holds across two REAL, separate
// JVM processes, not just two in-process builds sharing one ImmutableCollections
// salt. Launches `create league` twice as actual `java` subprocesses (each gets
// its own Map.copyOf/Map.of SALT32L) with the same seed and asserts every table's
// contents are identical, excluding `league.created_at` (intentionally wall-clock,
// see League.create's Clock parameter).
class CreateLeagueCrossProcessDeterminismTest {

    @Test
    @Tag("slow")
    void thirdIndependentSeedCompletesFullSeasonWithoutRosterShortfall(@TempDir Path tempDir) throws Exception {
        Path save = tempDir.resolve("third-seed.sqlite");
        runCreateLeague(save, 20260505L);
        runSeason(save, false);
        Class.forName("org.sqlite.JDBC");
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + save.toAbsolutePath())) {
            assertEquals(1_344, scalar(connection,
                "SELECT COUNT(*) FROM games g JOIN schedule_games s ON s.id=g.id WHERE s.phase='REGULAR_SEASON'"));
            assertEquals(0, scalar(connection, "SELECT COUNT(*) FROM emergency_signings e WHERE NOT EXISTS "
                + "(SELECT 1 FROM emergency_signing_returns r WHERE r.player_id=e.player_id "
                + "AND r.season=e.season AND r.signed_date=e.signed_date) AND e.player_id NOT IN "
                + "(SELECT player_id FROM roster_slots WHERE team_id=e.team_id)"));
        }
    }

    @Test
    @Tag("slow")
    void goalieHistoryRebuildsAfterMidseasonSaveAndResumeAcrossProcesses(@TempDir Path tempDir) throws Exception {
        Path uninterrupted = tempDir.resolve("uninterrupted.sqlite");
        Path resumed = tempDir.resolve("resumed.sqlite");
        long seed = 20261223L;
        runCreateLeague(uninterrupted, seed);
        runCreateLeague(resumed, seed);
        runSeason(uninterrupted, false);
        runSeasonUntil(resumed, "2027-01-15");

        Class.forName("org.sqlite.JDBC");
        try (Connection partial = DriverManager.getConnection("jdbc:sqlite:" + resumed.toAbsolutePath())) {
            long count = scalar(partial, "SELECT COUNT(*) FROM games");
            assertTrue(count > 0 && count < 1_344, "midseason checkpoint should contain a partial season");
        }
        runSeason(resumed, false);

        Map<Long, String[]> uninterruptedInputs = inputDigests(uninterrupted.resolveSibling("uninterrupted.sqlite.season.log"));
        Map<Long, String[]> resumedInputs = new TreeMap<>(inputDigests(resumed.resolveSibling("resumed.sqlite.partial.log")));
        resumedInputs.putAll(inputDigests(resumed.resolveSibling("resumed.sqlite.season.log")));
        String inputDifference = firstInputDifference(uninterruptedInputs, resumedInputs);
        assertEquals("", inputDifference, inputDifference);

        try (Connection expected = DriverManager.getConnection("jdbc:sqlite:" + uninterrupted.toAbsolutePath());
             Connection actual = DriverManager.getConnection("jdbc:sqlite:" + resumed.toAbsolutePath())) {
            List<String> tables = tableNames(expected);
            assertEquals(tables, tableNames(actual));
            for (String table : tables) {
                String expectedDigest = dumpTable(expected, table), actualDigest = dumpTable(actual, table);
                if (!expectedDigest.equals(actualDigest)) {
                    assertEquals(dumpRows(expected, table), dumpRows(actual, table),
                        "resumed season differs in table '" + table + "'");
                }
            }
        }
    }

    @Test
    @Tag("slow")
    void sequentialAndParallelFullSeasonsMatchAcrossSeparateJvmProcesses(@TempDir Path tempDir) throws Exception {
        Path parallelSave = tempDir.resolve("parallel.sqlite");
        Path sequentialSave = tempDir.resolve("sequential.sqlite");
        runCreateLeague(parallelSave, 20260102L);
        runCreateLeague(sequentialSave, 20260102L);
        runSeason(parallelSave, false);
        runSeason(sequentialSave, true);

        Class.forName("org.sqlite.JDBC");
        try (Connection parallel = DriverManager.getConnection("jdbc:sqlite:" + parallelSave.toAbsolutePath());
             Connection sequential = DriverManager.getConnection("jdbc:sqlite:" + sequentialSave.toAbsolutePath())) {
            List<String> tables = tableNames(parallel);
            assertEquals(tables, tableNames(sequential));
            for (String table : tables) {
                assertEquals(dumpTable(parallel, table), dumpTable(sequential, table),
                    "sequential and parallel season differ in table '" + table + "'");
            }
            assertEquals(1_344, scalar(parallel, "SELECT COUNT(*) FROM schedule_games WHERE phase='REGULAR_SEASON'"));
            assertEquals(1_344, scalar(parallel, "SELECT COUNT(*) FROM games g JOIN schedule_games s ON s.id=g.id WHERE s.phase='REGULAR_SEASON'"));
            assertTrue(scalar(parallel, "SELECT COUNT(*) FROM playoff_series WHERE status='COMPLETE'") > 0);
        }
    }

    @Test
    @Tag("slow")
    void seed20260102Team11CanPlayOnMayEighth(@TempDir Path tempDir) throws Exception {
        // This seed used to abort before the 2027-05-08 games while dressing team 11.
        Path save = tempDir.resolve("seed-20260102.sqlite");
        runCreateLeague(save, 20260102L);
        runSeason(save, false);

        Class.forName("org.sqlite.JDBC");
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + save.toAbsolutePath())) {
            assertEquals(1_344, scalar(connection, "SELECT COUNT(*) FROM games g JOIN schedule_games s ON s.id=g.id "
                + "WHERE s.season=2026 AND s.phase='REGULAR_SEASON'"));
            assertEquals(84, scalar(connection, "SELECT COUNT(*) FROM schedule_games WHERE season=2026 "
                + "AND phase='REGULAR_SEASON' AND (home_team_id=11 OR away_team_id=11)"));
        }
    }

    @Test
    void sameSeedProducesIdenticalLeaguesAcrossSeparateJvmProcesses(@TempDir Path tempDir) throws Exception {
        Path outA = tempDir.resolve("a.sqlite");
        Path outB = tempDir.resolve("b.sqlite");

        runCreateLeague(outA, 20260101L);
        runCreateLeague(outB, 20260101L);

        assertTrue(outA.toFile().isFile());
        assertTrue(outB.toFile().isFile());

        Class.forName("org.sqlite.JDBC");
        try (Connection a = DriverManager.getConnection("jdbc:sqlite:" + outA.toAbsolutePath());
             Connection b = DriverManager.getConnection("jdbc:sqlite:" + outB.toAbsolutePath())) {
            List<String> tablesA = tableNames(a);
            List<String> tablesB = tableNames(b);
            assertEquals(tablesA, tablesB, "the two saves have different table sets");
            assertFalse(tablesA.isEmpty());
            String shortActiveRosterCount = "SELECT COUNT(*) FROM (SELECT team_id FROM roster_slots "
                + "WHERE roster_status='ACTIVE' GROUP BY team_id HAVING COUNT(*) < 23)";
            assertEquals(0, scalar(a, shortActiveRosterCount), "league creation left a team below 23 active players");
            assertEquals(0, scalar(b, shortActiveRosterCount), "deterministic league creation left a team below 23 active players");

            for (String table : tablesA) {
                assertEquals(
                    dumpTable(a, table), dumpTable(b, table),
                    "table '" + table + "' differs between the two separate-process builds");
            }
        }
    }

    private void runCreateLeague(Path out, long seed) throws Exception {
        String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classpath = System.getProperty("testClasspath");
        Path repoRoot = Path.of(System.getProperty("repoRoot"));

        Process process = new ProcessBuilder(
                javaBin, "-cp", classpath, "com.hockeysim.cli.Main",
                "create", "league", "--seed", String.valueOf(seed), "--out", out.toAbsolutePath().toString())
            .directory(repoRoot.toFile())
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .start();

        boolean finished = process.waitFor(120, java.util.concurrent.TimeUnit.SECONDS);
        assertTrue(finished, "create league subprocess did not finish in time");
        assertEquals(0, process.exitValue(), "create league subprocess exited non-zero");
    }

    private void runSeason(Path save, boolean sequential) throws Exception {
        String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classpath = System.getProperty("testClasspath");
        Path repoRoot = Path.of(System.getProperty("repoRoot"));
        List<String> command = new ArrayList<>(List.of(javaBin, "-Dhockeysim.input.digest=true", "-cp", classpath, "com.hockeysim.cli.Main",
            "simulate", "season", save.toAbsolutePath().toString(), "--report-only"));
        if (sequential) command.add("--sequential");
        Path log = save.resolveSibling(save.getFileName() + ".season.log");
        Process process = new ProcessBuilder(command).directory(repoRoot.toFile())
            .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        boolean finished = process.waitFor(300, java.util.concurrent.TimeUnit.SECONDS);
        assertTrue(finished, "season subprocess did not finish in time");
        String output = java.nio.file.Files.readString(log, java.nio.charset.StandardCharsets.ISO_8859_1);
        assertEquals(0, process.exitValue(), "season subprocess exited non-zero:\n" + output);
    }

    private void runSeasonUntil(Path save, String date) throws Exception {
        String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classpath = System.getProperty("testClasspath");
        Path repoRoot = Path.of(System.getProperty("repoRoot"));
        Path log = save.resolveSibling(save.getFileName() + ".partial.log");
        Process process = new ProcessBuilder(javaBin, "-Dhockeysim.input.digest=true", "-cp", classpath, "com.hockeysim.cli.Main",
            "simulate", "season", save.toAbsolutePath().toString(), "--report-only", "--until-date", date)
            .directory(repoRoot.toFile()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        boolean finished = process.waitFor(120, java.util.concurrent.TimeUnit.SECONDS);
        assertTrue(finished, "partial season subprocess did not finish in time");
        String output = java.nio.file.Files.readString(log, java.nio.charset.StandardCharsets.ISO_8859_1);
        assertEquals(0, process.exitValue(), "partial season subprocess exited non-zero:\n" + output);
    }

    private long scalar(Connection connection, String sql) throws Exception {
        try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getLong(1);
        }
    }

    private Map<Long, String[]> inputDigests(Path log) throws Exception {
        Map<Long, String[]> digests = new TreeMap<>();
        for (String line : java.nio.file.Files.readAllLines(log, java.nio.charset.StandardCharsets.ISO_8859_1)) {
            if (!line.startsWith("GAME_INPUT_DIGEST|")) continue;
            String[] fields = line.split("\\|");
            digests.put(Long.parseLong(fields[1]), fields);
        }
        return digests;
    }

    private String firstInputDifference(Map<Long, String[]> expected, Map<Long, String[]> actual) {
        List<Long> gameIds = new ArrayList<>();
        gameIds.addAll(expected.keySet());
        actual.keySet().stream().filter(id -> !expected.containsKey(id)).forEach(gameIds::add);
        gameIds.sort(Comparator.comparing((Long id) -> {
            String[] row = expected.getOrDefault(id, actual.get(id)); return row[2];
        }).thenComparingLong(Long::longValue));
        for (long id : gameIds) {
            String[] left = expected.get(id), right = actual.get(id);
            if (left == null || right == null) return "first input difference game=" + id + " missing from "
                + (left == null ? "uninterrupted" : "resumed");
            if (left[3].equals(right[3])) continue;
            int count = Math.min(left.length, right.length);
            for (int i = 4; i < count; i++) if (!left[i].equals(right[i])) {
                String field = left[i].substring(0, left[i].indexOf('='));
                return "first input difference game=" + id + " date=" + left[2] + " field=" + field
                    + " uninterrupted=" + left[i] + " resumed=" + right[i];
            }
            return "first input difference game=" + id + " date=" + left[2] + " field=field-count";
        }
        return "";
    }

    private List<String> tableNames(Connection connection) throws Exception {
        List<String> names = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(
                 "SELECT name FROM sqlite_master WHERE type='table' ORDER BY name")) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        return names;
    }

    // Dumps a table's full contents, row order by rowid, as a stable string --
    // excluding `created_at` (the one intentionally wall-clock column, only
    // present on `league`). SHA-256 over this string is what two builds must match.
    private String dumpTable(Connection connection, String table) throws Exception {
        return sha256Hex(dumpRows(connection, table));
    }

    private String dumpRows(Connection connection, String table) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT * FROM \"" + table + "\" ORDER BY rowid")) {
            ResultSetMetaData meta = rs.getMetaData();
            int columnCount = meta.getColumnCount();
            List<Integer> includedColumns = new ArrayList<>();
            for (int i = 1; i <= columnCount; i++) {
                if (!"created_at".equalsIgnoreCase(meta.getColumnName(i))) {
                    includedColumns.add(i);
                }
            }
            while (rs.next()) {
                for (int col : includedColumns) {
                    sb.append(rs.getString(col)).append(' ');
                }
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    private String sha256Hex(String input) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte b : digest) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }
}
