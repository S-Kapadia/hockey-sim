package com.hockeysim.engine.params;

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
        double defaultShotAttemptsPer60) {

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
            require(toml, "default_shot_attempts_per_60", 0, 300));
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
}
