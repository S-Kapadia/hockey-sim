package com.hockeysim.engine.ops;

import com.hockeysim.engine.params.SeasonScheduleParams;
import com.hockeysim.engine.params.SeasonScheduleParams.ClosedDateRange;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.rng.Subsystem;
import com.hockeysim.engine.storage.ScheduleGameRecord;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.random.RandomGenerator;

/** Deterministic heuristic season schedule built from league alignment and authored params. */
public final class SeasonScheduleGenerator {
    private static final int TEAM_COUNT = 32;

    public List<ScheduleGameRecord> generate(List<SeasonTeam> seasonTeams, int season,
            SeasonScheduleParams params, RngStreams rngStreams) {
        Objects.requireNonNull(seasonTeams);
        Objects.requireNonNull(params);
        Objects.requireNonNull(rngStreams);
        if (season <= 0) throw new IllegalArgumentException("season must be positive");
        List<SeasonTeam> teams = seasonTeams.stream().sorted(Comparator.comparingLong(SeasonTeam::id)).toList();
        validateAlignment(teams);
        LocalDate seasonStart = seasonStart(season, params);
        LocalDate seasonEnd = seasonStart.plusDays(params.regularSeasonEndOffsetDays());
        List<ClosedDateRange> blocked = params.blockedGameRanges(seasonStart);
        List<LocalDate> dates = generateDates(seasonStart, seasonEnd, blocked, params, season, rngStreams);
        IllegalStateException lastFailure = null;
        for (int attempt = 0; attempt < 512; attempt++) {
            List<List<Matchup>> rounds = generateRounds(teams, season, params, rngStreams, attempt);
            List<ScheduleGameRecord> games = new ArrayList<>(1_344);
            long ordinal = 0;
            for (int roundIndex = 0; roundIndex < rounds.size(); roundIndex++) {
                LocalDate date = dates.get(roundIndex);
                List<Matchup> round = rounds.get(roundIndex).stream()
                    .sorted(Comparator.comparingLong(Matchup::home).thenComparingLong(Matchup::away)).toList();
                for (Matchup matchup : round) {
                    ordinal++;
                    long id = (((long) season) << 32) | ordinal;
                    double draw = rngStreams.stream(Subsystem.SCHEDULE, season, "start-slot:" + id).nextDouble();
                    String slot = draw < params.startSlotShares().get("afternoon") ? "afternoon" : "evening";
                    games.add(new ScheduleGameRecord(id, season, date, matchup.home(), matchup.away(), slot));
                }
            }
            List<ScheduleGameRecord> result = games.stream()
                .sorted(Comparator.comparing(ScheduleGameRecord::date).thenComparingLong(ScheduleGameRecord::id)).toList();
            try {
                SeasonScheduleValidator.validate(result, teams, seasonStart, seasonEnd, blocked, params);
                return result;
            } catch (IllegalStateException failure) {
                lastFailure = failure;
            }
        }
        throw new IllegalStateException("could not construct a valid schedule for " + season, lastFailure);
    }

    public static LocalDate seasonStart(int season, SeasonScheduleParams params) {
        if (!params.regularSeasonStartRule().equals("last_tuesday_of_september")) {
            throw new IllegalArgumentException("unsupported authored season start rule: " + params.regularSeasonStartRule());
        }
        LocalDate date = YearMonth.of(season, 9).atEndOfMonth();
        while (date.getDayOfWeek() != DayOfWeek.TUESDAY) date = date.minusDays(1);
        return date;
    }

