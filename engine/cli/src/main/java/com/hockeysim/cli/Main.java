package com.hockeysim.cli;

import java.util.Arrays;

public final class Main {
    public static void main(String[] args) {
        if (args.length >= 2 && args[0].equals("create") && args[1].equals("league")) {
            CreateLeagueCommand.run(Arrays.copyOfRange(args, 2, args.length));
        } else if (args.length >= 1 && args[0].equals("inspect")) {
            InspectCommand.run(Arrays.copyOfRange(args, 1, args.length));
        } else {
            System.err.println("Usage:");
            System.err.println("  create league --seed N --out file.sqlite [--start-year YYYY]");
            System.err.println("  inspect file.sqlite");
            System.exit(1);
        }
    }
}
