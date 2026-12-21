package com.hockeysim.engine.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Read-only roster/rating projection for calibration runs. */
public final class SqliteCalibrationRosterRepository implements CalibrationRosterRepository {
    private final Connection connection;

    public SqliteCalibrationRosterRepository(Connection connection) { this.connection = connection; }

    @Override public List<CalibrationRosterPlayer> findByTeam(long teamId) {
        return query("WHERE rs.team_id = ?", teamId);
    }

    @Override public List<CalibrationRosterPlayer> findAll() { return query("", null); }

    private List<CalibrationRosterPlayer> query(String filter, Long teamId) {
        String sql = """
            SELECT p.id player_id, rs.team_id, p.primary_position position,
                COALESCE(sr.ovr, gr.ovr) ovr, COALESCE(sr.shot_generation, 70) shot_generation,
                COALESCE(sr.wrist_shot_accuracy, 70) wrist_accuracy,
                COALESCE(sr.shot_suppression, 70) defensive_rating,
                (COALESCE(gr.glove_high,70)+COALESCE(gr.glove_low,70)+COALESCE(gr.blocker_high,70)
                 +COALESCE(gr.blocker_low,70)+COALESCE(gr.five_hole,70))/5.0 goalie_zone_average
            FROM roster_slots rs JOIN players p ON p.id=rs.player_id
            LEFT JOIN skater_ratings sr ON sr.player_id=p.id AND sr.season=(SELECT MAX(s.season) FROM skater_ratings s WHERE s.player_id=p.id)
                AND sr.snapshot_point='PRESEASON'
            LEFT JOIN goalie_ratings gr ON gr.player_id=p.id AND gr.season=(SELECT MAX(g.season) FROM goalie_ratings g WHERE g.player_id=p.id)
                AND gr.snapshot_point='PRESEASON'
            """ + filter + " ORDER BY rs.team_id, p.primary_position, ovr DESC, p.id";
        List<CalibrationRosterPlayer> players = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            if (teamId != null) statement.setLong(1, teamId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) players.add(new CalibrationRosterPlayer(rows.getLong("player_id"), rows.getLong("team_id"),
                    rows.getString("position"), rows.getInt("ovr"), rows.getInt("shot_generation"),
                    rows.getInt("wrist_accuracy"), rows.getInt("defensive_rating"), rows.getDouble("goalie_zone_average")));
            }
        } catch (SQLException e) { throw new StorageException("failed to load calibration rosters", e); }
        return List.copyOf(players);
    }
}
