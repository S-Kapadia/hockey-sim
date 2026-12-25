package com.hockeysim.engine.storage;

import com.hockeysim.engine.model.ArchetypeBlend;
import com.hockeysim.engine.model.Ceilings;
import com.hockeysim.engine.model.GeneratedPlayer;
import com.hockeysim.engine.model.GoalieComposites;
import com.hockeysim.engine.model.GoalieRatings;
import com.hockeysim.engine.model.GoalieTendencies;
import com.hockeysim.engine.model.Ovr;
import com.hockeysim.engine.model.Position;
import com.hockeysim.engine.model.SkaterComposites;
import com.hockeysim.engine.model.SkaterRatings;
import com.hockeysim.engine.model.SkaterTendencies;
import com.hockeysim.engine.model.Traits;
import com.hockeysim.engine.params.CompositeWeightsParams;
import com.hockeysim.engine.params.OvrWeightsParams;
import java.sql.PreparedStatement;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Optional;

public final class SqlitePlayerRepository implements PlayerRepository {
    private static final String SNAPSHOT_POINT = "PRESEASON";

    private final Connection connection;

    public SqlitePlayerRepository(Connection connection) {
        this.connection = connection;
    }

    @Override
    public long save(
            GeneratedPlayer player, int season, CompositeWeightsParams compositeWeights, OvrWeightsParams ovrWeights) {
        try {
            long playerId = insertPlayer(player);
            if (player.ratings() instanceof SkaterRatings skater) {
                insertSkaterRatings(playerId, season, skater, compositeWeights, ovrWeights, player.identity().primaryPosition());
            } else if (player.ratings() instanceof GoalieRatings goalie) {
                insertGoalieRatings(playerId, season, goalie, player.identity().heightCm(), player.traits().consistency(),
                    compositeWeights, ovrWeights);
            }
            insertArchetype(playerId, season, player.archetypeBlend());
            insertTraits(playerId, season, player.traits());
            if (player.skaterTendencies() != null) {
                insertSkaterTendencies(playerId, season, player.skaterTendencies());
            }
            if (player.goalieTendencies() != null) {
                insertGoalieTendencies(playerId, season, player.goalieTendencies());
            }
            insertCeilings(playerId, player.ceilings());
            insertProjection(playerId, season, player.ceilings().projectedPotentialOvr());
            return playerId;
        } catch (SQLException e) {
            throw new StorageException("failed to save generated player", e);
        }
    }

