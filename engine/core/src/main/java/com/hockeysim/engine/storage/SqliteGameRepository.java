package com.hockeysim.engine.storage;

import com.hockeysim.engine.sim.GameResult;
import com.hockeysim.engine.sim.GoalEvent;
import com.hockeysim.engine.sim.TeamGameStats;
import com.hockeysim.engine.sim.ThreeStar;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class SqliteGameRepository implements GameRepository {
    private final Connection connection;
    private final java.util.Map<String, PreparedStatement> writeStatements = new java.util.HashMap<>();

    public SqliteGameRepository(Connection connection) {
        this.connection = connection;
    }

    @Override
    public void saveGame(GameRecord game) {
        String sql = """
            INSERT INTO games VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET game_date=excluded.game_date, home_team_id=excluded.home_team_id,
            away_team_id=excluded.away_team_id, home_goals=excluded.home_goals, away_goals=excluded.away_goals,
            went_to_overtime=excluded.went_to_overtime, went_to_shootout=excluded.went_to_shootout,
            shootout_home_goals=excluded.shootout_home_goals, shootout_away_goals=excluded.shootout_away_goals
            """;
        try {
            PreparedStatement statement = writeStatement(sql);
            statement.setLong(1, game.id()); statement.setString(2, game.date().toString());
            statement.setLong(3, game.homeTeamId()); statement.setLong(4, game.awayTeamId());
            statement.setInt(5, game.homeGoals()); statement.setInt(6, game.awayGoals());
            statement.setInt(7, game.wentToOvertime() ? 1 : 0); statement.setInt(8, game.wentToShootout() ? 1 : 0);
            statement.setInt(9, game.shootoutHomeGoals()); statement.setInt(10, game.shootoutAwayGoals());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new StorageException("failed to save game", e);
        }
    }

    @Override
    public void saveGoalEvents(GameResult result) {
        execute("DELETE FROM goal_events WHERE game_id = ?", result.gameId());
        String sql = "INSERT INTO goal_events VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try {
            PreparedStatement statement = writeStatement(sql);
            for (GoalEvent goal : result.goals()) {
                int i = 1;
                statement.setLong(i++, result.gameId()); statement.setInt(i++, goal.sequence());
                statement.setInt(i++, goal.period()); statement.setInt(i++, goal.secondsRemaining());
                statement.setLong(i++, goal.scoringTeamId()); statement.setLong(i++, goal.scorerId());
                if (goal.primaryAssistId().isPresent()) statement.setLong(i, goal.primaryAssistId().getAsLong());
                else statement.setNull(i, java.sql.Types.INTEGER); i++;
                if (goal.secondaryAssistId().isPresent()) statement.setLong(i, goal.secondaryAssistId().getAsLong());
                else statement.setNull(i, java.sql.Types.INTEGER); i++;
                statement.setString(i++, goal.strength().name()); statement.setString(i++, goal.shotType());
                statement.setString(i++, goal.shotLocation()); statement.setInt(i++, goal.overtime() ? 1 : 0);
                statement.setInt(i++, goal.emptyNet() ? 1 : 0); statement.setInt(i++, goal.gameWinning() ? 1 : 0);
                statement.setInt(i++, goal.gameTying() ? 1 : 0); statement.setInt(i, goal.goAhead() ? 1 : 0);
                statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException e) {
            throw new StorageException("failed to save goal events", e);
        }
    }

    @Override
    public void saveReboundEvents(GameResult result) {
        execute("DELETE FROM rebound_events WHERE game_id = ?", result.gameId());
        String sql = "INSERT INTO rebound_events VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try {
            PreparedStatement statement = writeStatement(sql);
            int sequence = 1;
            for (var rebound : result.summary().rebounds()) {
                statement.setLong(1, result.gameId()); statement.setInt(2, sequence++);
                statement.setInt(3, rebound.period()); statement.setInt(4, rebound.secondsRemaining());
                statement.setLong(5, rebound.defendingTeamId()); statement.setLong(6, rebound.goalieId());
                statement.setLong(7, rebound.shooterId()); statement.setString(8, rebound.shotType());
                statement.setString(9, rebound.shotLocation()); statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException e) { throw new StorageException("failed to save rebound events", e); }
    }

    @Override
    public void saveTeamStats(GameResult result) {
        execute("DELETE FROM team_game_stats WHERE game_id = ?", result.gameId());
        String sql = "INSERT INTO team_game_stats (game_id, team_id, goals_for, goals_against, attempts, shots, "
            + "expected_goals_for, expected_goals_against, power_play_opportunities, power_play_goals, "
            + "penalty_kill_opportunities, penalty_kill_goals_against, faceoffs_won, faceoffs_lost, hits, blocks, "
            + "penalty_minutes, power_play_shots, penalty_kill_shots_against) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try {
            PreparedStatement statement = writeStatement(sql);
            for (TeamGameStats stat : result.teamStats()) {
                statement.setLong(1, result.gameId()); statement.setLong(2, stat.teamId());
                statement.setInt(3, stat.goalsFor()); statement.setInt(4, stat.goalsAgainst());
                statement.setInt(5, stat.attempts()); statement.setInt(6, stat.shots());
                statement.setDouble(7, stat.expectedGoalsFor()); statement.setDouble(8, stat.expectedGoalsAgainst());
                statement.setInt(9, stat.powerPlayOpportunities()); statement.setInt(10, stat.powerPlayGoals());
                statement.setInt(11, stat.penaltyKillOpportunities()); statement.setInt(12, stat.penaltyKillGoalsAgainst());
                statement.setInt(13, stat.faceoffsWon()); statement.setInt(14, stat.faceoffsLost());
                statement.setInt(15, stat.hits()); statement.setInt(16, stat.blocks());
                statement.setInt(17, stat.penaltyMinutes());
                statement.setInt(18, stat.components().powerPlayShots());
                statement.setInt(19, stat.components().penaltyKillShotsAgainst()); statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException e) {
            throw new StorageException("failed to save team game stats", e);
        }
    }

    @Override
    public void saveThreeStars(GameResult result) {
        execute("DELETE FROM game_three_stars WHERE game_id = ?", result.gameId());
        String sql = "INSERT INTO game_three_stars VALUES (?, ?, ?, ?, ?)";
        try {
            PreparedStatement statement = writeStatement(sql);
            for (ThreeStar star : result.summary().threeStars()) {
                statement.setLong(1, result.gameId()); statement.setInt(2, star.star());
                statement.setLong(3, star.playerId()); statement.setInt(4, star.goalie() ? 1 : 0);
                statement.setDouble(5, star.score()); statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException e) {
            throw new StorageException("failed to save game three stars", e);
        }
    }

    @Override
    public Optional<GameRecord> findGame(long gameId) {
        String sql = "SELECT * FROM games WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, gameId);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) return Optional.empty();
                return Optional.of(new GameRecord(row.getLong("id"), LocalDate.parse(row.getString("game_date")),
                    row.getLong("home_team_id"), row.getLong("away_team_id"), row.getInt("home_goals"),
                    row.getInt("away_goals"), row.getInt("went_to_overtime") != 0,
                    row.getInt("went_to_shootout") != 0, row.getInt("shootout_home_goals"),
                    row.getInt("shootout_away_goals")));
            }
        } catch (SQLException e) {
            throw new StorageException("failed to find game", e);
        }
    }

    @Override
    public List<GoalEvent> findGoalEvents(long gameId) {
        String sql = """
            SELECT sequence, period, seconds_remaining, scoring_team_id, scorer_id,
                primary_assist_id, secondary_assist_id, strength, shot_type, shot_location,
                overtime, empty_net, game_winning, game_tying, go_ahead
            FROM goal_events WHERE game_id=? ORDER BY sequence
            """;
        List<GoalEvent> goals = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, gameId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    long primary = rows.getLong("primary_assist_id");
                    java.util.OptionalLong primaryId = rows.wasNull() ? java.util.OptionalLong.empty() : java.util.OptionalLong.of(primary);
                    long secondary = rows.getLong("secondary_assist_id");
                    java.util.OptionalLong secondaryId = rows.wasNull() ? java.util.OptionalLong.empty() : java.util.OptionalLong.of(secondary);
                    goals.add(new GoalEvent(gameId, rows.getInt("sequence"), rows.getInt("period"),
                        rows.getInt("seconds_remaining"), rows.getLong("scoring_team_id"), rows.getLong("scorer_id"),
                        primaryId, secondaryId, com.hockeysim.engine.sim.Strength.valueOf(rows.getString("strength")),
                        rows.getString("shot_type"), rows.getString("shot_location"),
                        rows.getInt("overtime") != 0, rows.getInt("empty_net") != 0,
                        rows.getInt("game_winning") != 0, rows.getInt("game_tying") != 0,
                        rows.getInt("go_ahead") != 0));
                }
            }
        } catch (SQLException e) { throw new StorageException("failed to load game scoring summary", e); }
        return List.copyOf(goals);
    }

    @Override
    public List<ThreeStarRecord> findThreeStars(long gameId) {
        String sql = "SELECT star, player_id, goalie, score FROM game_three_stars WHERE game_id=? ORDER BY star";
        List<ThreeStarRecord> stars = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, gameId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) stars.add(new ThreeStarRecord(rows.getInt("star"), rows.getLong("player_id"),
                    rows.getInt("goalie") != 0, rows.getDouble("score")));
            }
        } catch (SQLException e) { throw new StorageException("failed to load game three stars", e); }
        return List.copyOf(stars);
    }

    @Override
    public List<GameRecord> findSeason(int season) {
        String sql = """
            SELECT g.id, g.game_date, g.home_team_id, g.away_team_id, g.home_goals, g.away_goals,
                g.went_to_overtime, g.went_to_shootout, g.shootout_home_goals, g.shootout_away_goals
            FROM games g JOIN schedule_games s ON s.id = g.id
            WHERE s.season = ? AND s.phase='REGULAR_SEASON' ORDER BY g.game_date, g.id
            """;
        List<GameRecord> games = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) games.add(readGame(rows));
            }
        } catch (SQLException e) {
            throw new StorageException("failed to load season games", e);
        }
        return List.copyOf(games);
    }

    @Override
    public List<GameRecord> findAllSeasonResults(int season) {
        String sql = """
            SELECT g.id, g.game_date, g.home_team_id, g.away_team_id, g.home_goals, g.away_goals,
                g.went_to_overtime, g.went_to_shootout, g.shootout_home_goals, g.shootout_away_goals
            FROM games g JOIN schedule_games s ON s.id=g.id
            WHERE s.season=? ORDER BY g.game_date, g.id
            """;
        List<GameRecord> games = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) games.add(readGame(rows));
            }
        } catch (SQLException e) { throw new StorageException("failed to load season game results", e); }
        return List.copyOf(games);
    }

    public SeasonReportTotals aggregateSeasonReport(int season) {
        String sql = """
            SELECT
              (SELECT COUNT(*) FROM games g JOIN schedule_games q ON q.id=g.id WHERE q.season=? AND q.phase='REGULAR_SEASON') games,
              (SELECT COALESCE(SUM(g.home_goals+g.away_goals),0) FROM games g JOIN schedule_games q ON q.id=g.id WHERE q.season=? AND q.phase='REGULAR_SEASON') goals,
              (SELECT COALESCE(SUM(t.shots),0) FROM team_game_stats t JOIN schedule_games q ON q.id=t.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON') shots,
              (SELECT COALESCE(SUM(t.power_play_opportunities),0) FROM team_game_stats t JOIN schedule_games q ON q.id=t.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON') pp_ops,
              (SELECT COALESCE(SUM(t.power_play_goals),0) FROM team_game_stats t JOIN schedule_games q ON q.id=t.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON') pp_goals,
              (SELECT COUNT(*) FROM games g JOIN schedule_games q ON q.id=g.id WHERE q.season=? AND q.phase='REGULAR_SEASON' AND g.went_to_overtime=1) ot_games,
              (SELECT COUNT(*) FROM games g JOIN schedule_games q ON q.id=g.id WHERE q.season=? AND q.phase='REGULAR_SEASON' AND g.went_to_shootout=1) so_games,
              (SELECT COALESCE(SUM(s.empty_net_goals),0) FROM skater_game_stats s JOIN schedule_games q ON q.id=s.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON') en_goals,
              (SELECT COUNT(*) FROM rebound_events r JOIN schedule_games q ON q.id=r.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON') rebounds,
              (SELECT COALESCE(SUM(s.shots_against),0) FROM goalie_game_stats s JOIN schedule_games q ON q.id=s.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON') goalie_shots,
              (SELECT COALESCE(SUM(s.saves),0) FROM goalie_game_stats s JOIN schedule_games q ON q.id=s.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON') goalie_saves
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 1; i <= 11; i++) statement.setInt(i, season);
            try (ResultSet row = statement.executeQuery()) {
                row.next();
                return new SeasonReportTotals(row.getLong("games"), row.getLong("goals"), row.getLong("shots"),
                    row.getLong("pp_ops"), row.getLong("pp_goals"), row.getLong("ot_games"),
                    row.getLong("so_games"), row.getLong("en_goals"), row.getLong("rebounds"),
                    row.getLong("goalie_shots"), row.getLong("goalie_saves"));
            }
        } catch (SQLException e) { throw new StorageException("failed to aggregate season report totals", e); }
    }

    public String seasonResultDigest(int season) {
        List<String> tables = List.of("games", "goal_events", "rebound_events", "injury_events",
            "team_game_stats", "skater_game_stats", "goalie_game_stats", "game_three_stars");
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            for (String table : tables) {
                String gameColumn = table.equals("games") ? "id" : "game_id";
                String sql = "SELECT * FROM \"" + table + "\" WHERE \"" + gameColumn
                    + "\" IN (SELECT id FROM schedule_games WHERE season=? AND phase='REGULAR_SEASON') ORDER BY rowid";
                digest.update(table.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.setInt(1, season);
                    try (ResultSet rows = statement.executeQuery()) {
                        int columns = rows.getMetaData().getColumnCount();
                        while (rows.next()) {
                            for (int column = 1; column <= columns; column++) {
                                String value = rows.getString(column);
                                digest.update(value == null ? (byte) 0 : (byte) 1);
                                if (value != null) digest.update(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                                digest.update((byte) 0);
                            }
                        }
                    }
                }
            }
            return java.util.HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException | SQLException e) {
            throw new StorageException("failed to digest persisted season results", e);
        }
    }

    @Override public List<GameRecord> findSeasonByPhase(int season, String phase) {
        String sql = "SELECT g.id, g.game_date, g.home_team_id, g.away_team_id, g.home_goals, g.away_goals, "
            + "g.went_to_overtime, g.went_to_shootout, g.shootout_home_goals, g.shootout_away_goals "
            + "FROM games g JOIN schedule_games s ON s.id=g.id WHERE s.season=? AND s.phase=? ORDER BY g.game_date, g.id";
        List<GameRecord> records = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season); statement.setString(2, phase);
            try (ResultSet rows = statement.executeQuery()) { while (rows.next()) records.add(readGame(rows)); }
        } catch (SQLException e) { throw new StorageException("failed to load season games by phase", e); }
        return List.copyOf(records);
    }

    @Override public List<ShortLineupRecord> findShortLineups(int season) {
        String sql = """
            WITH sides AS (
              SELECT g.id game_id, g.game_date, g.home_team_id team_id, q.season
              FROM games g JOIN schedule_games q ON q.id=g.id
              UNION ALL
              SELECT g.id game_id, g.game_date, g.away_team_id team_id, q.season
              FROM games g JOIN schedule_games q ON q.id=g.id
            ), skaters AS (
              SELECT game_id, team_id, COUNT(DISTINCT player_id) skater_count
              FROM skater_game_stats GROUP BY game_id, team_id
            ), goalies AS (
              SELECT game_id, team_id, COUNT(DISTINCT player_id) goalie_count
              FROM goalie_game_stats GROUP BY game_id, team_id
            )
            SELECT sides.game_id, sides.game_date, sides.team_id,
              COALESCE(skaters.skater_count, 0) skater_count,
              COALESCE(goalies.goalie_count, 0) goalie_count
            FROM sides
            LEFT JOIN skaters ON skaters.game_id=sides.game_id AND skaters.team_id=sides.team_id
            LEFT JOIN goalies ON goalies.game_id=sides.game_id AND goalies.team_id=sides.team_id
            WHERE sides.season=? AND (COALESCE(skaters.skater_count, 0)<18 OR COALESCE(goalies.goalie_count, 0)<2)
            ORDER BY sides.game_date, sides.game_id, sides.team_id
            """;
        List<ShortLineupRecord> records = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) records.add(new ShortLineupRecord(rows.getLong("game_id"),
                    LocalDate.parse(rows.getString("game_date")), rows.getLong("team_id"),
                    rows.getInt("skater_count"), rows.getInt("goalie_count")));
            }
        } catch (SQLException e) { throw new StorageException("failed to load short lineups", e); }
        return List.copyOf(records);
    }

    @Override
    public List<GoalieStartRecord> findGoalieStarts(int season, LocalDate fromInclusive, LocalDate toExclusive) {
        if (fromInclusive == null || toExclusive == null || toExclusive.isBefore(fromInclusive)) {
            throw new IllegalArgumentException("invalid goalie start history window");
        }
        String sql = """
              SELECT s.player_id, s.team_id, g.game_date
            FROM goalie_game_stats s JOIN games g ON g.id = s.game_id
            JOIN schedule_games q ON q.id = s.game_id
            WHERE q.season = ? AND s.started = 1 AND g.game_date >= ? AND g.game_date < ?
            ORDER BY g.game_date, s.game_id, s.player_id
            """;
        List<GoalieStartRecord> starts = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season); statement.setString(2, fromInclusive.toString());
            statement.setString(3, toExclusive.toString());
            try (ResultSet rows = statement.executeQuery()) {
                  while (rows.next()) starts.add(new GoalieStartRecord(rows.getLong("player_id"),
                      LocalDate.parse(rows.getString("game_date")), rows.getLong("team_id")));
            }
        } catch (SQLException e) {
            throw new StorageException("failed to load goalie starts", e);
        }
        return List.copyOf(starts);
    }

    @Override
    public List<GoalieSeasonLeaderRecord> findTopGoalieSeasonLeaders(int season, int limit) {
        if (limit < 1) throw new IllegalArgumentException("goalie leader limit must be positive");
        String sql = """
            WITH starts AS (
              SELECT s.player_id, s.team_id, g.game_date, s.saves, s.shots_against,
                LAG(g.game_date) OVER (PARTITION BY s.player_id ORDER BY g.game_date, s.game_id) previous_date
              FROM goalie_game_stats s JOIN games g ON g.id=s.game_id
              JOIN schedule_games q ON q.id=s.game_id
              WHERE q.season=? AND q.phase='REGULAR_SEASON' AND s.started=1
            )
            SELECT player_id, team_id, COUNT(*) starts,
              SUM(CASE WHEN previous_date=DATE(game_date, '-1 day') THEN 1 ELSE 0 END) back_to_back_starts,
              SUM(saves) saves, SUM(shots_against) shots_against
            FROM starts GROUP BY player_id, team_id
            ORDER BY starts DESC, player_id LIMIT ?
            """;
        List<GoalieSeasonLeaderRecord> leaders = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season); statement.setInt(2, limit);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) leaders.add(new GoalieSeasonLeaderRecord(rows.getLong("player_id"),
                    rows.getLong("team_id"), rows.getInt("starts"), rows.getInt("back_to_back_starts"),
                    rows.getLong("saves"), rows.getLong("shots_against")));
            }
        } catch (SQLException e) { throw new StorageException("failed to aggregate goalie season leaders", e); }
        return List.copyOf(leaders);
    }

    @Override
    public void saveInjuryEvents(GameResult result) {
        execute("DELETE FROM injury_events WHERE game_id = ?", result.gameId());
        String sql = "INSERT INTO injury_events (game_id, sequence, team_id, player_id, period, seconds_remaining, duration_days) VALUES (?, ?, ?, ?, ?, ?, ?)";
        try {
            PreparedStatement statement = writeStatement(sql);
            int sequence = 1;
            for (var injury : result.summary().injuries()) {
                statement.setLong(1, result.gameId()); statement.setInt(2, sequence++);
                statement.setLong(3, injury.teamId()); statement.setLong(4, injury.playerId());
                statement.setInt(5, injury.period()); statement.setInt(6, injury.secondsRemaining());
                statement.setInt(7, injury.durationDays()); statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException e) { throw new StorageException("failed to save injury events", e); }
    }

    @Override
    public List<InjuryRecord> findInjuries(int season) {
        String sql = "SELECT i.game_id, g.game_date, i.team_id, i.player_id, i.duration_days FROM injury_events i "
            + "JOIN games g ON g.id = i.game_id JOIN schedule_games q ON q.id = i.game_id "
            + "WHERE q.season = ? ORDER BY g.game_date, i.game_id, i.sequence";
        List<InjuryRecord> injuries = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) injuries.add(new InjuryRecord(rows.getLong("game_id"),
                    LocalDate.parse(rows.getString("game_date")), rows.getLong("team_id"),
                    rows.getLong("player_id"), rows.getInt("duration_days")));
            }
        } catch (SQLException e) { throw new StorageException("failed to load season injuries", e); }
        return List.copyOf(injuries);
    }

    @Override
    public List<InjuryRecord> findInjuriesForDate(int season, LocalDate date) {
        String sql = "SELECT i.game_id, g.game_date, i.team_id, i.player_id, i.duration_days FROM injury_events i "
            + "JOIN games g ON g.id=i.game_id JOIN schedule_games q ON q.id=i.game_id "
            + "WHERE q.season=? AND g.game_date=? ORDER BY i.game_id, i.sequence";
        List<InjuryRecord> injuries = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season); statement.setString(2, date.toString());
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) injuries.add(new InjuryRecord(rows.getLong("game_id"),
                    LocalDate.parse(rows.getString("game_date")), rows.getLong("team_id"),
                    rows.getLong("player_id"), rows.getInt("duration_days")));
            }
        } catch (SQLException e) { throw new StorageException("failed to load date injuries", e); }
        return List.copyOf(injuries);
    }

    private static GameRecord readGame(ResultSet row) throws SQLException {
        return new GameRecord(row.getLong("id"), LocalDate.parse(row.getString("game_date")),
            row.getLong("home_team_id"), row.getLong("away_team_id"), row.getInt("home_goals"),
            row.getInt("away_goals"), row.getInt("went_to_overtime") != 0,
            row.getInt("went_to_shootout") != 0, row.getInt("shootout_home_goals"),
            row.getInt("shootout_away_goals"));
    }

    private void execute(String sql, long gameId) {
        try {
            PreparedStatement statement = writeStatement(sql);
            statement.setLong(1, gameId); statement.executeUpdate();
        } catch (SQLException e) {
            throw new StorageException("failed to replace game child rows", e);
        }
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
