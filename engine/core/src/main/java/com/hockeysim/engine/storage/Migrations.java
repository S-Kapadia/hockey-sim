package com.hockeysim.engine.storage;

import java.util.List;

public final class Migrations {
    private Migrations() {}

    public static final List<Migration> ALL = List.of(
        new Migration(1, "init", List.of(
            """
            CREATE TABLE league (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                name TEXT NOT NULL,
                seed INTEGER NOT NULL,
                start_season INTEGER NOT NULL,
                start_date TEXT NOT NULL,
                params_version TEXT NOT NULL,
                params_hash TEXT NOT NULL,
                created_at TEXT NOT NULL
            )
            """,
            """
            CREATE TABLE calendar_state (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                sim_date TEXT NOT NULL,
                phase TEXT NOT NULL,
                season_year INTEGER NOT NULL,
                days_remaining_in_phase INTEGER NOT NULL
            )
            """
        ))
    );
}
