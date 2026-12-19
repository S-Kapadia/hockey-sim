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
        )),
        new Migration(2, "teams", List.of(
            """
            CREATE TABLE teams (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                abbrev TEXT NOT NULL UNIQUE,
                parody_name TEXT NOT NULL,
                conference TEXT NOT NULL,
                division TEXT NOT NULL
            )
            """
        )),
        new Migration(3, "players", List.of(
            """
            CREATE TABLE players (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                first_name TEXT NOT NULL,
                last_name TEXT NOT NULL,
                nationality TEXT NOT NULL,
                birth_date TEXT NOT NULL,
                birthplace_city TEXT NOT NULL,
                birthplace_region TEXT NOT NULL,
                height_cm INTEGER NOT NULL,
                weight_kg INTEGER NOT NULL,
                handedness TEXT NOT NULL,
                primary_position TEXT NOT NULL,
                secondary_position TEXT,
                secondary_position_familiarity REAL NOT NULL,
                preferred_jersey_number INTEGER NOT NULL,
                is_udfa INTEGER NOT NULL,
                draft_year INTEGER,
                draft_round INTEGER,
                draft_overall_pick INTEGER
            )
            """,
            """
            CREATE TABLE skater_ratings (
                player_id INTEGER NOT NULL REFERENCES players(id),
                season INTEGER NOT NULL,
                snapshot_point TEXT NOT NULL,
                top_speed INTEGER NOT NULL, acceleration INTEGER NOT NULL, agility INTEGER NOT NULL,
                balance INTEGER NOT NULL, stamina INTEGER NOT NULL,
                stickhandling INTEGER NOT NULL, puck_protection INTEGER NOT NULL, hand_eye INTEGER NOT NULL,
                passing_accuracy INTEGER NOT NULL, vision INTEGER NOT NULL,
                wrist_shot_accuracy INTEGER NOT NULL, release INTEGER NOT NULL,
                slap_shot_power INTEGER NOT NULL, slap_shot_accuracy INTEGER NOT NULL,
                offensive_awareness INTEGER NOT NULL, defensive_positioning INTEGER NOT NULL, poise INTEGER NOT NULL,
                stick_checking INTEGER NOT NULL, shot_blocking INTEGER NOT NULL, gap_control INTEGER NOT NULL,
                strength INTEGER NOT NULL, body_checking INTEGER NOT NULL, fighting INTEGER NOT NULL,
                faceoffs INTEGER NOT NULL,
                transition INTEGER NOT NULL, shot_generation INTEGER NOT NULL, finishing INTEGER NOT NULL,
                playmaking INTEGER NOT NULL, shot_suppression INTEGER NOT NULL, shot_blocking_composite INTEGER NOT NULL,
                physical_composite INTEGER NOT NULL, possession INTEGER NOT NULL, ovr INTEGER NOT NULL,
                PRIMARY KEY (player_id, season, snapshot_point)
            )
            """,
            """
            CREATE TABLE goalie_ratings (
                player_id INTEGER NOT NULL REFERENCES players(id),
                season INTEGER NOT NULL,
                snapshot_point TEXT NOT NULL,
                angles INTEGER NOT NULL, tracking INTEGER NOT NULL,
                glove_high INTEGER NOT NULL, glove_low INTEGER NOT NULL,
                blocker_high INTEGER NOT NULL, blocker_low INTEGER NOT NULL, five_hole INTEGER NOT NULL,
                lateral_movement INTEGER NOT NULL, recovery INTEGER NOT NULL,
                rebound_control INTEGER NOT NULL, puck_handling INTEGER NOT NULL,
                breakaways INTEGER NOT NULL, stamina INTEGER NOT NULL, poise INTEGER NOT NULL,
                high_danger_saving INTEGER NOT NULL, perimeter_saving INTEGER NOT NULL,
                rebound_control_composite INTEGER NOT NULL, breakaway_composite INTEGER NOT NULL,
                puck_play INTEGER NOT NULL, workload INTEGER NOT NULL, composure INTEGER NOT NULL,
                ovr INTEGER NOT NULL,
                PRIMARY KEY (player_id, season, snapshot_point)
            )
            """,
            """
            CREATE TABLE player_archetypes (
                player_id INTEGER NOT NULL REFERENCES players(id),
                season INTEGER NOT NULL,
                snapshot_point TEXT NOT NULL,
                dominant TEXT NOT NULL,
                dominant_weight REAL NOT NULL,
                secondary TEXT,
                secondary_weight REAL NOT NULL,
                PRIMARY KEY (player_id, season, snapshot_point)
            )
            """,
            """
            CREATE TABLE player_traits (
                player_id INTEGER NOT NULL REFERENCES players(id),
                season INTEGER NOT NULL,
                snapshot_point TEXT NOT NULL,
                clutch INTEGER NOT NULL, consistency INTEGER NOT NULL, injury_prone INTEGER NOT NULL,
                leadership INTEGER NOT NULL, work_ethic INTEGER NOT NULL, temperament INTEGER NOT NULL,
                adaptability INTEGER NOT NULL, loyalty INTEGER NOT NULL, greed INTEGER NOT NULL,
                spotlight_comfort INTEGER NOT NULL,
                PRIMARY KEY (player_id, season, snapshot_point)
            )
            """,
            """
            CREATE TABLE skater_tendencies (
                player_id INTEGER NOT NULL REFERENCES players(id),
                season INTEGER NOT NULL,
                snapshot_point TEXT NOT NULL,
                shoot_vs_pass REAL NOT NULL, activation REAL NOT NULL, physical_play REAL NOT NULL,
                PRIMARY KEY (player_id, season, snapshot_point)
            )
            """,
            """
            CREATE TABLE goalie_tendencies (
                player_id INTEGER NOT NULL REFERENCES players(id),
                season INTEGER NOT NULL,
                snapshot_point TEXT NOT NULL,
                depth REAL NOT NULL, puck_playing REAL NOT NULL,
                PRIMARY KEY (player_id, season, snapshot_point)
            )
            """,
            """
            CREATE TABLE player_ceilings (
                player_id INTEGER PRIMARY KEY REFERENCES players(id),
                skating INTEGER NOT NULL, puck_skills INTEGER NOT NULL, playmaking INTEGER NOT NULL,
                shooting INTEGER NOT NULL, hockey_sense INTEGER NOT NULL, defending INTEGER NOT NULL,
                physical INTEGER NOT NULL, faceoffs INTEGER NOT NULL,
                bloom_timing INTEGER
            )
            """,
            """
            CREATE TABLE player_projections (
                player_id INTEGER NOT NULL REFERENCES players(id),
                season INTEGER NOT NULL,
                projected_potential_ovr INTEGER NOT NULL,
                PRIMARY KEY (player_id, season)
            )
            """,
            """
            CREATE TABLE roster_slots (
                team_id INTEGER NOT NULL REFERENCES teams(id),
                player_id INTEGER NOT NULL REFERENCES players(id),
                roster_status TEXT NOT NULL,
                cap_hit_proxy REAL,
                PRIMARY KEY (team_id, player_id)
            )
            """
        )),
        new Migration(4, "pools_and_rivalries", List.of(
            """
            CREATE TABLE prospect_pool (
                team_id INTEGER NOT NULL REFERENCES teams(id),
                player_id INTEGER NOT NULL REFERENCES players(id),
                PRIMARY KEY (team_id, player_id)
            )
            """,
            """
            CREATE TABLE rivalries (
                team_a_id INTEGER NOT NULL REFERENCES teams(id),
                team_b_id INTEGER NOT NULL REFERENCES teams(id),
                strength INTEGER NOT NULL,
                label TEXT NOT NULL,
                PRIMARY KEY (team_a_id, team_b_id)
            )
            """
        ))
    );
}
