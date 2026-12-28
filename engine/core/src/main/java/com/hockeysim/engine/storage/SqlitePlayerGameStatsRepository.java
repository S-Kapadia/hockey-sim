package com.hockeysim.engine.storage;

import com.hockeysim.engine.sim.GameResult;
import com.hockeysim.engine.sim.GoalieGameStats;
import com.hockeysim.engine.sim.SkaterGameStats;
import com.hockeysim.engine.sim.SkaterGameComponents;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

public final class SqlitePlayerGameStatsRepository implements PlayerGameStatsRepository {
    private final Connection connection;
    private final java.util.Map<String, PreparedStatement> writeStatements = new java.util.HashMap<>();

    public SqlitePlayerGameStatsRepository(Connection connection) {
        this.connection = connection;
    }

    @Override
    public java.util.List<SkaterSeasonStatsRecord> findSkaterSeason(int season) {
        String sql = """
            SELECT s.player_id, p.first_name || ' ' || p.last_name name, p.nationality, p.primary_position,
                s.team_id, t.abbrev abbreviation, COUNT(*) gp, SUM(s.goals) goals,
                SUM(s.primary_assists+s.secondary_assists) assists,
                SUM(s.goals+s.primary_assists+s.secondary_assists) points, SUM(s.plus_minus) plus_minus,
                SUM(s.penalty_minutes) pim, SUM(s.shots) shots,
                CASE WHEN SUM(s.shots)=0 THEN 0.0 ELSE 100.0*SUM(s.goals)/SUM(s.shots) END shooting_pct,
                CASE WHEN COUNT(*)=0 THEN 0.0 ELSE SUM(s.total_toi_seconds)/60.0/COUNT(*) END toi_game,
                SUM(s.power_play_goals+s.power_play_assists) pp_points,
                SUM(s.short_handed_goals+s.short_handed_assists) sh_points,
                SUM(s.hits) hits, SUM(s.blocks) blocks
            FROM skater_game_stats s JOIN schedule_games q ON q.id=s.game_id
            JOIN players p ON p.id=s.player_id JOIN teams t ON t.id=s.team_id
            WHERE q.season=? AND q.phase='REGULAR_SEASON'
            GROUP BY s.player_id, s.team_id ORDER BY points DESC, goals DESC, p.last_name, p.first_name
            """;
        java.util.List<SkaterSeasonStatsRecord> rows = new java.util.ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season);
            try (var r = statement.executeQuery()) { while (r.next()) rows.add(new SkaterSeasonStatsRecord(
                r.getLong("player_id"), r.getString("name"), r.getString("nationality"), r.getString("primary_position"),
                r.getLong("team_id"), r.getString("abbreviation"), r.getInt("gp"), r.getInt("goals"), r.getInt("assists"),
                r.getInt("points"), r.getInt("plus_minus"), r.getInt("pim"), r.getInt("shots"), r.getDouble("shooting_pct"),
                r.getDouble("toi_game"), r.getInt("pp_points"), r.getInt("sh_points"), r.getInt("hits"), r.getInt("blocks"))); }
        } catch (SQLException e) { throw new StorageException("failed to load skater season stats", e); }
        return java.util.List.copyOf(rows);
    }

    @Override
    public java.util.List<GoalieSeasonStatsRecord> findGoalieSeason(int season) {
        String sql = """
            SELECT g.player_id, p.first_name || ' ' || p.last_name name, p.nationality, g.team_id, t.abbrev abbreviation,
                COUNT(*) gp, SUM(g.started) starts, SUM(g.wins) wins, SUM(g.losses) losses,
                SUM(g.overtime_losses) otl, SUM(g.saves) saves, SUM(g.shots_against) shots_against,
                SUM(g.goals_against) goals_against, SUM(g.toi_seconds) toi, SUM(g.shutouts) shutouts
            FROM goalie_game_stats g JOIN schedule_games q ON q.id=g.game_id
            JOIN players p ON p.id=g.player_id JOIN teams t ON t.id=g.team_id
            WHERE q.season=? AND q.phase='REGULAR_SEASON'
            GROUP BY g.player_id, g.team_id ORDER BY wins DESC, p.last_name, p.first_name
            """;
        java.util.List<GoalieSeasonStatsRecord> rows = new java.util.ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season);
            try (var r = statement.executeQuery()) { while (r.next()) {
                int shotsAgainst = r.getInt("shots_against"); int saves = r.getInt("saves");
                int toi = r.getInt("toi"); int goalsAgainst = r.getInt("goals_against");
                rows.add(new GoalieSeasonStatsRecord(r.getLong("player_id"), r.getString("name"), r.getString("nationality"),
                    r.getLong("team_id"), r.getString("abbreviation"), r.getInt("gp"), r.getInt("starts"), r.getInt("wins"),
                    r.getInt("losses"), r.getInt("otl"), shotsAgainst == 0 ? 0.0 : (double)saves/shotsAgainst,
                    toi == 0 ? 0.0 : goalsAgainst*3600.0/toi, r.getInt("shutouts")));
            } }
        } catch (SQLException e) { throw new StorageException("failed to load goalie season stats", e); }
        return java.util.List.copyOf(rows);
    }

    @Override
    public java.util.List<TeamSeasonStatsRecord> findTeamSeason(int season) {
        String sql = """
            SELECT t.id team_id, t.abbrev abbreviation, t.parody_name name, COUNT(*) gp,
                SUM(CASE WHEN (g.home_team_id=t.id AND (g.home_goals>g.away_goals OR g.shootout_home_goals>g.shootout_away_goals))
                    OR (g.away_team_id=t.id AND (g.away_goals>g.home_goals OR g.shootout_away_goals>g.shootout_home_goals)) THEN 2
                    WHEN g.went_to_overtime=1 OR g.went_to_shootout=1 THEN 1 ELSE 0 END) points,
                SUM(x.goals_for) gf, SUM(x.goals_against) ga, SUM(x.pp_goals)*100.0/NULLIF(SUM(x.pp_opp),0) pp_pct,
                100.0*(SUM(x.pk_opp)-SUM(x.pk_ga))/NULLIF(SUM(x.pk_opp),0) pk_pct,
                SUM(x.shots_for)*1.0/COUNT(*) shots_for, SUM(x.shots_against)*1.0/COUNT(*) shots_against
            FROM teams t JOIN (
                SELECT s.team_id, s.game_id, s.goals_for, s.goals_against, s.shots shots_for,
                    o.shots shots_against, s.power_play_goals pp_goals, s.power_play_opportunities pp_opp,
                    s.penalty_kill_opportunities pk_opp, s.penalty_kill_goals_against pk_ga
                FROM team_game_stats s JOIN team_game_stats o ON o.game_id=s.game_id AND o.team_id<>s.team_id
            ) x ON x.team_id=t.id JOIN games g ON g.id=x.game_id JOIN schedule_games q ON q.id=g.id
            WHERE q.season=? AND q.phase='REGULAR_SEASON' GROUP BY t.id
            ORDER BY points DESC, gf DESC, t.abbrev
            """;
        java.util.List<TeamSeasonStatsRecord> rows = new java.util.ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season);
            try (var r=statement.executeQuery()) { while (r.next()) rows.add(new TeamSeasonStatsRecord(r.getLong("team_id"),
                r.getString("abbreviation"), r.getString("name"), r.getInt("gp"), r.getInt("points"), r.getInt("gf"),
                r.getInt("ga"), r.getDouble("pp_pct"), r.getDouble("pk_pct"), r.getDouble("shots_for"), r.getDouble("shots_against"))); }
        } catch (SQLException e) { throw new StorageException("failed to load team season stats", e); }
        return java.util.List.copyOf(rows);
    }

    @Override
    public java.util.List<PlayerSeasonStatsRecord> findSeasonTotals(long playerId) {
        String sql = """
            SELECT q.season, s.team_id, COUNT(*) games_played, SUM(s.goals) goals,
                SUM(s.primary_assists+s.secondary_assists) assists, SUM(s.goals+s.primary_assists+s.secondary_assists) points,
                SUM(s.plus_minus) plus_minus, 0 wins, 0 losses, 0 overtime_losses, 0 saves, 0 shots_against
            FROM skater_game_stats s JOIN schedule_games q ON q.id=s.game_id
            WHERE s.player_id=? AND q.phase='REGULAR_SEASON'
            GROUP BY q.season, s.team_id
            UNION ALL
            SELECT q.season, g.team_id, COUNT(*) games_played, 0 goals, 0 assists, 0 points, 0 plus_minus,
                SUM(g.wins) wins, SUM(g.losses) losses, SUM(g.overtime_losses) overtime_losses,
                SUM(g.saves) saves, SUM(g.shots_against) shots_against
            FROM goalie_game_stats g JOIN schedule_games q ON q.id=g.game_id
            WHERE g.player_id=? AND q.phase='REGULAR_SEASON'
            GROUP BY q.season, g.team_id
            ORDER BY season DESC, team_id
            """;
        java.util.List<PlayerSeasonStatsRecord> rows = new java.util.ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, playerId); statement.setLong(2, playerId);
            try (var results = statement.executeQuery()) {
                while (results.next()) rows.add(new PlayerSeasonStatsRecord(results.getInt("season"),
                    results.getLong("team_id"), results.getInt("games_played"), results.getInt("goals"),
                    results.getInt("assists"), results.getInt("points"), results.getInt("plus_minus"),
                    results.getInt("wins"), results.getInt("losses"), results.getInt("overtime_losses"),
                    results.getInt("saves"), results.getInt("shots_against")));
            }
        } catch (SQLException e) {
            throw new StorageException("failed to load player season stats", e);
        }
        return java.util.List.copyOf(rows);
    }

    @Override
    public java.util.Optional<Long> findTeamIdForGame(long gameId, long playerId) {
        String sql = "SELECT team_id FROM skater_game_stats WHERE game_id=? AND player_id=? "
            + "UNION ALL SELECT team_id FROM goalie_game_stats WHERE game_id=? AND player_id=? LIMIT 1";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, gameId); statement.setLong(2, playerId);
            statement.setLong(3, gameId); statement.setLong(4, playerId);
            try (var row = statement.executeQuery()) {
                return row.next() ? java.util.Optional.of(row.getLong("team_id")) : java.util.Optional.empty();
            }
        } catch (SQLException e) {
            throw new StorageException("failed to find player's team in game", e);
        }
    }

    @Override
    public void saveSkaterStats(GameResult result) {
        String columns = "game_id, team_id, player_id, goals, primary_assists, secondary_assists, shots, missed_shots, "
            + "blocked_shots, plus_minus, total_toi_seconds, ev_toi_seconds, pp_toi_seconds, sh_toi_seconds, shifts, "
            + "hits, hits_taken, blocks, takeaways, giveaways, penalty_minutes, penalties_taken, penalties_drawn, "
            + "shootout_attempts, shootout_goals, power_play_goals, power_play_assists, short_handed_goals, "
            + "short_handed_assists, game_winning_goals, overtime_goals, empty_net_goals, game_tying_goals, "
            + "go_ahead_goals, third_period_goals, individual_xg, goals_by_type_json, shots_by_type_json, "
            + "five_on_five_attempts_for, five_on_five_attempts_against, five_on_five_shots_for, "
            + "five_on_five_shots_against, five_on_five_xg_for, five_on_five_xg_against, five_on_five_goals_for, "
            + "five_on_five_goals_against, offensive_zone_starts, defensive_zone_starts, neutral_zone_starts, "
            + "offensive_faceoffs_won, offensive_faceoffs_lost, defensive_faceoffs_won, defensive_faceoffs_lost, "
            + "neutral_faceoffs_won, neutral_faceoffs_lost";
        String sql = insertSql("skater_game_stats", columns, 55);
        try {
            PreparedStatement statement = writeStatement(sql);
            for (SkaterGameStats stat : result.skaterStats()) {
                int i = 1;
                statement.setLong(i++, result.gameId()); statement.setLong(i++, stat.teamId());
                statement.setLong(i++, stat.playerId()); statement.setInt(i++, stat.goals());
                statement.setInt(i++, stat.primaryAssists()); statement.setInt(i++, stat.secondaryAssists());
                statement.setInt(i++, stat.shots()); statement.setInt(i++, stat.missedShots());
                statement.setInt(i++, stat.blockedShots()); statement.setInt(i++, stat.plusMinus());
                statement.setInt(i++, stat.totalToiSeconds()); statement.setInt(i++, stat.evToiSeconds());
                statement.setInt(i++, stat.ppToiSeconds()); statement.setInt(i++, stat.shToiSeconds());
                statement.setInt(i++, stat.shifts()); statement.setInt(i++, stat.hits());
                statement.setInt(i++, stat.hitsTaken()); statement.setInt(i++, stat.blocks());
                statement.setInt(i++, stat.takeaways()); statement.setInt(i++, stat.giveaways());
                statement.setInt(i++, stat.penaltyMinutes()); statement.setInt(i++, stat.penaltiesTaken());
                statement.setInt(i++, stat.penaltiesDrawn()); statement.setInt(i++, stat.shootoutAttempts());
                statement.setInt(i++, stat.shootoutGoals());
                SkaterGameComponents c = stat.components();
                statement.setInt(i++, c.powerPlayGoals()); statement.setInt(i++, c.powerPlayAssists());
                statement.setInt(i++, c.shortHandedGoals()); statement.setInt(i++, c.shortHandedAssists());
                statement.setInt(i++, c.gameWinningGoals()); statement.setInt(i++, c.overtimeGoals());
                statement.setInt(i++, c.emptyNetGoals()); statement.setInt(i++, c.gameTyingGoals());
                statement.setInt(i++, c.goAheadGoals()); statement.setInt(i++, c.thirdPeriodGoals());
                statement.setDouble(i++, c.individualXg()); statement.setString(i++, integerMapJson(c.goalsByShotType()));
                statement.setString(i++, integerMapJson(c.shotsByShotType()));
                statement.setInt(i++, c.fiveOnFiveAttemptsFor()); statement.setInt(i++, c.fiveOnFiveAttemptsAgainst());
                statement.setInt(i++, c.fiveOnFiveShotsFor()); statement.setInt(i++, c.fiveOnFiveShotsAgainst());
                statement.setDouble(i++, c.fiveOnFiveXgFor()); statement.setDouble(i++, c.fiveOnFiveXgAgainst());
                statement.setInt(i++, c.fiveOnFiveGoalsFor()); statement.setInt(i++, c.fiveOnFiveGoalsAgainst());
                statement.setInt(i++, c.offensiveZoneStarts()); statement.setInt(i++, c.defensiveZoneStarts());
                statement.setInt(i++, c.neutralZoneStarts()); statement.setInt(i++, c.offensiveFaceoffsWon());
                statement.setInt(i++, c.offensiveFaceoffsLost()); statement.setInt(i++, c.defensiveFaceoffsWon());
                statement.setInt(i++, c.defensiveFaceoffsLost()); statement.setInt(i++, c.neutralFaceoffsWon());
                statement.setInt(i, c.neutralFaceoffsLost()); statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException e) {
            throw new StorageException("failed to save skater game stats", e);
        }
    }

    @Override
    public void saveGoalieStats(GameResult result) {
        String columns = "game_id, team_id, player_id, started, toi_seconds, shots_against, saves, goals_against, "
            + "expected_goals_against, rebounds_allowed, shutouts, shootout_attempts_against, shootout_saves, "
            + "wins, losses, overtime_losses, saves_by_danger_json, shots_by_danger_json, saves_by_zone_json, shots_by_zone_json";
        String sql = insertSql("goalie_game_stats", columns, 20);
        try {
            PreparedStatement statement = writeStatement(sql);
            for (GoalieGameStats stat : result.goalieStats()) {
                statement.setLong(1, result.gameId()); statement.setLong(2, stat.teamId());
                statement.setLong(3, stat.playerId()); statement.setInt(4, stat.started() ? 1 : 0);
                statement.setInt(5, stat.toiSeconds()); statement.setInt(6, stat.shotsAgainst());
                statement.setInt(7, stat.saves()); statement.setInt(8, stat.goalsAgainst());
                statement.setDouble(9, stat.expectedGoalsAgainst()); statement.setInt(10, stat.reboundsAllowed());
                statement.setInt(11, stat.shutouts()); statement.setInt(12, stat.shootoutAttemptsAgainst());
                statement.setInt(13, stat.shootoutSaves());
                var c = stat.components();
                statement.setInt(14, c.wins()); statement.setInt(15, c.losses()); statement.setInt(16, c.overtimeLosses());
                statement.setString(17, integerMapJson(c.savesByDangerTier())); statement.setString(18, integerMapJson(c.shotsByDangerTier()));
                statement.setString(19, integerMapJson(c.savesByZone())); statement.setString(20, integerMapJson(c.shotsByZone()));
                statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException e) {
            throw new StorageException("failed to save goalie game stats", e);
        }
    }

    private static String insertSql(String table, String columns, int count) {
        return "INSERT OR REPLACE INTO " + table + " (" + columns + ") VALUES ("
            + String.join(", ", java.util.Collections.nCopies(count, "?")) + ")";
    }
    private static String integerMapJson(java.util.Map<String, Integer> values) {
        return new java.util.TreeMap<>(values).entrySet().stream()
            .map(e -> "\"" + e.getKey().replace("\\", "\\\\").replace("\"", "\\\"") + "\":" + e.getValue())
            .collect(java.util.stream.Collectors.joining(",", "{", "}"));
    }

    private PreparedStatement writeStatement(String sql) throws SQLException {
        PreparedStatement statement = writeStatements.get(sql);
        if (statement == null || statement.isClosed()) {
            statement = connection.prepareStatement(sql);
            writeStatements.put(sql, statement);
        }
        return statement;
    }
}
