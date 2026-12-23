package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.tomlj.Toml;

class SeasonScheduleParamsTest {
    @Test
    void authoredWindowsResolveAcrossCalendarYearsAndOnlyGameBlocksAreReturned() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir"))).seasonSchedule();

        assertEquals(LocalDate.of(2026, 9, 29).plusDays(193), LocalDate.of(2027, 4, 10));
        var blocked = params.blockedGameRanges(LocalDate.of(2026, 9, 29));
        assertEquals(2, blocked.size());
        assertTrue(blocked.stream().anyMatch(range -> range.name().equals("holiday_break")
            && range.start().equals(LocalDate.of(2026, 12, 23)) && range.end().equals(LocalDate.of(2026, 12, 25))));
        assertTrue(blocked.stream().anyMatch(range -> range.name().equals("midseason_break")
            && range.start().equals(LocalDate.of(2027, 2, 4)) && range.end().equals(LocalDate.of(2027, 2, 7))));
        assertFalse(blocked.stream().anyMatch(range -> range.name().equals("olympic_break")));
        assertFalse(blocked.stream().anyMatch(range -> range.name().equals("wjc_event")));
        assertEquals(LocalDate.of(2027, 1, 5), params.dateWindows().stream()
            .filter(window -> window.name().equals("wjc_event")).findFirst().orElseThrow()
            .resolve(LocalDate.of(2026, 9, 29)).end());
    }

    @Test
    void exposesAuthoredWeekdayAndStartSlotTargetsInStableOrder() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir"))).seasonSchedule();

        assertEquals(7, params.weekdayGameShares().size());
        assertEquals(0.22, params.weekdayGameShares().get(DayOfWeek.SATURDAY));
        assertEquals(0.18, params.startSlotShares().get("afternoon"));
        assertEquals(0.82, params.startSlotShares().get("evening"));
        assertEquals(0.03, params.weekdayShareTolerance());
        assertEquals(0.80, params.backupStartProbabilityOnBackToBack());
        assertEquals(4, params.goalieWorkloadStarts());
        assertEquals(6, params.goalieWorkloadWindowDays());
        assertEquals(55, params.targetTopStarterStartsMin());
        assertEquals(65, params.targetTopStarterStartsMax());
    }

    @Test
    void rejectsBackToBackHardLimitAboveAuthoredRule() throws Exception {
        Path file = Path.of(System.getProperty("paramsDir"), "authored", "season_schedule.toml");
        String contents = java.nio.file.Files.readString(file).replace("back_to_back_hard_max_per_team = 18",
            "back_to_back_hard_max_per_team = 19");
        var parsed = Toml.parse(contents);

        assertThrows(ParamsException.class, () -> SeasonScheduleParams.fromToml(parsed));
    }
}
