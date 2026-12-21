package com.hockeysim.engine.ops;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class PlaceholderScheduleTest {
    @Test
    void buildsEightyFourGamesPerTeamWithBalancedHomeAndAwayCounts() {
        List<Long> teams = java.util.stream.LongStream.rangeClosed(1, 32).boxed().toList();
        var games = PlaceholderSchedule.create(teams, 2026, LocalDate.of(2026, 10, 1));
        assertEquals(1344, games.size());
        Map<Long, Long> home = games.stream().collect(Collectors.groupingBy(
            game -> game.homeTeamId(), Collectors.counting()));
        Map<Long, Long> away = games.stream().collect(Collectors.groupingBy(
            game -> game.awayTeamId(), Collectors.counting()));
        for (long team : teams) {
            assertEquals(42, home.get(team));
            assertEquals(42, away.get(team));
        }
        assertEquals(games, PlaceholderSchedule.create(teams, 2026, LocalDate.of(2026, 10, 1)));
    }
}