    private static List<LocalDate> generateDates(LocalDate first, LocalDate last, List<ClosedDateRange> blocked,
            SeasonScheduleParams params, int season, RngStreams rngStreams) {
        int games = params.regularSeasonGames();
        double[] targetCounts = new double[7];
        for (DayOfWeek day : DayOfWeek.values()) {
            targetCounts[day.getValue() % 7] = games * params.weekdayGameShares().get(day);
        }
        for (int attempt = 0; attempt < 512; attempt++) {
            RandomGenerator random = rngStreams.stream(Subsystem.SCHEDULE, season, "schedule-dates:" + attempt);
            List<LocalDate> dates = new ArrayList<>(games);
            int[] weekdayCounts = new int[7];
            int b2bCount = 0;
            int previousGap = 2;
            LocalDate current = first;
            if (isBlocked(current, blocked)) continue;
            dates.add(current);
            weekdayCounts[current.getDayOfWeek().getValue() % 7]++;
            boolean failed = false;
            for (int edge = 0; edge < games - 1; edge++) {
                int remainingEdges = games - 2 - edge;
                Candidate best = null;
                for (int gap = 1; gap <= 5; gap++) {
                    if (gap == 1 && previousGap == 1) continue;
                    LocalDate next = current.plusDays(gap);
                    if (next.isAfter(last) || isBlocked(next, blocked)) continue;
                    int nextB2b = b2bCount + (gap == 1 ? 1 : 0);
                    int onesLeft = params.targetBackToBacksPerTeam() - nextB2b;
                    int daysLeft = Math.toIntExact(java.time.temporal.ChronoUnit.DAYS.between(next, last));
                    if (!remainingFeasible(remainingEdges, onesLeft, daysLeft, gap == 1)) continue;
                    int weekdayIndex = next.getDayOfWeek().getValue() % 7;
                    int proposed = weekdayCounts[weekdayIndex] + 1;
                    if (proposed > Math.ceil(targetCounts[weekdayIndex]
                            + params.weekdayShareTolerance() * games)) continue;
                    double deficit = (targetCounts[weekdayIndex] - proposed);
                    double score = deficit * deficit - Math.pow(targetCounts[weekdayIndex] - weekdayCounts[weekdayIndex], 2);
                    if (gap > 3) score += 16.0 * (gap - 3);
                    score += random.nextDouble() * 0.2;
                    if (best == null || score < best.score()) best = new Candidate(next, gap, score);
                }
                if (best == null) { failed = true; break; }
                current = best.date();
                previousGap = best.gap();
                if (previousGap == 1) b2bCount++;
                weekdayCounts[current.getDayOfWeek().getValue() % 7]++;
                dates.add(current);
            }
            if (failed || dates.size() != games || !current.equals(last)
                    || b2bCount < params.minBackToBacksPerTeam()
                    || b2bCount > params.maxBackToBacksPerTeam()
                    || b2bCount > params.hardMaxBackToBacksPerTeam()) continue;
            boolean withinTargets = true;
            for (DayOfWeek day : DayOfWeek.values()) {
                int index = day.getValue() % 7;
                if (Math.abs(weekdayCounts[index] / (double) games - params.weekdayGameShares().get(day))
                        > params.weekdayShareTolerance() + 1e-9) withinTargets = false;
            }
            if (withinTargets) return List.copyOf(dates);
        }
        throw new IllegalStateException("could not construct schedule dates within authored calendar targets for " + season);
    }

    private static boolean remainingFeasible(int edges, int ones, int days, boolean previousWasOne) {
        if (ones < 0 || ones > edges) return false;
        int maxOnes = previousWasOne ? Math.max(0, edges / 2) : (edges + 1) / 2;
        if (ones > maxOnes) return false;
        int minDays = 2 * edges - ones;
        int maxDays = 5 * edges - 4 * ones;
        return days >= minDays && days <= maxDays;
    }

    private static boolean isBlocked(LocalDate date, List<ClosedDateRange> blocked) {
        return blocked.stream().anyMatch(range -> range.contains(date));
    }

