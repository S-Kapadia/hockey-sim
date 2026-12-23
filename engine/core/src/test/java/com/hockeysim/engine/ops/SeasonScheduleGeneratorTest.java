package com.hockeysim.engine.ops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.rng.RngStreams;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SeasonScheduleGeneratorTest {
    @Test
    void buildsCompleteBalancedRealCalendarScheduleAndRepeatsByteIdentically() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir"))).seasonSchedule();
        var generator = new SeasonScheduleGenerator();
        var teams = alignedTeams();

        List<com.hockeysim.engine.storage.ScheduleGameRecord> first = generator.generate(teams, 2026, params,
            new RngStreams(88123));
        List<com.hockeysim.engine.storage.ScheduleGameRecord> second = generator.generate(teams, 2026, params,
            new RngStreams(88123));

        assertEquals(first, second);
        assertEquals(1_344, first.size());
        assertEquals(LocalDate.of(2026, 9, 29), SeasonScheduleGenerator.seasonStart(2026, params));
        assertEquals(LocalDate.of(2027, 4, 10), first.getLast().date());
        assertEquals(84, first.stream().map(com.hockeysim.engine.storage.ScheduleGameRecord::date).distinct().count());
        var byTeam = new HashMap<Long, List<com.hockeysim.engine.storage.ScheduleGameRecord>>();
        for (var game : first) {
            byTeam.computeIfAbsent(game.homeTeamId(), ignored -> new ArrayList<>()).add(game);
            byTeam.computeIfAbsent(game.awayTeamId(), ignored -> new ArrayList<>()).add(game);
        }
        for (var teamGames : byTeam.values()) {
            assertEquals(84, teamGames.size());
            long b2b = 0;
            List<LocalDate> dates = teamGames.stream().map(com.hockeysim.engine.storage.ScheduleGameRecord::date)
                .distinct().sorted().toList();
            for (int i = 1; i < dates.size(); i++) if (ChronoUnit.DAYS.between(dates.get(i - 1), dates.get(i)) == 1) b2b++;
            assertEquals(14, b2b);
        }
        assertTrue(first.stream().allMatch(game -> game.date().getMonthValue() != 12
            || game.date().getDayOfMonth() < 23 || game.date().getDayOfMonth() > 25));
        assertTrue(first.stream().allMatch(game -> game.date().isBefore(LocalDate.of(2027, 2, 4))
            || game.date().isAfter(LocalDate.of(2027, 2, 7))));
        assertTrue(first.stream().allMatch(game -> game.startSlot().equals("afternoon") || game.startSlot().equals("evening")));
    }

    private static List<SeasonTeam> alignedTeams() {
        List<SeasonTeam> teams = new ArrayList<>();
        long id = 1;
        for (String conference : List.of("East", "West")) {
            for (String division : List.of("A", "B")) {
                for (int index = 0; index < 8; index++) teams.add(new SeasonTeam(id++, conference, division));
            }
        }
        return teams.stream().sorted(Comparator.comparingLong(SeasonTeam::id)).toList();
    }
}
