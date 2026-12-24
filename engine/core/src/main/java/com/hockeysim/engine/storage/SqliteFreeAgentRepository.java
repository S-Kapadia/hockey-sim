package com.hockeysim.engine.storage;

import com.hockeysim.engine.model.RosterStatus;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class SqliteFreeAgentRepository implements FreeAgentRepository {
    private final Connection connection;
    public SqliteFreeAgentRepository(Connection connection) { this.connection = connection; }

    @Override public void add(long playerId) {
        try (PreparedStatement statement = connection.prepareStatement("INSERT INTO free_agent_pool (player_id) VALUES (?)")) {
            statement.setLong(1, playerId); statement.executeUpdate();
        } catch (SQLException e) { throw new StorageException("failed to add free agent", e); }
    }

    @Override public List<FreeAgentRecord> findEligible() {
        String sql = """
            SELECT p.id, p.primary_position, COALESCE(sr.ovr, gr.ovr) ovr
            FROM free_agent_pool f JOIN players p ON p.id=f.player_id
            LEFT JOIN skater_ratings sr ON sr.player_id=p.id AND sr.snapshot_point='PRESEASON'
                AND sr.season=(SELECT MAX(s.season) FROM skater_ratings s WHERE s.player_id=p.id)
            LEFT JOIN goalie_ratings gr ON gr.player_id=p.id AND gr.snapshot_point='PRESEASON'
                AND gr.season=(SELECT MAX(g.season) FROM goalie_ratings g WHERE g.player_id=p.id)
            WHERE p.draft_year IS NULL
              AND NOT EXISTS (SELECT 1 FROM roster_slots r WHERE r.player_id=p.id)
              AND NOT EXISTS (SELECT 1 FROM emergency_signings e WHERE e.player_id=p.id)
            ORDER BY COALESCE(sr.ovr, gr.ovr) DESC, p.id
            """;
        List<FreeAgentRecord> records = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql); ResultSet rows = statement.executeQuery()) {
            while (rows.next()) records.add(new FreeAgentRecord(rows.getLong("id"), rows.getString("primary_position"), rows.getInt("ovr")));
        } catch (SQLException e) { throw new StorageException("failed to load eligible free agents", e); }
        return List.copyOf(records);
    }

    @Override public void signEmergency(int season, long teamId, long playerId, LocalDate date) {
        try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO emergency_signings (player_id, team_id, season, signed_date, term_years, deal_type)
                VALUES (?, ?, ?, ?, 1, 'LEAGUE_MINIMUM')
                """); PreparedStatement remove = connection.prepareStatement("DELETE FROM free_agent_pool WHERE player_id=?")) {
            insert.setLong(1, playerId); insert.setLong(2, teamId); insert.setInt(3, season);
            insert.setString(4, date.toString()); insert.executeUpdate();
            remove.setLong(1, playerId); remove.executeUpdate();
            new SqliteRosterSlotRepository(connection).assign(teamId, playerId, RosterStatus.ACTIVE, null);
        } catch (SQLException e) { throw new StorageException("failed to sign emergency free agent", e); }
    }

    @Override public java.util.Map<Long, Integer> countEmergencySigningsByTeam(int season) {
        String sql = "SELECT team_id, COUNT(*) count FROM emergency_signings WHERE season=? GROUP BY team_id ORDER BY team_id";
        java.util.Map<Long, Integer> counts = new java.util.TreeMap<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) counts.put(rows.getLong("team_id"), rows.getInt("count"));
            }
        } catch (SQLException e) { throw new StorageException("failed to count emergency signings", e); }
        return java.util.Map.copyOf(counts);
    }
}
