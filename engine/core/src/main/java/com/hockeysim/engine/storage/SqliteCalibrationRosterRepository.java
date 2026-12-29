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

    @Override public List<CalibrationRosterPlayer> findAll() { return query("WHERE rs.player_id IS NOT NULL", null); }

    @Override public List<CalibrationRosterPlayer> findAllPlayerRatings() { return query("", null); }

    private List<CalibrationRosterPlayer> query(String filter, Long teamId) {
        String sql = """
            SELECT p.id player_id, COALESCE(rs.team_id, 0) team_id, p.primary_position position,
                p.secondary_position, p.secondary_position_familiarity, p.first_name, p.last_name,
                COALESCE(t.abbrev, 'FA') team_abbrev, pa.dominant, pa.secondary,
                CASE WHEN p.primary_position='G' THEN COALESCE(gr.ovr, 30) ELSE COALESCE(sr.ovr, 25) END ovr,
                COALESCE(sr.shot_generation, 70) shot_generation,
                COALESCE(sr.wrist_shot_accuracy, 70) wrist_accuracy,
                COALESCE(sr.playmaking, 70) playmaking, COALESCE(sr.faceoffs, 70) faceoffs,
                COALESCE(sr.shot_suppression, 70) defensive_rating,
                COALESCE(sr.transition, 70) transition_rating,
                COALESCE(sr.shot_blocking_composite, 70) shot_blocking_rating,
                (COALESCE(sr.strength,70)+COALESCE(sr.body_checking,70)+COALESCE(sr.fighting,70))/3.0 physical_rating,
                COALESCE(sr.poise,70) discipline_rating,
                (COALESCE(gr.glove_high,70)+COALESCE(gr.glove_low,70)+COALESCE(gr.blocker_high,70)
                 +COALESCE(gr.blocker_low,70)+COALESCE(gr.five_hole,70))/5.0 goalie_zone_average,
                COALESCE(gr.glove_high,70) glove_high, COALESCE(gr.glove_low,70) glove_low,
                COALESCE(gr.blocker_high,70) blocker_high, COALESCE(gr.blocker_low,70) blocker_low,
                COALESCE(gr.five_hole,70) five_hole
            FROM players p LEFT JOIN roster_slots rs ON rs.player_id=p.id
            LEFT JOIN teams t ON t.id=rs.team_id
            LEFT JOIN player_archetypes pa ON pa.player_id=p.id AND pa.season=(SELECT MAX(a.season) FROM player_archetypes a WHERE a.player_id=p.id)
            LEFT JOIN skater_ratings sr ON sr.player_id=p.id AND sr.season=(SELECT MAX(s.season) FROM skater_ratings s WHERE s.player_id=p.id)
                AND sr.snapshot_point='PRESEASON'
            LEFT JOIN goalie_ratings gr ON gr.player_id=p.id AND gr.season=(SELECT MAX(g.season) FROM goalie_ratings g WHERE g.player_id=p.id)
                AND gr.snapshot_point='PRESEASON'
            """ + filter + " ORDER BY rs.team_id, p.primary_position, ovr DESC, p.id";
        List<CalibrationRosterPlayer> players = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            if (teamId != null) statement.setLong(1, teamId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    String position = rows.getString("position");
                    int ovr = rows.getInt("ovr");
                    String tier = position.equals("G") ? com.hockeysim.engine.model.GoalieTier.fromOvr(ovr).name()
                        : com.hockeysim.engine.model.SkaterTier.fromOvr(ovr).name();
                    String dominant = rows.getString("dominant"), secondary = rows.getString("secondary");
                    String archetype = dominant == null ? "" : secondary == null ? dominant : dominant + "/" + secondary;
                    players.add(new CalibrationRosterPlayer(rows.getLong("player_id"), rows.getLong("team_id"),
                        position, ovr, rows.getInt("shot_generation"), rows.getInt("wrist_accuracy"),
                        rows.getInt("defensive_rating"), rows.getDouble("goalie_zone_average"), rows.getDouble("playmaking"),
                        rows.getDouble("faceoffs"), rows.getString("first_name"), rows.getString("last_name"),
                        rows.getString("team_abbrev"), tier, archetype, rows.getDouble("glove_high"),
                        rows.getDouble("glove_low"), rows.getDouble("blocker_high"), rows.getDouble("blocker_low"),
                        rows.getDouble("five_hole"), rows.getString("secondary_position"),
                        rows.getDouble("secondary_position_familiarity"), rows.getDouble("physical_rating"),
                        rows.getDouble("discipline_rating"), rows.getDouble("transition_rating"),
                        rows.getDouble("shot_blocking_rating")));
                }
            }
        } catch (SQLException e) { throw new StorageException("failed to load calibration rosters", e); }
        return List.copyOf(players);
    }
}
