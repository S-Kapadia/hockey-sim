package com.hockeysim.engine.params;

import java.util.List;
import org.tomlj.TomlArray;
import org.tomlj.TomlParseResult;

public record GamePlayParams(
        double alpha,
        double shooterSelectionG,
        double blockedTilt,
        double accuracyTilt,
        double dangerTierTilt,
        double goalShooterCoefficient,
        double goalieCoefficient,
        double goalDefenceCoefficient,
        double penaltyDisciplineCoefficient,
        double penaltyPhysicalCoefficient,
        double agitatorOpponentRateMultiplier,
        double shootoutShooterCoefficient,
        double shootoutGoalieCoefficient,
        double defaultDefenderAttemptShare,
        double defaultBlockedShare,
        double defaultMissedShare,
        double defaultShotAttemptsPer60,
        double defaultDangerTierShare,
        List<Double> defaultGoalRatesByDangerTier,
        double reboundControlTilt,
        double defaultReboundRateAfterSave,
        double goalieFormSpread,
        double goalieFormDrift) {

    public GamePlayParams {
        defaultGoalRatesByDangerTier = List.copyOf(defaultGoalRatesByDangerTier);
    }

    public static GamePlayParams fromToml(TomlParseResult toml) {
        return new GamePlayParams(
            require(toml, "alpha", 0, 5),
            require(toml, "shooter_selection_g", 0, 5),
            require(toml, "blocked_tilt", 0, 5),
            require(toml, "accuracy_tilt", 0, 5),
            require(toml, "danger_tier_tilt", 0, 5),
            require(toml, "goal_shooter_coefficient", 0, 5),
            require(toml, "goalie_coefficient", 0, 5),
            require(toml, "goal_defence_coefficient", 0, 5),
            require(toml, "penalty_discipline_coefficient", -5, 5),
            require(toml, "penalty_physical_coefficient", -5, 5),
            require(toml, "agitator_opponent_rate_multiplier", 0, 5),
            require(toml, "shootout_shooter_coefficient", 0, 5),
            require(toml, "shootout_goalie_coefficient", 0, 5),
            require(toml, "default_defender_attempt_share", 0, 1),
            require(toml, "default_blocked_share", 0, 1),
            require(toml, "default_missed_share", 0, 1),
            require(toml, "default_shot_attempts_per_60", 0, 300),
            require(toml, "default_danger_tier_share", 0, 1),
            requireList(toml, "default_goal_rates_by_danger_tier"),
            require(toml, "rebound_control_tilt", 0, 5),
            require(toml, "default_rebound_rate_after_save", 0, 1),
            require(toml, "goalie_form_spread", 0, 5),
            require(toml, "goalie_form_drift", 0, 1));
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
}
