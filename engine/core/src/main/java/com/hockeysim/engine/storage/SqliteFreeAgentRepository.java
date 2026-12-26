package com.hockeysim.engine.storage;

import com.hockeysim.engine.model.RosterStatus;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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
              AND NOT EXISTS (SELECT 1 FROM emergency_signings e
                  WHERE e.player_id=p.id AND NOT EXISTS (SELECT 1 FROM emergency_signing_returns r
                      WHERE r.player_id=e.player_id AND r.season=e.season AND r.signed_date=e.signed_date))
            ORDER BY COALESCE(sr.ovr, gr.ovr) DESC, p.id
            """;
        List<FreeAgentRecord> records = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql); ResultSet rows = statement.executeQuery()) {
            while (rows.next()) records.add(new FreeAgentRecord(rows.getLong("id"), rows.getString("primary_position"), rows.getInt("ovr")));
        } catch (SQLException e) { throw new StorageException("failed to load eligible free agents", e); }
        return List.copyOf(records);
    }

    @Override public void signEmergency(int season, long teamId, long playerId, LocalDate date) {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT team_id FROM roster_slots WHERE player_id=? LIMIT 1")) {
            statement.setLong(1, playerId);
            try (ResultSet row = statement.executeQuery()) {
                if (row.next()) throw new StorageException("cannot sign an already-rostered player: " + playerId, null);
            }
        } catch (SQLException e) { throw new StorageException("failed to verify free agent roster status", e); }
        assignNextFreeJerseyNumber(teamId, playerId);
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

    private void assignNextFreeJerseyNumber(long teamId, long playerId) {
        String sql = "SELECT p.id, p.preferred_jersey_number FROM players p WHERE p.id=? OR p.id IN "
            + "(SELECT player_id FROM roster_slots WHERE team_id=? AND roster_status='ACTIVE') ORDER BY p.id";
        java.util.Set<Integer> claimed = new java.util.HashSet<>();
        int incoming = -1;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, playerId); statement.setLong(2, teamId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    if (rows.getLong("id") == playerId) incoming = rows.getInt("preferred_jersey_number");
                    else claimed.add(rows.getInt("preferred_jersey_number"));
                }
            }
        } catch (SQLException e) { throw new StorageException("failed to read team jersey numbers", e); }
        if (incoming < 0) throw new StorageException("signed free agent has no player row", null);
        if (!claimed.contains(incoming)) return;
        int nextFree = 1;
        while (claimed.contains(nextFree) && nextFree <= 99) nextFree++;
        if (nextFree > 99) throw new StorageException("team has no free jersey number for signing", null);
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE players SET preferred_jersey_number=? WHERE id=?")) {
            statement.setInt(1, nextFree); statement.setLong(2, playerId); statement.executeUpdate();
        } catch (SQLException e) { throw new StorageException("failed to assign a free jersey number", e); }
    }

    @Override public void releaseEmergency(int season, long teamId, long playerId, LocalDate date) {
        String signedDate = null;
        try (PreparedStatement find = connection.prepareStatement("SELECT e.signed_date FROM emergency_signings e WHERE e.season=? AND e.team_id=? AND e.player_id=? AND NOT EXISTS (SELECT 1 FROM emergency_signing_returns r WHERE r.player_id=e.player_id AND r.season=e.season AND r.signed_date=e.signed_date) ORDER BY e.signed_date LIMIT 1")) {
            find.setInt(1, season); find.setLong(2, teamId); find.setLong(3, playerId);
            try (ResultSet row = find.executeQuery()) { if (row.next()) signedDate = row.getString(1); }
        } catch (SQLException e) { throw new StorageException("failed to find active emergency signing", e); }
        if (signedDate == null) return;
        try (PreparedStatement insert = connection.prepareStatement("INSERT INTO emergency_signing_returns (player_id, team_id, season, signed_date, returned_date) VALUES (?, ?, ?, ?, ?)");
             PreparedStatement remove = connection.prepareStatement("DELETE FROM roster_slots WHERE team_id=? AND player_id=?");
             PreparedStatement add = connection.prepareStatement("INSERT OR IGNORE INTO free_agent_pool (player_id) SELECT ? WHERE NOT EXISTS (SELECT 1 FROM roster_slots WHERE player_id=?)")) {
            insert.setLong(1, playerId); insert.setLong(2, teamId); insert.setInt(3, season); insert.setString(4, signedDate); insert.setString(5, date.toString()); insert.executeUpdate();
            remove.setLong(1, teamId); remove.setLong(2, playerId); remove.executeUpdate();
            add.setLong(1, playerId); add.setLong(2, playerId); add.executeUpdate();
        } catch (SQLException e) { throw new StorageException("failed to return emergency free agent", e); }
    }

    @Override public boolean isEmergencySigning(int season, long teamId, long playerId) {
        try (PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM emergency_signings e WHERE e.season=? AND e.team_id=? AND e.player_id=? AND NOT EXISTS (SELECT 1 FROM emergency_signing_returns r WHERE r.season=e.season AND r.player_id=e.player_id AND r.signed_date=e.signed_date)")) {
            statement.setInt(1, season); statement.setLong(2, teamId); statement.setLong(3, playerId);
            try (ResultSet row = statement.executeQuery()) { return row.next(); }
        } catch (SQLException e) { throw new StorageException("failed to find emergency signing", e); }
    }

    @Override public java.util.Set<Long> findActiveEmergencySignings(int season) {
        String sql = "SELECT e.player_id FROM emergency_signings e WHERE e.season=? AND NOT EXISTS "
            + "(SELECT 1 FROM emergency_signing_returns r WHERE r.player_id=e.player_id "
            + "AND r.season=e.season AND r.signed_date=e.signed_date) ORDER BY e.player_id";
        java.util.Set<Long> result = new java.util.TreeSet<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(rows.getLong("player_id"));
            }
        } catch (SQLException e) { throw new StorageException("failed to load active emergency signings", e); }
        return java.util.Collections.unmodifiableSet(result);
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

    @Override public java.util.Map<Long, Integer> peakRosterSizesByTeam(int season) {
        String sql = """
            WITH base AS (
              SELECT t.id team_id, COUNT(r.player_id) roster_count
              FROM teams t LEFT JOIN roster_slots r ON r.team_id=t.id
                AND NOT EXISTS (SELECT 1 FROM emergency_signings e
                  WHERE e.player_id=r.player_id AND e.team_id=r.team_id AND e.season=?)
              GROUP BY t.id
            ), events AS (
              SELECT team_id, signed_date event_date, 1 delta, 1 event_order
                FROM emergency_signings WHERE season=?
              UNION ALL
              SELECT team_id, returned_date event_date, -1 delta, 0 event_order
                FROM emergency_signing_returns WHERE season=?
            ), running AS (
              SELECT team_id, event_date, event_order,
                SUM(delta) OVER (PARTITION BY team_id ORDER BY event_date, event_order
                  ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) delta_total
              FROM events
            )
            SELECT b.team_id, COALESCE(MAX(b.roster_count+r.delta_total), b.roster_count) peak
            FROM base b LEFT JOIN running r ON r.team_id=b.team_id
            GROUP BY b.team_id ORDER BY b.team_id
            """;
        Map<Long, Integer> result = new java.util.TreeMap<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season); statement.setInt(2, season); statement.setInt(3, season);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.put(rows.getLong("team_id"), rows.getInt("peak"));
            }
        } catch (SQLException e) { throw new StorageException("failed to aggregate peak roster sizes", e); }
        return java.util.Map.copyOf(result);
    }
}
