package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BaseRatesParamsTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void loadsTheRealFittedBaseRates() throws IOException {
        Path file = Path.of(System.getProperty("paramsDir"), "fitted", "base_rates.json");
        JsonNode root = mapper.readTree(file.toFile());

        BaseRatesParams params = BaseRatesParams.fromJson(root);

        assertTrue(params.shotAttemptsPer60().containsKey("5v4/tied"));
        BaseRatesParams.RateEntry entry = params.shotAttemptsPer60().get("5v4/tied");
        assertTrue(entry.central() > 0);
        assertTrue(entry.range().isPresent());
        assertTrue(entry.range().get().low() <= entry.central() && entry.central() <= entry.range().get().high());
        assertEquals(6.87681, params.calibrationTargets().get("team_game_spread/shots/standard_deviation").central(), 1e-5);
        assertEquals(0.67122, params.calibrationTargets().get("three_v_three_overtime/scoring_rate_per_overtime").central(), 1e-5);
        assertEquals(140.87, params.calibrationTargets().get(
            "production_concentration/league_mean_points_per_84_games/1st").central(), 1e-5);
    }

    @Test
    void missingStatesAndMissingRangeMatchTheKnownLowSampleGameStates() throws IOException {
        Path file = Path.of(System.getProperty("paramsDir"), "fitted", "base_rates.json");
        JsonNode root = mapper.readTree(file.toFile());

        BaseRatesParams params = BaseRatesParams.fromJson(root);

        assertEquals(Set.of("3v3/leading", "3v3/trailing"), params.missingStates());
        assertEquals(Set.of("empty_net/tied", "empty_net/trailing"), params.missingRange());
        assertTrue(params.shotAttemptsPer60().get("empty_net/tied").range().isEmpty());
        assertTrue(params.shotAttemptsPer60().get("empty_net/tied").central() > 0);
    }

    @Test
    void missingFieldFailsFast() throws URISyntaxException, IOException {
        Path file = Path.of(getClass().getResource("/params/base_rates_missing_field.json").toURI());
        JsonNode root = mapper.readTree(file.toFile());

        ParamsException exception = assertThrows(ParamsException.class, () -> BaseRatesParams.fromJson(root));

        assertTrue(exception.getMessage().contains("'n'"));
    }

    @Test
    void centralOutsideRangeFailsFast() throws URISyntaxException, IOException {
        Path file = Path.of(getClass().getResource("/params/base_rates_invalid_range.json").toURI());
        JsonNode root = mapper.readTree(file.toFile());

        ParamsException exception = assertThrows(ParamsException.class, () -> BaseRatesParams.fromJson(root));

        assertTrue(exception.getMessage().contains("outside its range"));
    }

    @Test
    void rangePresentButCentralNullFailsFast() throws URISyntaxException, IOException {
        Path file = Path.of(getClass().getResource("/params/base_rates_central_null_range_present.json").toURI());
        JsonNode root = mapper.readTree(file.toFile());

        ParamsException exception = assertThrows(ParamsException.class, () -> BaseRatesParams.fromJson(root));

        assertTrue(exception.getMessage().contains("5v5/tied"));
    }
}
