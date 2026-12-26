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
        )),
        new Migration(5, "games_and_schedule", List.of(
            """
            CREATE TABLE schedule_games (
                id INTEGER PRIMARY KEY,
                season INTEGER NOT NULL,
                game_date TEXT NOT NULL,
                home_team_id INTEGER NOT NULL REFERENCES teams(id),
                away_team_id INTEGER NOT NULL REFERENCES teams(id),
                start_slot TEXT NOT NULL,
                CHECK (home_team_id <> away_team_id),
                UNIQUE (season, game_date, home_team_id, away_team_id)
            )
            """,
            "CREATE INDEX schedule_games_by_date ON schedule_games (season, game_date, id)",
            """
            CREATE TABLE games (
                id INTEGER PRIMARY KEY REFERENCES schedule_games(id),
                game_date TEXT NOT NULL,
                home_team_id INTEGER NOT NULL REFERENCES teams(id),
                away_team_id INTEGER NOT NULL REFERENCES teams(id),
                home_goals INTEGER NOT NULL CHECK (home_goals >= 0),
                away_goals INTEGER NOT NULL CHECK (away_goals >= 0),
                went_to_overtime INTEGER NOT NULL CHECK (went_to_overtime IN (0, 1)),
                went_to_shootout INTEGER NOT NULL CHECK (went_to_shootout IN (0, 1)),
                shootout_home_goals INTEGER NOT NULL CHECK (shootout_home_goals >= 0),
                shootout_away_goals INTEGER NOT NULL CHECK (shootout_away_goals >= 0)
            )
            """,
            """
            CREATE TABLE goal_events (
                game_id INTEGER NOT NULL REFERENCES games(id),
                sequence INTEGER NOT NULL CHECK (sequence > 0),
                period INTEGER NOT NULL CHECK (period > 0),
                seconds_remaining INTEGER NOT NULL CHECK (seconds_remaining >= 0),
                scoring_team_id INTEGER NOT NULL REFERENCES teams(id),
                scorer_id INTEGER NOT NULL REFERENCES players(id),
                primary_assist_id INTEGER REFERENCES players(id),
                secondary_assist_id INTEGER REFERENCES players(id),
                strength TEXT NOT NULL,
                shot_type TEXT NOT NULL,
                shot_location TEXT NOT NULL,
                overtime INTEGER NOT NULL CHECK (overtime IN (0, 1)),
                empty_net INTEGER NOT NULL CHECK (empty_net IN (0, 1)),
                game_winning INTEGER NOT NULL CHECK (game_winning IN (0, 1)),
                game_tying INTEGER NOT NULL CHECK (game_tying IN (0, 1)),
                go_ahead INTEGER NOT NULL CHECK (go_ahead IN (0, 1)),
                PRIMARY KEY (game_id, sequence)
            )
            """,
            """
            CREATE TABLE skater_game_stats (
                game_id INTEGER NOT NULL REFERENCES games(id),
                team_id INTEGER NOT NULL REFERENCES teams(id),
                player_id INTEGER NOT NULL REFERENCES players(id),
                goals INTEGER NOT NULL, primary_assists INTEGER NOT NULL, secondary_assists INTEGER NOT NULL,
                shots INTEGER NOT NULL, missed_shots INTEGER NOT NULL, blocked_shots INTEGER NOT NULL,
                plus_minus INTEGER NOT NULL, total_toi_seconds INTEGER NOT NULL, ev_toi_seconds INTEGER NOT NULL,
                pp_toi_seconds INTEGER NOT NULL, sh_toi_seconds INTEGER NOT NULL, shifts INTEGER NOT NULL,
                hits INTEGER NOT NULL, hits_taken INTEGER NOT NULL, blocks INTEGER NOT NULL,
                takeaways INTEGER NOT NULL, giveaways INTEGER NOT NULL, penalty_minutes INTEGER NOT NULL,
                penalties_taken INTEGER NOT NULL, penalties_drawn INTEGER NOT NULL,
                shootout_attempts INTEGER NOT NULL, shootout_goals INTEGER NOT NULL,
                PRIMARY KEY (game_id, player_id)
            )
            """,
            """
            CREATE TABLE goalie_game_stats (
                game_id INTEGER NOT NULL REFERENCES games(id),
                team_id INTEGER NOT NULL REFERENCES teams(id),
                player_id INTEGER NOT NULL REFERENCES players(id),
                started INTEGER NOT NULL CHECK (started IN (0, 1)), toi_seconds INTEGER NOT NULL,
                shots_against INTEGER NOT NULL, saves INTEGER NOT NULL, goals_against INTEGER NOT NULL,
                expected_goals_against REAL NOT NULL, rebounds_allowed INTEGER NOT NULL, shutouts INTEGER NOT NULL,
                shootout_attempts_against INTEGER NOT NULL, shootout_saves INTEGER NOT NULL,
                PRIMARY KEY (game_id, player_id)
            )
            """,
            """
            CREATE TABLE team_game_stats (
                game_id INTEGER NOT NULL REFERENCES games(id), team_id INTEGER NOT NULL REFERENCES teams(id),
                goals_for INTEGER NOT NULL, goals_against INTEGER NOT NULL, attempts INTEGER NOT NULL, shots INTEGER NOT NULL,
                expected_goals_for REAL NOT NULL, expected_goals_against REAL NOT NULL,
                power_play_opportunities INTEGER NOT NULL, power_play_goals INTEGER NOT NULL,
                penalty_kill_opportunities INTEGER NOT NULL, penalty_kill_goals_against INTEGER NOT NULL,
                faceoffs_won INTEGER NOT NULL, faceoffs_lost INTEGER NOT NULL, hits INTEGER NOT NULL,
                blocks INTEGER NOT NULL, penalty_minutes INTEGER NOT NULL,
                PRIMARY KEY (game_id, team_id)
            )
            """,
            """
            CREATE TABLE game_three_stars (
                game_id INTEGER NOT NULL REFERENCES games(id), star INTEGER NOT NULL CHECK (star BETWEEN 1 AND 3),
                player_id INTEGER NOT NULL REFERENCES players(id), goalie INTEGER NOT NULL CHECK (goalie IN (0, 1)),
                score REAL NOT NULL, PRIMARY KEY (game_id, star), UNIQUE (game_id, player_id)
            )
            """
        )),
        new Migration(6, "complete_game_stat_components", List.of(
            "ALTER TABLE skater_game_stats ADD COLUMN power_play_goals INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN power_play_assists INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN short_handed_goals INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN short_handed_assists INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN game_winning_goals INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN overtime_goals INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN empty_net_goals INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN game_tying_goals INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN go_ahead_goals INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN third_period_goals INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN individual_xg REAL NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN goals_by_type_json TEXT NOT NULL DEFAULT '{}'",
            "ALTER TABLE skater_game_stats ADD COLUMN shots_by_type_json TEXT NOT NULL DEFAULT '{}'",
            "ALTER TABLE skater_game_stats ADD COLUMN five_on_five_attempts_for INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN five_on_five_attempts_against INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN five_on_five_shots_for INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN five_on_five_shots_against INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN five_on_five_xg_for REAL NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN five_on_five_xg_against REAL NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN five_on_five_goals_for INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN five_on_five_goals_against INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN offensive_zone_starts INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN defensive_zone_starts INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN neutral_zone_starts INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN offensive_faceoffs_won INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN offensive_faceoffs_lost INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN defensive_faceoffs_won INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN defensive_faceoffs_lost INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN neutral_faceoffs_won INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE skater_game_stats ADD COLUMN neutral_faceoffs_lost INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE goalie_game_stats ADD COLUMN wins INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE goalie_game_stats ADD COLUMN losses INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE goalie_game_stats ADD COLUMN overtime_losses INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE goalie_game_stats ADD COLUMN saves_by_danger_json TEXT NOT NULL DEFAULT '{}'",
            "ALTER TABLE goalie_game_stats ADD COLUMN shots_by_danger_json TEXT NOT NULL DEFAULT '{}'",
            "ALTER TABLE goalie_game_stats ADD COLUMN saves_by_zone_json TEXT NOT NULL DEFAULT '{}'",
            "ALTER TABLE goalie_game_stats ADD COLUMN shots_by_zone_json TEXT NOT NULL DEFAULT '{}'",
            "ALTER TABLE team_game_stats ADD COLUMN power_play_shots INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE team_game_stats ADD COLUMN penalty_kill_shots_against INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE team_game_stats ADD COLUMN expected_goals_against_en INTEGER NOT NULL DEFAULT 0"
        )),
        new Migration(7, "game_rebound_events", List.of(
            "CREATE TABLE rebound_events (game_id INTEGER NOT NULL REFERENCES games(id), sequence INTEGER NOT NULL, period INTEGER NOT NULL, seconds_remaining INTEGER NOT NULL, defending_team_id INTEGER NOT NULL REFERENCES teams(id), goalie_id INTEGER NOT NULL REFERENCES players(id), shooter_id INTEGER NOT NULL REFERENCES players(id), shot_type TEXT NOT NULL, shot_location TEXT NOT NULL, PRIMARY KEY(game_id, sequence))"
        )),
        new Migration(8, "game_injury_events", List.of(
            "CREATE TABLE injury_events (game_id INTEGER NOT NULL REFERENCES games(id), sequence INTEGER NOT NULL, team_id INTEGER NOT NULL REFERENCES teams(id), player_id INTEGER NOT NULL REFERENCES players(id), period INTEGER NOT NULL, seconds_remaining INTEGER NOT NULL, duration_days INTEGER NOT NULL CHECK (duration_days > 0), PRIMARY KEY(game_id, sequence))",
            "CREATE INDEX injury_events_by_player ON injury_events (player_id, game_id)"
        )),
        new Migration(9, "emergency_signings_and_free_agent_pool", List.of(
            "CREATE TABLE free_agent_pool (player_id INTEGER PRIMARY KEY REFERENCES players(id))",
            "CREATE TABLE emergency_signings (player_id INTEGER PRIMARY KEY REFERENCES players(id), team_id INTEGER NOT NULL REFERENCES teams(id), season INTEGER NOT NULL, signed_date TEXT NOT NULL, term_years INTEGER NOT NULL CHECK (term_years = 1), deal_type TEXT NOT NULL CHECK (deal_type = 'LEAGUE_MINIMUM'))"
        )),
        new Migration(10, "injured_reserve", List.of(
            "CREATE TABLE injured_reserve (player_id INTEGER PRIMARY KEY REFERENCES players(id), team_id INTEGER NOT NULL REFERENCES teams(id), eligible_return_date TEXT NOT NULL)"
        )),
        new Migration(11, "playoff_series_and_schedule_phase", List.of(
            "CREATE TABLE playoff_series (id INTEGER PRIMARY KEY, season INTEGER NOT NULL, round INTEGER NOT NULL CHECK (round BETWEEN 1 AND 4), conference TEXT NOT NULL, bracket_key TEXT NOT NULL, home_team_id INTEGER NOT NULL REFERENCES teams(id), away_team_id INTEGER NOT NULL REFERENCES teams(id), home_seed INTEGER NOT NULL, away_seed INTEGER NOT NULL, home_wins INTEGER NOT NULL DEFAULT 0, away_wins INTEGER NOT NULL DEFAULT 0, status TEXT NOT NULL CHECK (status IN ('ACTIVE', 'COMPLETE')), winner_team_id INTEGER REFERENCES teams(id), UNIQUE (season, round, conference, bracket_key))",
            "ALTER TABLE schedule_games ADD COLUMN phase TEXT NOT NULL DEFAULT 'REGULAR_SEASON'",
            "ALTER TABLE schedule_games ADD COLUMN series_id INTEGER REFERENCES playoff_series(id)",
            "ALTER TABLE schedule_games ADD COLUMN series_game_number INTEGER NOT NULL DEFAULT 0",
            "CREATE INDEX schedule_games_by_phase ON schedule_games (season, phase, game_date, id)"
        )),
        new Migration(12, "emergency_signing_returns", List.of(
            "CREATE TABLE emergency_signing_returns (player_id INTEGER NOT NULL REFERENCES players(id), team_id INTEGER NOT NULL REFERENCES teams(id), season INTEGER NOT NULL, returned_date TEXT NOT NULL, PRIMARY KEY(player_id, season))"
        )),
        new Migration(13, "repeatable_emergency_signings", List.of(
            "CREATE TABLE emergency_signings_v13 (player_id INTEGER NOT NULL REFERENCES players(id), team_id INTEGER NOT NULL REFERENCES teams(id), season INTEGER NOT NULL, signed_date TEXT NOT NULL, term_years INTEGER NOT NULL CHECK (term_years = 1), deal_type TEXT NOT NULL CHECK (deal_type = 'LEAGUE_MINIMUM'), PRIMARY KEY(player_id, season, signed_date))",
            "INSERT INTO emergency_signings_v13 SELECT player_id, team_id, season, signed_date, term_years, deal_type FROM emergency_signings",
            "DROP TABLE emergency_signings",
            "ALTER TABLE emergency_signings_v13 RENAME TO emergency_signings",
            "CREATE TABLE emergency_signing_returns_v13 (player_id INTEGER NOT NULL REFERENCES players(id), team_id INTEGER NOT NULL REFERENCES teams(id), season INTEGER NOT NULL, signed_date TEXT NOT NULL, returned_date TEXT NOT NULL, PRIMARY KEY(player_id, season, signed_date))",
            "INSERT INTO emergency_signing_returns_v13 (player_id, team_id, season, signed_date, returned_date) SELECT e.player_id, e.team_id, e.season, e.signed_date, r.returned_date FROM emergency_signings e JOIN emergency_signing_returns r ON r.player_id=e.player_id AND r.season=e.season",
            "DROP TABLE emergency_signing_returns",
            "ALTER TABLE emergency_signing_returns_v13 RENAME TO emergency_signing_returns"
        )),
        new Migration(14, "daily_active_roster_history", List.of(
            "CREATE TABLE daily_roster_counts (season INTEGER NOT NULL, game_date TEXT NOT NULL, operation_point TEXT NOT NULL CHECK (operation_point IN ('PRE_GAME', 'POST_GAME')), team_id INTEGER NOT NULL REFERENCES teams(id), active_count INTEGER NOT NULL CHECK (active_count >= 0), PRIMARY KEY (season, game_date, operation_point, team_id))",
            "CREATE INDEX daily_roster_counts_by_team ON daily_roster_counts (season, team_id, game_date)"
        )),
        new Migration(15, "season_end_roster_history", List.of(
            "DROP INDEX daily_roster_counts_by_team",
            "ALTER TABLE daily_roster_counts RENAME TO daily_roster_counts_v14",
            "CREATE TABLE daily_roster_counts (season INTEGER NOT NULL, game_date TEXT NOT NULL, operation_point TEXT NOT NULL CHECK (operation_point IN ('PRE_GAME', 'POST_GAME', 'SEASON_END')), team_id INTEGER NOT NULL REFERENCES teams(id), active_count INTEGER NOT NULL CHECK (active_count >= 0), PRIMARY KEY (season, game_date, operation_point, team_id))",
            "INSERT INTO daily_roster_counts SELECT season, game_date, operation_point, team_id, active_count FROM daily_roster_counts_v14",
            "DROP TABLE daily_roster_counts_v14",
            "CREATE INDEX daily_roster_counts_by_team ON daily_roster_counts (season, team_id, game_date)"
        ))
    );
}