    private static List<List<Matchup>> generateRounds(List<SeasonTeam> teams, int season,
            SeasonScheduleParams params, RngStreams rngStreams, int attempt) {
        Map<String, List<SeasonTeam>> divisions = new LinkedHashMap<>();
        Map<String, List<SeasonTeam>> conferences = new LinkedHashMap<>();
        for (SeasonTeam team : teams) {
            divisions.computeIfAbsent(team.conference() + "/" + team.division(), ignored -> new ArrayList<>()).add(team);
            conferences.computeIfAbsent(team.conference(), ignored -> new ArrayList<>()).add(team);
        }
        List<List<Matchup>> rounds = new ArrayList<>(84);
        List<String> divisionKeys = divisions.keySet().stream().sorted().toList();
        for (int cycle = 0; cycle < 4; cycle++) {
            for (int rotation = 0; rotation < 7; rotation++) {
                List<Matchup> round = new ArrayList<>(16);
                for (String key : divisionKeys) {
                    List<SeasonTeam> division = divisions.get(key);
                    List<Pair> pairs = circleRound(division, rotation);
                    for (Pair pair : pairs) {
                        boolean firstHome = (cycle % 2 == 0);
                        round.add(firstHome ? new Matchup(pair.first(), pair.second()) : new Matchup(pair.second(), pair.first()));
                    }
                }
                rounds.add(round);
            }
        }
        List<String> conferenceNames = conferences.keySet().stream().sorted().toList();
        if (conferenceNames.size() != 2) throw new IllegalArgumentException("schedule requires two conferences");
        for (int cycle = 0; cycle < 3; cycle++) {
            for (int rotation = 0; rotation < 8; rotation++) {
                List<Matchup> round = new ArrayList<>(16);
                for (String conference : conferenceNames) {
                    List<String> keys = divisionKeys.stream().filter(key -> key.startsWith(conference + "/")).toList();
                    if (keys.size() != 2) throw new IllegalArgumentException("each conference requires two divisions");
                    List<SeasonTeam> first = divisions.get(keys.get(0));
                    List<SeasonTeam> second = divisions.get(keys.get(1));
                    for (int index = 0; index < 8; index++) {
                        int other = (index + rotation) % 8;
                        boolean firstHome = cycle == 0 || (cycle == 2 && ((other - index + 8) % 8 < 4));
                        round.add(firstHome ? new Matchup(first.get(index).id(), second.get(other).id())
                            : new Matchup(second.get(other).id(), first.get(index).id()));
                    }
                }
                rounds.add(round);
            }
        }
        List<SeasonTeam> firstConference = conferences.get(conferenceNames.get(0));
        List<SeasonTeam> secondConference = conferences.get(conferenceNames.get(1));
        for (int cycle = 0; cycle < 2; cycle++) {
            for (int rotation = 0; rotation < 16; rotation++) {
                List<Matchup> round = new ArrayList<>(16);
                for (int index = 0; index < 16; index++) {
                    SeasonTeam first = firstConference.get(index);
                    SeasonTeam second = secondConference.get((index + rotation) % 16);
                    round.add(cycle == 0 ? new Matchup(first.id(), second.id()) : new Matchup(second.id(), first.id()));
                }
                rounds.add(round);
            }
        }
        RandomGenerator random = rngStreams.stream(Subsystem.SCHEDULE, season, "schedule-round-order:" + attempt);
        for (int index = rounds.size() - 1; index > 0; index--) {
            int swap = random.nextInt(index + 1);
            List<Matchup> value = rounds.get(index);
            rounds.set(index, rounds.get(swap));
            rounds.set(swap, value);
        }
        if (rounds.size() != 84) throw new IllegalStateException("schedule round construction did not produce 84 rounds");
        return List.copyOf(rounds);
    }

    private static List<Pair> circleRound(List<SeasonTeam> source, int rotation) {
        List<SeasonTeam> ring = new ArrayList<>(source);
        ring.sort(Comparator.comparingLong(SeasonTeam::id));
        List<SeasonTeam> rotated = new ArrayList<>(ring.size());
        rotated.add(ring.get(0));
        for (int index = 1; index < ring.size(); index++) {
            int rotatedIndex = 1 + Math.floorMod(index - 1 + rotation, ring.size() - 1);
            rotated.add(ring.get(rotatedIndex));
        }
        List<Pair> pairs = new ArrayList<>(4);
        for (int index = 0; index < ring.size() / 2; index++) {
            pairs.add(new Pair(rotated.get(index).id(), rotated.get(ring.size() - 1 - index).id()));
        }
        return pairs;
    }

    private static void validateAlignment(List<SeasonTeam> teams) {
        if (teams.size() != TEAM_COUNT || teams.stream().map(SeasonTeam::id).distinct().count() != TEAM_COUNT) {
            throw new IllegalArgumentException("schedule requires 32 unique teams");
        }
        Map<String, Long> divisions = new HashMap<>();
        Map<String, Long> conferences = new HashMap<>();
        for (SeasonTeam team : teams) {
            divisions.merge(team.conference() + "/" + team.division(), 1L, Long::sum);
            conferences.merge(team.conference(), 1L, Long::sum);
        }
        if (divisions.size() != 4 || divisions.values().stream().anyMatch(count -> count != 8)
                || conferences.size() != 2 || conferences.values().stream().anyMatch(count -> count != 16)) {
            throw new IllegalArgumentException("schedule requires 4 divisions of 8 teams in 2 conferences of 16");
        }
    }

    private record Matchup(long home, long away) {}
    private record Pair(long first, long second) {}
    private record Candidate(LocalDate date, int gap, double score) {}
}
