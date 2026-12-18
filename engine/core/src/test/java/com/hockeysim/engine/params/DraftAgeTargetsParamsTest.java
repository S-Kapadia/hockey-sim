package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

class DraftAgeTargetsParamsTest {

    @Test
    void loadsTheRealFile() throws Exception {
        TomlParseResult toml = Toml.parse(
            java.nio.file.Path.of(System.getProperty("paramsDir"), "authored/draft_age_targets.toml"));
        DraftAgeTargetsParams params = DraftAgeTargetsParams.fromToml(toml);

        assertEquals(46, params.slot("rest_of_top_10").ovrAt18Min());
        assertEquals(99, params.slot("generational").projectedPotentialMax());
        assertEquals(4.0, params.growthPerYearMin());
    }

    @Test
    void rejectsAMissingSlot() {
        TomlParseResult toml = Toml.parse("growth_per_year_min = 4\ngrowth_per_year_max = 6\n");
        assertThrows(ParamsException.class, () -> DraftAgeTargetsParams.fromToml(toml));
    }

    @Test
    void rejectsWrongTypeForGrowthPerYearMin() {
        TomlParseResult toml = Toml.parse("growth_per_year_min = \"not_a_number\"\ngrowth_per_year_max = 6\n");
        assertThrows(ParamsException.class, () -> DraftAgeTargetsParams.fromToml(toml));
    }

    @Test
    void rejectsWrongTypeForGrowthPerYearMax() {
        TomlParseResult toml = Toml.parse("growth_per_year_min = 4\ngrowth_per_year_max = [1, 2, 3]\n");
        assertThrows(ParamsException.class, () -> DraftAgeTargetsParams.fromToml(toml));
    }

    @Test
    void rejectsWrongTypeForSlotTable() {
        TomlParseResult toml = Toml.parse(
            "growth_per_year_min = 4\n" +
            "growth_per_year_max = 6\n" +
            "generational = \"not_a_table\"\n" +
            "[top_3]\n" +
            "ovr_at_18_min = 55\n" +
            "ovr_at_18_max = 65\n" +
            "projected_potential_min = 85\n" +
            "projected_potential_max = 95\n" +
            "[rest_of_top_10]\n" +
            "ovr_at_18_min = 46\n" +
            "ovr_at_18_max = 55\n" +
            "projected_potential_min = 78\n" +
            "projected_potential_max = 88\n" +
            "[late_1st]\n" +
            "ovr_at_18_min = 40\n" +
            "ovr_at_18_max = 48\n" +
            "projected_potential_min = 70\n" +
            "projected_potential_max = 80\n" +
            "[round_2]\n" +
            "ovr_at_18_min = 35\n" +
            "ovr_at_18_max = 43\n" +
            "projected_potential_min = 62\n" +
            "projected_potential_max = 72\n" +
            "[rounds_3_to_5]\n" +
            "ovr_at_18_min = 30\n" +
            "ovr_at_18_max = 38\n" +
            "projected_potential_min = 55\n" +
            "projected_potential_max = 66\n" +
            "[rounds_6_to_7]\n" +
            "ovr_at_18_min = 25\n" +
            "ovr_at_18_max = 32\n" +
            "projected_potential_min = 48\n" +
            "projected_potential_max = 58\n"
        );
        assertThrows(ParamsException.class, () -> DraftAgeTargetsParams.fromToml(toml));
    }

    @Test
    void rejectsWrongTypeForSlotField() {
        TomlParseResult toml = Toml.parse(
            "growth_per_year_min = 4\n" +
            "growth_per_year_max = 6\n" +
            "[generational]\n" +
            "ovr_at_18_min = \"not_an_int\"\n" +
            "ovr_at_18_max = 78\n" +
            "projected_potential_min = 92\n" +
            "projected_potential_max = 99\n" +
            "[top_3]\n" +
            "ovr_at_18_min = 55\n" +
            "ovr_at_18_max = 65\n" +
            "projected_potential_min = 85\n" +
            "projected_potential_max = 95\n" +
            "[rest_of_top_10]\n" +
            "ovr_at_18_min = 46\n" +
            "ovr_at_18_max = 55\n" +
            "projected_potential_min = 78\n" +
            "projected_potential_max = 88\n" +
            "[late_1st]\n" +
            "ovr_at_18_min = 40\n" +
            "ovr_at_18_max = 48\n" +
            "projected_potential_min = 70\n" +
            "projected_potential_max = 80\n" +
            "[round_2]\n" +
            "ovr_at_18_min = 35\n" +
            "ovr_at_18_max = 43\n" +
            "projected_potential_min = 62\n" +
            "projected_potential_max = 72\n" +
            "[rounds_3_to_5]\n" +
            "ovr_at_18_min = 30\n" +
            "ovr_at_18_max = 38\n" +
            "projected_potential_min = 55\n" +
            "projected_potential_max = 66\n" +
            "[rounds_6_to_7]\n" +
            "ovr_at_18_min = 25\n" +
            "ovr_at_18_max = 32\n" +
            "projected_potential_min = 48\n" +
            "projected_potential_max = 58\n"
        );
        assertThrows(ParamsException.class, () -> DraftAgeTargetsParams.fromToml(toml));
    }
}
