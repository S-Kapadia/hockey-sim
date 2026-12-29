package com.hockeysim.engine.params;

import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;
import org.tomlj.TomlTable;

public record GamePlayParams(
        double attemptOffenceCoefficient,
        double attemptDefenceCoefficient,
        double matchupStrength,
        double attemptVolumeMultiplier,
        double teamGamePaceSigma,
        double shooterRatingReference,
        double goalieZoneRatingReference,
        double defenceRatingReference,
        double overtimeAttemptMultiplier,
        double goalLogitBias,
        double powerPlayGoalLogitBias,
        double penaltyRateMultiplier,
        double shooterSelectionG,
        double shooterHighEndScale,
        double assistPlaymakingWeight,
        double goalieBackupStartProbability,
        double blockedTilt,
        double accuracyTilt,
        double dangerTierTilt,
        double goalShooterCoefficient,
        double goalShooterHighEndCoefficient,
        double goalieCoefficient,
        double goalDefenceCoefficient,
        double penaltyDisciplineCoefficient,
        double penaltyPhysicalCoefficient,
        double agitatorOpponentRateMultiplier,
        double shootoutShooterCoefficient,
        double shootoutGoalieCoefficient,
        double dAssistShareFactor,
        double defaultDefenderAttemptShare,
        double defaultBlockedShare,
        double defaultMissedShare,
        double defaultShotAttemptsPer60,
        double defaultDangerTierShare,
        List<Double> defaultGoalRatesByDangerTier,
        double reboundControlTilt,
        double defaultReboundRateAfterSave,
        double goalieFormSpread,
        double goalieFormDrift,
        double faceoffRatingCoefficient,
        double faceoffPossessionTilt,
        double penaltyCoincidentalShare,
        int emptyNetPullSeconds,
        double injuryHazardPer60,
        double defaultAssistedGoalShare,
        double defaultFaceoffsPerGame,
        double defaultFaceoffOffensiveZoneShare,
        double defaultPenaltiesPer60,
        double defaultPpOpportunitiesPerTeamGame,
        double defaultPpConversionRate,
        double defaultFightsPerGame,
        double defaultEmptyNetAttemptsPer60,
        double defaultEmptyNetGoalRate,
        double defaultTakeawayPer60,
        double defaultHitPer60,
        double defaultGiveawayPer60,
        double defaultBlockedShotPer60,
        double defaultDPrimaryAssistShare,
        double defaultDSecondaryAssistShare,
        double powerPlayDSecondaryAssistOddsMultiplier,
        Map<String, Double> defaultPenaltyTypeMix,
        double powerPlayTopPairShare,
        double homeIceShotVolumeBias,
        double homeIceGoalLogitBias,
        double hitPhysicalCoefficient) {

    public GamePlayParams {
        defaultGoalRatesByDangerTier = List.copyOf(defaultGoalRatesByDangerTier);
        defaultPenaltyTypeMix = Map.copyOf(defaultPenaltyTypeMix);
    }

    public static GamePlayParams fromToml(TomlParseResult toml) {
        return new GamePlayParams(
            require(toml, "attempt_offence_coefficient", 0, 5),
            require(toml, "attempt_defence_coefficient", 0, 5),
            require(toml, "matchup_strength", 0, 5),
            require(toml, "attempt_volume_multiplier", 0.1, 3),
            require(toml, "team_game_pace_sigma", 0, 1),
            require(toml, "shooter_rating_reference", 0, 100),
            require(toml, "goalie_zone_rating_reference", 0, 100),
            require(toml, "defence_rating_reference", 0, 100),
            require(toml, "overtime_attempt_multiplier", 0.1, 5),
            require(toml, "goal_logit_bias", -2, 2),
            require(toml, "power_play_goal_logit_bias", -2, 2),
            require(toml, "penalty_rate_multiplier", 0.1, 3),
            require(toml, "shooter_selection_g", 0, 5),
            require(toml, "shooter_high_end_scale", 0, 2),
            require(toml, "assist_playmaking_weight", 0, 2),
            require(toml, "goalie_backup_start_probability", 0, 1),
            require(toml, "blocked_tilt", 0, 5),
            require(toml, "accuracy_tilt", 0, 5),
            require(toml, "danger_tier_tilt", 0, 5),
            require(toml, "goal_shooter_coefficient", 0, 5),
            require(toml, "goal_shooter_high_end_coefficient", 0, 5),
            require(toml, "goalie_coefficient", 0, 5),
            require(toml, "goal_defence_coefficient", 0, 5),
            require(toml, "penalty_discipline_coefficient", -5, 5),
            require(toml, "penalty_physical_coefficient", -5, 5),
            require(toml, "agitator_opponent_rate_multiplier", 0, 5),
            require(toml, "shootout_shooter_coefficient", 0, 5),
            require(toml, "shootout_goalie_coefficient", 0, 5),
            require(toml, "d_assist_share_factor", 0, 5),
            require(toml, "default_defender_attempt_share", 0, 1),
            require(toml, "default_blocked_share", 0, 1),
            require(toml, "default_missed_share", 0, 1),
            require(toml, "default_shot_attempts_per_60", 0, 300),
            require(toml, "default_danger_tier_share", 0, 1),
            requireList(toml, "default_goal_rates_by_danger_tier"),
            require(toml, "rebound_control_tilt", 0, 5),
            require(toml, "default_rebound_rate_after_save", 0, 1),
            require(toml, "goalie_form_spread", 0, 5),
            require(toml, "goalie_form_drift", 0, 1),
            require(toml, "faceoff_rating_coefficient", 0, 5),
            require(toml, "faceoff_possession_tilt", 0, 1),
            require(toml, "penalty_coincidental_share", 0, 1),
            requireInt(toml, "empty_net_pull_seconds", 1, 600),
            require(toml, "injury_hazard_per_60", 0, 1),
            require(toml, "default_assisted_goal_share", 0, 1),
            require(toml, "default_faceoffs_per_game", 0, 200),
            require(toml, "default_faceoff_offensive_zone_share", 0, 1),
            require(toml, "default_penalties_per_60", 0, 20),
            require(toml, "default_pp_opportunities_per_team_game", 0, 20),
            require(toml, "default_pp_conversion_rate", 0, 1),
            require(toml, "default_fights_per_game", 0, 20),
            require(toml, "default_empty_net_attempts_per_60", 0, 500),
            require(toml, "default_empty_net_goal_rate", 0, 1),
            require(toml, "default_takeaway_per_60", 0, 100),
            require(toml, "default_hit_per_60", 0, 100),
            require(toml, "default_giveaway_per_60", 0, 100),
            require(toml, "default_blocked_shot_per_60", 0, 100),
            require(toml, "default_d_primary_assist_share", 0, 1),
            require(toml, "default_d_secondary_assist_share", 0, 1),
            require(toml, "power_play_d_secondary_assist_odds_multiplier", 1, 5),
            requirePenaltyTypeMix(toml),
            require(toml, "power_play_top_pair_share", 0, 1),
            require(toml, "home_ice_shot_volume_bias", -0.5, 0.5),
            require(toml, "home_ice_goal_logit_bias", -2, 2),
            require(toml, "hit_physical_coefficient", 0, 5));
    }

    private static int requireInt(TomlParseResult toml, String key, int min, int max) {
        final Long value;
        try {
            value = toml.getLong(key);
        } catch (RuntimeException e) {
            throw new ParamsException("gameplay: '" + key + "' has the wrong type (expected an integer)", e);
        }
        if (value == null || value < min || value > max) {
            throw new ParamsException("gameplay: '" + key + "' must be in [" + min + ", " + max + "], got " + value);
        }
        return value.intValue();
    }

    private static double require(TomlParseResult toml, String key, double min, double max) {
        final Double value;
        try {
            value = toml.getDouble(key);
        } catch (RuntimeException e) {
            throw new ParamsException("gameplay: '" + key + "' has the wrong type (expected a number)", e);
        }
        if (value == null) {
            throw new ParamsException("gameplay: missing required key '" + key + "'");
        }
        if (!Double.isFinite(value) || value < min || value > max) {
            throw new ParamsException("gameplay: '" + key + "' must be in [" + min + ", " + max + "], got " + value);
        }
        return value;
    }

    private static List<Double> requireList(TomlParseResult toml, String key) {
        TomlArray values;
        try {
            values = toml.getArray(key);
        } catch (RuntimeException e) {
            throw new ParamsException("gameplay: '" + key + "' has the wrong type (expected a number list)", e);
        }
        if (values == null || values.size() != 5) {
            throw new ParamsException("gameplay: '" + key + "' must contain five danger-tier values");
        }
        java.util.ArrayList<Double> result = new java.util.ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            Double value;
            try {
                value = values.getDouble(i);
            } catch (RuntimeException e) {
                throw new ParamsException("gameplay: '" + key + "' values must be probabilities", e);
            }
            if (value == null || !Double.isFinite(value) || value < 0 || value > 1) {
                throw new ParamsException("gameplay: '" + key + "' values must be probabilities");
            }
            result.add(value);
        }
        return List.copyOf(result);
    }

    private static Map<String, Double> requirePenaltyTypeMix(TomlParseResult toml) {
        TomlTable table = toml.getTable("default_penalty_type_mix");
        if (table == null) throw new ParamsException("gameplay: missing 'default_penalty_type_mix'");
        Map<String, Double> values = new LinkedHashMap<>();
        for (String key : table.keySet().stream().sorted().toList()) {
            Double value = table.getDouble(key);
            if (value == null || !Double.isFinite(value) || value < 0 || value > 1) {
                throw new ParamsException("gameplay: default penalty type share is invalid for " + key);
            }
            values.put(key, value);
        }
        double total = values.values().stream().mapToDouble(Double::doubleValue).sum();
        if (values.isEmpty() || Math.abs(total - 1.0) > 0.01) {
            throw new ParamsException("gameplay: default penalty type shares must sum to 1");
        }
        return Map.copyOf(values);
    }
}
