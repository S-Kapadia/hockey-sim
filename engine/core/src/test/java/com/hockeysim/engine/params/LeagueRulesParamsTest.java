package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

class LeagueRulesParamsTest {

    @Test
    void loadsTheRealAuthoredLeagueRules() throws IOException {
        Path file = Path.of(System.getProperty("paramsDir"), "authored", "league_rules.toml");

        TomlParseResult toml = Toml.parse(file);
        LeagueRulesParams rules = LeagueRulesParams.fromToml(toml);

        assertEquals(32, rules.numTeams());
        assertEquals(84, rules.regularSeasonGames());
        assertEquals(30, rules.prospectPoolHardCap());
        assertEquals(0.20, rules.maxContractAavPctOfCap());
        assertEquals(14, rules.activeRosterForwards());
        assertEquals(7, rules.activeRosterDefensemen());
        assertEquals(2, rules.activeRosterGoalies());
    }

    @Test
    void missingKeyFailsFast() throws URISyntaxException, IOException {
        Path file = Path.of(getClass().getResource("/params/league_rules_missing_key.toml").toURI());

        TomlParseResult toml = Toml.parse(file);
        ParamsException exception = assertThrows(ParamsException.class, () -> LeagueRulesParams.fromToml(toml));

        assertTrue(exception.getMessage().contains("regular_season_games"));
    }

    @Test
    void outOfRangeValueFailsFast() throws URISyntaxException, IOException {
        Path file = Path.of(getClass().getResource("/params/league_rules_invalid_range.toml").toURI());

        TomlParseResult toml = Toml.parse(file);
        ParamsException exception = assertThrows(ParamsException.class, () -> LeagueRulesParams.fromToml(toml));

        assertTrue(exception.getMessage().contains("max_contract_aav_pct_of_cap"));
    }

    @Test
    void wrongTypeFailsFastWithAParamsException() throws URISyntaxException, IOException {
        Path file = Path.of(getClass().getResource("/params/league_rules_wrong_type.toml").toURI());

        TomlParseResult toml = Toml.parse(file);
        ParamsException exception = assertThrows(ParamsException.class, () -> LeagueRulesParams.fromToml(toml));

        assertTrue(exception.getMessage().contains("num_teams"));
    }
}
