package com.hockeysim.cli;

import java.util.Arrays;
import java.nio.file.Path;

public final class Main {
    public static void main(String[] args) {
        if (args.length >= 2 && args[0].equals("create") && args[1].equals("league")) {
            CreateLeagueCommand.run(Arrays.copyOfRange(args, 2, args.length));
        } else if (args.length >= 3 && args[0].equals("simulate") && args[1].equals("season")) {
            Path save = Path.of(args[2]);
            Path params = Path.of("params");
            boolean reportOnly = false;
            boolean forceSequential = false;
            java.time.LocalDate untilDate = null;
            for (int i = 3; i < args.length; i++) {
                if (args[i].equals("--params") && i + 1 < args.length) params = Path.of(args[++i]);
                else if (args[i].equals("--report-only")) reportOnly = true;
                else if (args[i].equals("--sequential")) forceSequential = true;
                else if (args[i].equals("--until-date") && i + 1 < args.length) untilDate = java.time.LocalDate.parse(args[++i]);
                else throw new IllegalArgumentException("unknown simulate season argument: " + args[i]);
            }
            SimulateSeasonCommand.run(save, params, reportOnly, forceSequential, untilDate);
        } else if (args.length >= 3 && args[0].equals("report") && args[1].equals("season-health")) {
            Path params = Path.of("params");
            for (int i = 3; i < args.length; i++) {
                if (args[i].equals("--params") && i + 1 < args.length) params = Path.of(args[++i]);
                else throw new IllegalArgumentException("unknown report season-health argument: " + args[i]);
            }
            SeasonHealthCommand.run(Path.of(args[2]), params);
        } else if (args.length >= 1 && args[0].equals("inspect")) {
            if (args.length >= 4 && args[1].equals("team")) {
                InspectTeamCommand.run(java.nio.file.Path.of(args[2]), args[3]);
            } else if (args.length >= 4 && args[1].equals("roster")) {
                InspectRosterCommand.run(java.nio.file.Path.of(args[2]), args[3]);
            } else if (args.length >= 4 && args[1].equals("player")) {
                InspectPlayerCommand.run(java.nio.file.Path.of(args[2]), Long.parseLong(args[3]));
            } else if (args.length >= 3 && args[1].equals("league")) {
                InspectLeagueCommand.run(java.nio.file.Path.of(args[2]));
            } else if (args.length >= 5 && args[1].equals("prospects") && args[3].equals("--csv")) {
                InspectProspectsCommand.run(java.nio.file.Path.of(args[2]), java.nio.file.Path.of(args[4]));
            } else {
                InspectCommand.run(Arrays.copyOfRange(args, 1, args.length)); // existing save-level summary
            }
        } else {
            System.err.println("Usage:");
            System.err.println("  create league --seed N --out file.sqlite [--start-year YYYY] [--params params]");
            System.err.println("  simulate season file.sqlite [--params params] [--report-only] [--sequential]");
            System.err.println("  report season-health file.sqlite [--params params]");
            System.err.println("  inspect file.sqlite");
            System.err.println("  inspect team file.sqlite ABBREV");
            System.err.println("  inspect roster file.sqlite ABBREV");
            System.err.println("  inspect player file.sqlite ID");
            System.err.println("  inspect league file.sqlite");
            System.err.println("  inspect prospects file.sqlite --csv out.csv");
            System.exit(1);
        }
    }
}
