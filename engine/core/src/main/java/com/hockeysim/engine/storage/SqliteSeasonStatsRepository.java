package com.hockeysim.engine.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** Recomputes season totals from persisted game and player/team component rows. */
public final class SqliteSeasonStatsRepository implements SeasonStatsRepository {
    private final Connection connection;
    public SqliteSeasonStatsRepository(Connection connection) { this.connection = connection; }

    @Override public SeasonStatsTotals aggregate(int season) {
        String sql = """
            SELECT
              (SELECT COUNT(*) FROM games g JOIN schedule_games q ON q.id=g.id WHERE q.season=? AND q.phase='REGULAR_SEASON') games,
              (SELECT COALESCE(SUM(g.home_goals+g.away_goals),0) FROM games g JOIN schedule_games q ON q.id=g.id WHERE q.season=? AND q.phase='REGULAR_SEASON') game_goals,
              (SELECT COUNT(*) FROM games g JOIN schedule_games q ON q.id=g.id WHERE q.season=? AND q.phase='REGULAR_SEASON' AND g.went_to_shootout=1) shootout_games,
              (SELECT COALESCE(SUM(t.goals_for),0) FROM team_game_stats t JOIN schedule_games q ON q.id=t.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON') team_goals_for,
              (SELECT COALESCE(SUM(t.goals_against),0) FROM team_game_stats t JOIN schedule_games q ON q.id=t.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON') team_goals_against,
              (SELECT COALESCE(SUM(s.goals),0) FROM skater_game_stats s JOIN schedule_games q ON q.id=s.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON') skater_goals,
              (SELECT COUNT(*) FROM goal_events e JOIN schedule_games q ON q.id=e.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON') goal_events,
              (SELECT COALESCE(SUM(s.primary_assists+s.secondary_assists),0) FROM skater_game_stats s JOIN schedule_games q ON q.id=s.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON') assists,
              (SELECT COALESCE(SUM(s.total_toi_seconds),0) FROM skater_game_stats s JOIN schedule_games q ON q.id=s.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON') skater_toi,
              (SELECT COUNT(*) FROM goalie_game_stats s JOIN schedule_games q ON q.id=s.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON' AND s.started=1) goalie_starts,
              (SELECT COALESCE(SUM(s.wins),0) FROM goalie_game_stats s JOIN schedule_games q ON q.id=s.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON') goalie_wins,
              (SELECT COALESCE(SUM(s.losses),0) FROM goalie_game_stats s JOIN schedule_games q ON q.id=s.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON') goalie_losses,
              (SELECT COALESCE(SUM(s.overtime_losses),0) FROM goalie_game_stats s JOIN schedule_games q ON q.id=s.game_id WHERE q.season=? AND q.phase='REGULAR_SEASON') goalie_otl
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 1; i <= 13; i++) statement.setInt(i, season);
            try (ResultSet row = statement.executeQuery()) {
                row.next();
                return new SeasonStatsTotals(row.getLong("games"), row.getLong("game_goals"), row.getLong("shootout_games"),
                    row.getLong("team_goals_for"), row.getLong("team_goals_against"), row.getLong("skater_goals"),
                    row.getLong("goal_events"), row.getLong("assists"), row.getLong("skater_toi"),
                    row.getLong("goalie_starts"), row.getLong("goalie_wins"), row.getLong("goalie_losses"),
                    row.getLong("goalie_otl"));
            }
        } catch (SQLException e) { throw new StorageException("failed to aggregate season stats", e); }
    }

    @Override public ScoringAuditTotals scoringAudit(int season) {
        String sql = """
            SELECT
              (SELECT COALESCE(SUM(t.power_play_goals),0) FROM team_game_stats t JOIN schedule_games q ON q.id=t.game_id WHERE q.season=?) team_pp,
              (SELECT COUNT(*) FROM goal_events e JOIN schedule_games q ON q.id=e.game_id WHERE q.season=? AND e.strength='POWER_PLAY') event_pp,
              (SELECT COALESCE(SUM(s.power_play_goals),0) FROM skater_game_stats s JOIN schedule_games q ON q.id=s.game_id WHERE q.season=?) player_pp,
              (SELECT COALESCE(SUM((e.primary_assist_id IS NOT NULL)+(e.secondary_assist_id IS NOT NULL)),0) FROM goal_events e JOIN schedule_games q ON q.id=e.game_id WHERE q.season=? AND e.strength='POWER_PLAY') event_pp_assists,
              (SELECT COALESCE(SUM(s.power_play_assists),0) FROM skater_game_stats s JOIN schedule_games q ON q.id=s.game_id WHERE q.season=?) player_pp_assists,
              (SELECT COUNT(*) FROM goal_events e JOIN schedule_games q ON q.id=e.game_id WHERE q.season=? AND e.strength='SHORT_HANDED') event_sh,
              (SELECT COALESCE(SUM(s.short_handed_goals),0) FROM skater_game_stats s JOIN schedule_games q ON q.id=s.game_id WHERE q.season=?) player_sh,
              (SELECT COALESCE(SUM((e.primary_assist_id IS NOT NULL)+(e.secondary_assist_id IS NOT NULL)),0) FROM goal_events e JOIN schedule_games q ON q.id=e.game_id WHERE q.season=? AND e.strength='SHORT_HANDED') event_sh_assists,
              (SELECT COALESCE(SUM(s.short_handed_assists),0) FROM skater_game_stats s JOIN schedule_games q ON q.id=s.game_id WHERE q.season=?) player_sh_assists,
              (SELECT COUNT(*) FROM goal_events e JOIN schedule_games q ON q.id=e.game_id WHERE q.season=? AND e.strength='EVEN_STRENGTH') even_goals,
              (SELECT COUNT(*) FROM goal_events e JOIN schedule_games q ON q.id=e.game_id WHERE q.season=? AND e.strength='EMPTY_NET') empty_net,
              (SELECT COALESCE(SUM(s.plus_minus),0) FROM skater_game_stats s JOIN schedule_games q ON q.id=s.game_id WHERE q.season=?) plus_minus
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 1; i <= 12; i++) statement.setInt(i, season);
            try (ResultSet row = statement.executeQuery()) {
                row.next();
                return new ScoringAuditTotals(row.getLong("team_pp"), row.getLong("event_pp"), row.getLong("player_pp"),
                    row.getLong("event_pp_assists"), row.getLong("player_pp_assists"), row.getLong("event_sh"),
                    row.getLong("player_sh"), row.getLong("event_sh_assists"), row.getLong("player_sh_assists"),
                    row.getLong("even_goals"), row.getLong("empty_net"), row.getLong("plus_minus"));
            }
        } catch (SQLException e) { throw new StorageException("failed to aggregate scoring audit", e); }
    }
}
