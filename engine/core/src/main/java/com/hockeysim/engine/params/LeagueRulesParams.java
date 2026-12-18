package com.hockeysim.engine.params;

import org.tomlj.TomlParseResult;

public record LeagueRulesParams(
        int numTeams,
        int regularSeasonGames,
        int prospectPoolHardCap,
        int combinedContractLimit,
        int rfaUfaAgeThreshold,
        int rfaUfaSeasonsThreshold,
        double maxContractAavPctOfCap,
        int activeRosterForwards,
        int activeRosterDefensemen,
        int activeRosterGoalies) {

    public static LeagueRulesParams fromToml(TomlParseResult toml) {
        return new LeagueRulesParams(
            requireInt(toml, "num_teams", 1, 100),
            requireInt(toml, "regular_season_games", 1, 200),
            requireInt(toml, "prospect_pool_hard_cap", 1, 100),
            requireInt(toml, "combined_contract_limit", 1, 100),
            requireInt(toml, "rfa_ufa_age_threshold", 18, 50),
            requireInt(toml, "rfa_ufa_seasons_threshold", 1, 20),
            requireDouble(toml, "max_contract_aav_pct_of_cap", 0.0, 1.0),
            requireInt(toml, "active_roster_forwards", 1, 30),
            requireInt(toml, "active_roster_defensemen", 1, 30),
            requireInt(toml, "active_roster_goalies", 1, 10));
    }

    private static int requireInt(TomlParseResult toml, String key, int min, int max) {
        Long value = getLongChecked(toml, key);
        if (value == null) {
            throw new ParamsException("league_rules: missing required key '" + key + "'");
        }
        if (value < min || value > max) {
            throw new ParamsException(
                "league_rules: '" + key + "' must be between " + min + " and " + max + ", got " + value);
        }
        return value.intValue();
    }

    private static double requireDouble(TomlParseResult toml, String key, double min, double max) {
        Double value = getDoubleChecked(toml, key);
        if (value == null) {
            throw new ParamsException("league_rules: missing required key '" + key + "'");
        }
        if (value < min || value > max) {
            throw new ParamsException(
                "league_rules: '" + key + "' must be between " + min + " and " + max + ", got " + value);
        }
        return value;
    }

    // tomlj's typed getters throw a RuntimeException (not ParamsException) when
    // a key exists but holds the wrong TOML type (e.g. a string where a number
    // is expected) -- wrap that so every params failure, type or value, is a
    // ParamsException.
    private static Long getLongChecked(TomlParseResult toml, String key) {
        try {
            return toml.getLong(key);
        } catch (RuntimeException e) {
            throw new ParamsException("league_rules: '" + key + "' has the wrong type (expected an integer)", e);
        }
    }

    private static Double getDoubleChecked(TomlParseResult toml, String key) {
        try {
            return toml.getDouble(key);
        } catch (RuntimeException e) {
            throw new ParamsException("league_rules: '" + key + "' has the wrong type (expected a number)", e);
        }
    }
}
