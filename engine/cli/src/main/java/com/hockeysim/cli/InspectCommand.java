package com.hockeysim.cli;

import com.hockeysim.engine.storage.CalendarStateRepository;
import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.LeagueRecord;
import com.hockeysim.engine.storage.LeagueRepository;
import com.hockeysim.engine.storage.SqliteCalendarStateRepository;
import com.hockeysim.engine.storage.SqliteLeagueRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.Optional;

public final class InspectCommand {
    private InspectCommand() {}

    public static void run(String[] args) {
        if (args.length < 1) {
            System.err.println("Usage: inspect file.sqlite");
            System.exit(1);
            return;
        }
        Path file = Path.of(args[0]);
        if (!Files.exists(file)) {
            System.err.println("No such file: " + file.toAbsolutePath());
            System.exit(1);
            return;
        }
        try (Connection connection = Database.open(file)) {
            LeagueRepository leagueRepository = new SqliteLeagueRepository(connection);
            CalendarStateRepository calendarStateRepository = new SqliteCalendarStateRepository(connection);

            Optional<LeagueRecord> league = leagueRepository.find();
            if (league.isEmpty()) {
                System.err.println("No league found in " + file);
                System.exit(1);
                return;
            }

            LeagueRecord record = league.get();
            System.out.println("League: " + record.name());
            System.out.println("Seed: " + record.seed());
            System.out.println("Start season: " + record.startSeason());
            System.out.println("Start date: " + record.startDate());
            System.out.println("Params version: " + record.paramsVersion().version());
            System.out.println("Params hash: " + record.paramsVersion().sha256Hash());
            System.out.println("Created at: " + record.createdAt());

            calendarStateRepository.find().ifPresent(state -> {
                System.out.println("Current date: " + state.currentDate());
                System.out.println("Phase: " + state.phase());
                System.out.println("Season year: " + state.seasonYear());
            });
        } catch (Exception e) {
            System.err.println("Failed to inspect league: " + e.getMessage());
            System.exit(1);
        }
    }
}
