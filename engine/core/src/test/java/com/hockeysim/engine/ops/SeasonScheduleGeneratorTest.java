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
        System.setProperty("hockeysim.schedule.timing", "true");

        long started = System.nanoTime();
        List<com.hockeysim.engine.storage.ScheduleGameRecord> first = generator.generate(teams, 2026, params,
            new RngStreams(88123));
        double generationMs = (System.nanoTime() - started) / 1_000_000.0;
        var executor = java.util.concurrent.Executors.newSingleThreadExecutor();
        List<com.hockeysim.engine.storage.ScheduleGameRecord> second;
        try {
            second = executor.submit(() -> generator.generate(teams, 2026, params, new RngStreams(88123))).get();
        } catch (Exception exception) {
            throw new AssertionError("background schedule generation failed", exception);
        } finally {
            executor.shutdownNow();
        }
        System.clearProperty("hockeysim.schedule.timing");

        assertEquals(first, second);
        assertEquals(1_344, first.size());
        assertEquals(LocalDate.of(2026, 9, 29), SeasonScheduleGenerator.seasonStart(2026, params));
        assertEquals(LocalDate.of(2027, 4, 10), first.getLast().date());
        assertEquals(187, first.stream().map(com.hockeysim.engine.storage.ScheduleGameRecord::date).distinct().count());
        var byTeam = new HashMap<Long, List<com.hockeysim.engine.storage.ScheduleGameRecord>>();
        for (var game : first) {
            byTeam.computeIfAbsent(game.homeTeamId(), ignored -> new ArrayList<>()).add(game);
            byTeam.computeIfAbsent(game.awayTeamId(), ignored -> new ArrayList<>()).add(game);
        }
        long minB2b = Long.MAX_VALUE, maxB2b = Long.MIN_VALUE;
        int longestHome = 0, longestRoad = 0;
        for (var teamEntry : byTeam.entrySet()) {
            var teamGames = teamEntry.getValue();
            long teamId = teamEntry.getKey();
            assertEquals(84, teamGames.size());
            long b2b = 0;
            List<LocalDate> dates = teamGames.stream().map(com.hockeysim.engine.storage.ScheduleGameRecord::date)
                .distinct().sorted().toList();
            for (int i = 1; i < dates.size(); i++) if (ChronoUnit.DAYS.between(dates.get(i - 1), dates.get(i)) == 1) b2b++;
            assertTrue(b2b >= 12 && b2b <= 18, "back-to-back count: " + b2b);
            minB2b = Math.min(minB2b, b2b); maxB2b = Math.max(maxB2b, b2b);
            List<Boolean> venues = teamGames.stream().sorted(Comparator.comparing(
                com.hockeysim.engine.storage.ScheduleGameRecord::date))
                .map(game -> game.homeTeamId() == teamId).toList();
            int homeRun = 0, roadRun = 0;
            for (boolean isHome : venues) {
                homeRun = isHome ? homeRun + 1 : 0;
                roadRun = isHome ? 0 : roadRun + 1;
                longestHome = Math.max(longestHome, homeRun);
                longestRoad = Math.max(longestRoad, roadRun);
            }
        }
        assertTrue(first.stream().allMatch(game -> game.date().getMonthValue() != 12
            || game.date().getDayOfMonth() < 23 || game.date().getDayOfMonth() > 25));
        assertTrue(first.stream().allMatch(game -> game.date().isBefore(LocalDate.of(2027, 2, 4))
            || game.date().isAfter(LocalDate.of(2027, 2, 7))));
        assertTrue(first.stream().allMatch(game -> game.startSlot().equals("afternoon") || game.startSlot().equals("evening")));
        var byDate = first.stream().collect(java.util.stream.Collectors.groupingBy(
            com.hockeysim.engine.storage.ScheduleGameRecord::date, java.util.TreeMap::new, java.util.stream.Collectors.counting()));
        var histogram = new java.util.TreeMap<Long, Long>();
        byDate.values().forEach(count -> histogram.merge(count, 1L, Long::sum));
        int[] weekday = new int[7];
        first.forEach(game -> weekday[game.date().getDayOfWeek().getValue() % 7]++);
        List<String> weekdayShares = new ArrayList<>();
        for (int index = 0; index < 7; index++) weekdayShares.add(String.format(java.util.Locale.ROOT, "%.1f%%", 100.0 * weekday[index] / first.size()));
        var gameDates = byDate.keySet().stream().toList();
        List<String> gaps = new ArrayList<>();
        for (int quarter : List.of(1, 2, 3)) {
            LocalDate cutoff = gameDates.get((gameDates.size() - 1) * quarter / 4);
            long min = Long.MAX_VALUE, max = Long.MIN_VALUE;
            for (var teamGames : byTeam.values()) {
                long count = teamGames.stream().filter(game -> !game.date().isAfter(cutoff)).count();
                min = Math.min(min, count); max = Math.max(max, count);
            }
            gaps.add(max - min + "@" + cutoff);
        }
        System.out.printf("E3 schedule stats dates=%d daily=%s weekdayShares(Sun..Sat)=%s b2b=%d..%d gaps=%s longestTrips=%d/%d generationMs=%.1f%n",
            byDate.size(), histogram, weekdayShares, minB2b, maxB2b, gaps, longestRoad,
            longestHome, generationMs);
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