    @Override
    public Optional<PlayerProfileRecord> findProfile(long playerId, int season) {
        String sql = """
            SELECT p.id, p.first_name, p.last_name, p.nationality, p.birth_date,
                p.birthplace_city, p.birthplace_region, p.height_cm, p.weight_kg, p.handedness,
                p.primary_position, p.secondary_position, p.preferred_jersey_number,
                COALESCE(sr.ovr, gr.ovr) ovr, a.dominant, a.dominant_weight, a.secondary, a.secondary_weight
            FROM players p
            LEFT JOIN skater_ratings sr ON sr.player_id=p.id AND sr.season=? AND sr.snapshot_point='PRESEASON'
            LEFT JOIN goalie_ratings gr ON gr.player_id=p.id AND gr.season=? AND gr.snapshot_point='PRESEASON'
            LEFT JOIN player_archetypes a ON a.player_id=p.id AND a.season=? AND a.snapshot_point='PRESEASON'
            WHERE p.id=?
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, season); statement.setInt(2, season); statement.setInt(3, season);
            statement.setLong(4, playerId);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) return Optional.empty();
                int rating = row.getInt("ovr");
                Integer ovr = row.wasNull() ? null : rating;
                return Optional.of(new PlayerProfileRecord(row.getLong("id"), row.getString("first_name"),
                    row.getString("last_name"), row.getString("nationality"),
                    java.time.LocalDate.parse(row.getString("birth_date")), row.getString("birthplace_city"),
                    row.getString("birthplace_region"), row.getInt("height_cm"), row.getInt("weight_kg"),
                    row.getString("handedness"), row.getString("primary_position"), row.getString("secondary_position"),
                    row.getInt("preferred_jersey_number"), ovr, row.getString("dominant"),
                    row.getDouble("dominant_weight"), row.getString("secondary"), row.getDouble("secondary_weight")));
            }
        } catch (SQLException e) {
            throw new StorageException("failed to load player profile", e);
        }
    }

    private long insertPlayer(GeneratedPlayer player) throws SQLException {
        var identity = player.identity();
        String sql = """
            INSERT INTO players (
                first_name, last_name, nationality, birth_date, birthplace_city, birthplace_region,
                height_cm, weight_kg, handedness, primary_position, secondary_position,
                secondary_position_familiarity, preferred_jersey_number, is_udfa, draft_year, draft_round,
                draft_overall_pick)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, identity.firstName());
            statement.setString(2, identity.lastName());
            statement.setString(3, identity.nationality());
            statement.setString(4, identity.birthDate().toString());
            statement.setString(5, identity.birthplaceCity());
            statement.setString(6, identity.birthplaceRegion());
            statement.setInt(7, identity.heightCm());
            statement.setInt(8, identity.weightKg());
            statement.setString(9, identity.handedness().name());
            statement.setString(10, identity.primaryPosition().name());
            statement.setString(11, identity.secondaryPosition() == null ? null : identity.secondaryPosition().name());
            statement.setDouble(12, identity.secondaryPositionFamiliarity());
            statement.setInt(13, identity.preferredJerseyNumber());
            statement.setInt(14, player.draftInfo().udfa() ? 1 : 0);
            setNullableInt(statement, 15, player.draftInfo().draftYear());
            setNullableInt(statement, 16, player.draftInfo().round());
            setNullableInt(statement, 17, player.draftInfo().overallPick());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    private void insertSkaterRatings(
            long playerId, int season, SkaterRatings r, CompositeWeightsParams compositeWeights,
            OvrWeightsParams ovrWeights, Position position) throws SQLException {
        SkaterComposites c = SkaterComposites.from(r, compositeWeights);
        int ovr = Ovr.forSkater(position, c, ovrWeights);
        String sql = """
            INSERT INTO skater_ratings (
                player_id, season, snapshot_point, top_speed, acceleration, agility, balance, stamina,
                stickhandling, puck_protection, hand_eye, passing_accuracy, vision, wrist_shot_accuracy, release,
                slap_shot_power, slap_shot_accuracy, offensive_awareness, defensive_positioning, poise,
                stick_checking, shot_blocking, gap_control, strength, body_checking, fighting, faceoffs,
                transition, shot_generation, finishing, playmaking, shot_suppression, shot_blocking_composite,
                physical_composite, possession, ovr)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int i = 1;
            statement.setLong(i++, playerId);
            statement.setInt(i++, season);
            statement.setString(i++, SNAPSHOT_POINT);
            statement.setInt(i++, r.topSpeed()); statement.setInt(i++, r.acceleration());
            statement.setInt(i++, r.agility()); statement.setInt(i++, r.balance()); statement.setInt(i++, r.stamina());
            statement.setInt(i++, r.stickhandling()); statement.setInt(i++, r.puckProtection());
            statement.setInt(i++, r.handEye()); statement.setInt(i++, r.passingAccuracy()); statement.setInt(i++, r.vision());
            statement.setInt(i++, r.wristShotAccuracy()); statement.setInt(i++, r.release());
            statement.setInt(i++, r.slapShotPower()); statement.setInt(i++, r.slapShotAccuracy());
            statement.setInt(i++, r.offensiveAwareness()); statement.setInt(i++, r.defensivePositioning());
            statement.setInt(i++, r.poise()); statement.setInt(i++, r.stickChecking());
            statement.setInt(i++, r.shotBlocking()); statement.setInt(i++, r.gapControl());
            statement.setInt(i++, r.strength()); statement.setInt(i++, r.bodyChecking());
            statement.setInt(i++, r.fighting()); statement.setInt(i++, r.faceoffs());
            statement.setInt(i++, c.transition()); statement.setInt(i++, c.shotGeneration());
            statement.setInt(i++, c.finishing()); statement.setInt(i++, c.playmaking());
            statement.setInt(i++, c.shotSuppression()); statement.setInt(i++, c.shotBlocking());
            statement.setInt(i++, c.physical()); statement.setInt(i++, c.possession());
            statement.setInt(i, ovr);
            statement.executeUpdate();
        }
    }

    private void insertGoalieRatings(
            long playerId, int season, GoalieRatings r, int heightCm, int consistencyTrait,
            CompositeWeightsParams compositeWeights, OvrWeightsParams ovrWeights) throws SQLException {
        GoalieComposites c = GoalieComposites.from(r, heightCm, consistencyTrait, compositeWeights);
        int ovr = Ovr.forGoalie(c, ovrWeights);
        String sql = """
            INSERT INTO goalie_ratings (
                player_id, season, snapshot_point, angles, tracking, glove_high, glove_low, blocker_high,
                blocker_low, five_hole, lateral_movement, recovery, rebound_control, puck_handling, breakaways,
                stamina, poise, high_danger_saving, perimeter_saving, rebound_control_composite,
                breakaway_composite, puck_play, workload, composure, ovr)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int i = 1;
            statement.setLong(i++, playerId); statement.setInt(i++, season); statement.setString(i++, SNAPSHOT_POINT);
            statement.setInt(i++, r.angles()); statement.setInt(i++, r.tracking());
            statement.setInt(i++, r.gloveHigh()); statement.setInt(i++, r.gloveLow());
            statement.setInt(i++, r.blockerHigh()); statement.setInt(i++, r.blockerLow()); statement.setInt(i++, r.fiveHole());
            statement.setInt(i++, r.lateralMovement()); statement.setInt(i++, r.recovery());
            statement.setInt(i++, r.reboundControl()); statement.setInt(i++, r.puckHandling());
            statement.setInt(i++, r.breakaways()); statement.setInt(i++, r.stamina()); statement.setInt(i++, r.poise());
            statement.setInt(i++, c.highDangerSaving()); statement.setInt(i++, c.perimeterSaving());
            statement.setInt(i++, c.reboundControl()); statement.setInt(i++, c.breakaway());
            statement.setInt(i++, c.puckPlay()); statement.setInt(i++, c.workload()); statement.setInt(i++, c.composure());
            statement.setInt(i, ovr);
            statement.executeUpdate();
        }
    }

    private void insertArchetype(long playerId, int season, ArchetypeBlend blend)
            throws SQLException {
        String sql = """
            INSERT INTO player_archetypes (player_id, season, snapshot_point, dominant, dominant_weight, secondary, secondary_weight)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, playerId);
            statement.setInt(2, season);
            statement.setString(3, SNAPSHOT_POINT);
            statement.setString(4, blend.dominant().label());
            statement.setDouble(5, blend.dominantWeight());
            statement.setString(6, blend.secondary() == null ? null : blend.secondary().label());
            statement.setDouble(7, blend.secondaryWeight());
            statement.executeUpdate();
        }
    }

    private void insertTraits(long playerId, int season, Traits t) throws SQLException {
        String sql = """
            INSERT INTO player_traits (
                player_id, season, snapshot_point, clutch, consistency, injury_prone, leadership, work_ethic,
                temperament, adaptability, loyalty, greed, spotlight_comfort)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, playerId); statement.setInt(2, season); statement.setString(3, SNAPSHOT_POINT);
            statement.setInt(4, t.clutch()); statement.setInt(5, t.consistency()); statement.setInt(6, t.injuryProne());
            statement.setInt(7, t.leadership()); statement.setInt(8, t.workEthic()); statement.setInt(9, t.temperament());
            statement.setInt(10, t.adaptability()); statement.setInt(11, t.loyalty()); statement.setInt(12, t.greed());
            statement.setInt(13, t.spotlightComfort());
            statement.executeUpdate();
        }
    }

    private void insertSkaterTendencies(long playerId, int season, SkaterTendencies t)
            throws SQLException {
        String sql = """
            INSERT INTO skater_tendencies (player_id, season, snapshot_point, shoot_vs_pass, activation, physical_play)
            VALUES (?, ?, ?, ?, ?, ?)
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, playerId); statement.setInt(2, season); statement.setString(3, SNAPSHOT_POINT);
            statement.setDouble(4, t.shootVsPass()); statement.setDouble(5, t.activation()); statement.setDouble(6, t.physicalPlay());
            statement.executeUpdate();
        }
    }

    private void insertGoalieTendencies(long playerId, int season, GoalieTendencies t)
            throws SQLException {
        String sql = """
            INSERT INTO goalie_tendencies (player_id, season, snapshot_point, depth, puck_playing)
            VALUES (?, ?, ?, ?, ?)
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, playerId); statement.setInt(2, season); statement.setString(3, SNAPSHOT_POINT);
            statement.setDouble(4, t.depth()); statement.setDouble(5, t.puckPlaying());
            statement.executeUpdate();
        }
    }

    private void insertCeilings(long playerId, Ceilings c) throws SQLException {
        String sql = """
            INSERT INTO player_ceilings (
                player_id, skating, puck_skills, playmaking, shooting, hockey_sense, defending, physical, faceoffs,
                bloom_timing)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, playerId);
            statement.setInt(2, c.skating()); statement.setInt(3, c.puckSkills()); statement.setInt(4, c.playmaking());
            statement.setInt(5, c.shooting()); statement.setInt(6, c.hockeySense()); statement.setInt(7, c.defending());
            statement.setInt(8, c.physical()); statement.setInt(9, c.faceoffs());
            setNullableInt(statement, 10, c.bloomTiming());
            statement.executeUpdate();
        }
    }

    private void insertProjection(long playerId, int season, int projectedPotentialOvr) throws SQLException {
        String sql = "INSERT INTO player_projections (player_id, season, projected_potential_ovr) VALUES (?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, playerId);
            statement.setInt(2, season);
            statement.setInt(3, projectedPotentialOvr);
            statement.executeUpdate();
        }
    }

    private void setNullableInt(PreparedStatement statement, int index, Integer value) throws SQLException {
        if (value == null) {
            statement.setNull(index, java.sql.Types.INTEGER);
        } else {
            statement.setInt(index, value);
        }
    }
}
