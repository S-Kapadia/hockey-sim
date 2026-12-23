package com.hockeysim.cli;

import com.hockeysim.engine.League;
import com.hockeysim.engine.model.LeagueConfig;
import com.hockeysim.engine.calendar.Phase;
import com.hockeysim.engine.ops.SeasonScheduleGenerator;
import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.storage.Database;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Year;

public final class CreateLeagueCommand {
    private CreateLeagueCommand() {}

    public static void run(String[] args) {
        Long seed = null;
        Path out = null;
        Path paramsDir = Path.of("params");
        int startYear = Year.now().getValue();
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--seed" -> seed = Long.parseLong(args[++i]);
                case "--out" -> out = Path.of(args[++i]);
                case "--params" -> paramsDir = Path.of(args[++i]);
                case "--start-year" -> startYear = Integer.parseInt(args[++i]);
                default -> {
                    System.err.println("Unknown argument: " + args[i]);
                    System.exit(1);
                    return;
                }
            }
        }
        if (seed == null || out == null) {
            System.err.println("Usage: create league --seed N --out file.sqlite [--start-year YYYY]");
            System.exit(1);
            return;
        }
        if (Files.exists(out)) {
            System.err.println("Refusing to overwrite an existing save: " + out.toAbsolutePath());
            System.exit(1);
            return;
        }

        try {
            Params params = ParamsLoader.load(paramsDir);
            LocalDate regularSeasonStart = SeasonScheduleGenerator.seasonStart(startYear, params.seasonSchedule());
            LeagueConfig config = new LeagueConfig("New League", seed, startYear,
                regularSeasonStart.minusDays(Phase.PRESEASON.durationDays()));

            try (Connection connection = Database.open(out)) {
                League league = League.create(config, params.version(), connection, Clock.systemUTC());
                var summary = com.hockeysim.engine.generate.YearOneLeagueBuilder.build(
                    connection, params, startYear, league.rngStreams());
                System.out.println("Built Year 1 league: " + summary.teamCount() + " teams, "
                    + summary.rosteredPlayerCount() + " rostered players, " + summary.prospectCount()
                    + " prospects, " + summary.faPoolCount() + " free agents, " + summary.rivalryCount()
                    + " rivalries.");
            }

            System.out.println("Created league at " + out.toAbsolutePath());
        } catch (Exception e) {
            // Database.open(out) creates the file on disk as soon as the JDBC
            // connection is established, before any table exists -- if
            // anything after that throws, don't leave that stray file behind
            // looking like a (broken) save. Safe unconditionally: the
            // existence check above already guarantees this path didn't
            // exist before this invocation.
            deleteQuietly(out);
            System.err.println("Failed to create league: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException cleanupFailure) {
            System.err.println(
                "Warning: could not remove the partial save at " + file.toAbsolutePath()
                    + " -- delete it manually before retrying (" + cleanupFailure.getMessage() + ")");
        }
    }
}
