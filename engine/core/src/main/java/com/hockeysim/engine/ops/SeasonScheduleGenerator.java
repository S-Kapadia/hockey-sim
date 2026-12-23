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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.random.RandomGenerator;

/** Deterministic heuristic season schedule built from league alignment and authored params. */
public final class SeasonScheduleGenerator {
    private static final int TEAM_COUNT = 32;
    private static final int REPAIR_MOVE_BUDGET = 105_000;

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
        List<List<Matchup>> rounds = generateRounds(teams, season, params, rngStreams, 0);
        List<Matchup> matchups = rounds.stream().flatMap(List::stream)
            .sorted(Comparator.comparingLong(Matchup::home).thenComparingLong(Matchup::away)).toList();
        List<LocalDate> activeDates = activeDates(seasonStart, seasonEnd, blocked);
        int[] dailyTargets = dailyGameTargets(activeDates, params);
        long generationStarted = System.nanoTime();
        List<ScheduledMatchup> assigned = assignDates(matchups, teams, activeDates, dailyTargets, params, season, rngStreams);
        long generationNanos = System.nanoTime() - generationStarted;
        List<ScheduleGameRecord> games = new ArrayList<>(assigned.size());
        long ordinal = 0;
        for (ScheduledMatchup scheduled : assigned.stream()
                .sorted(Comparator.comparing(ScheduledMatchup::date).thenComparingLong(ScheduledMatchup::home)
                    .thenComparingLong(ScheduledMatchup::away)).toList()) {
            ordinal++;
            long id = (((long) season) << 32) | ordinal;
            double draw = rngStreams.stream(Subsystem.SCHEDULE, season, "start-slot:" + id).nextDouble();
            String slot = draw < params.startSlotShares().get("afternoon") ? "afternoon" : "evening";
            games.add(new ScheduleGameRecord(id, season, scheduled.date(), scheduled.home(), scheduled.away(), slot));
        }
        List<ScheduleGameRecord> result = List.copyOf(games);
        SeasonScheduleValidator.validate(result, teams, seasonStart, seasonEnd, blocked, params);
        if (result.stream().map(ScheduleGameRecord::date).distinct().count() != activeDates.size()) {
            throw new IllegalStateException("generated schedule did not use every unblocked game date");
        }
        if (Boolean.getBoolean("hockeysim.schedule.timing")) {
            System.out.printf("schedule generation: %.3f ms%n", generationNanos / 1_000_000.0);
        }
        return result;
    }

    public static LocalDate seasonStart(int season, SeasonScheduleParams params) {
        if (!params.regularSeasonStartRule().equals("last_tuesday_of_september")) {
            throw new IllegalArgumentException("unsupported authored season start rule: " + params.regularSeasonStartRule());
        }
        LocalDate date = YearMonth.of(season, 9).atEndOfMonth();
        while (date.getDayOfWeek() != DayOfWeek.TUESDAY) date = date.minusDays(1);
        return date;
    }

    private static List<LocalDate> activeDates(LocalDate first, LocalDate last, List<ClosedDateRange> blocked) {
        List<LocalDate> dates = new ArrayList<>();
        for (LocalDate date = first; !date.isAfter(last); date = date.plusDays(1)) {
            boolean isBlocked = false;
            for (ClosedDateRange range : blocked) if (range.contains(date)) isBlocked = true;
            if (!isBlocked) dates.add(date);
        }
        return List.copyOf(dates);
    }

    private static int[] dailyGameTargets(List<LocalDate> dates, SeasonScheduleParams params) {
        Map<DayOfWeek, List<Integer>> indicesByWeekday = new java.util.EnumMap<>(DayOfWeek.class);
        for (int index = 0; index < dates.size(); index++) {
            indicesByWeekday.computeIfAbsent(dates.get(index).getDayOfWeek(), ignored -> new ArrayList<>()).add(index);
        }
        Map<DayOfWeek, Integer> weekdayTotals = new java.util.EnumMap<>(DayOfWeek.class);
        Map<DayOfWeek, Double> remainders = new java.util.EnumMap<>(DayOfWeek.class);
        int assigned = 0;
        for (DayOfWeek day : DayOfWeek.values()) {
            double exact = 1_344.0 * params.weekdayGameShares().get(day);
            int floor = (int) Math.floor(exact);
            weekdayTotals.put(day, floor);
            remainders.put(day, exact - floor);
            assigned += floor;
        }
        int extras = 1_344 - assigned;
        List<DayOfWeek> byRemainder = java.util.Arrays.stream(DayOfWeek.values())
            .sorted(Comparator.<DayOfWeek>comparingDouble(remainders::get).reversed()
                .thenComparingInt(DayOfWeek::getValue)).toList();
        for (int index = 0; index < extras; index++) weekdayTotals.merge(byRemainder.get(index), 1, Integer::sum);
        int[] targets = new int[dates.size()];
        for (DayOfWeek day : DayOfWeek.values()) {
            List<Integer> indices = indicesByWeekday.get(day);
            int quota = weekdayTotals.get(day);
            for (int index = 0; index < indices.size(); index++) {
                targets[indices.get(index)] = ((index + 1) * quota / indices.size()) - (index * quota / indices.size());
            }
        }
        if (java.util.Arrays.stream(targets).sum() != 1_344
                || java.util.Arrays.stream(targets).anyMatch(target -> target < 1 || target > 16)) {
            throw new IllegalArgumentException("weekday targets require 1–16 games on each unblocked date");
        }
        return targets;
    }

    private static List<ScheduledMatchup> assignDates(List<Matchup> source, List<SeasonTeam> teams,
            List<LocalDate> dates, int[] dailyTargets, SeasonScheduleParams params, int season, RngStreams rngStreams) {
        RandomGenerator random = rngStreams.stream(Subsystem.SCHEDULE, season, "schedule-fill-repair");
        int[] gameDates = pacedInitialPlacement(source, dates.size(), dailyTargets, random);
        RepairState state = new RepairState(source, dates.size(), dailyTargets, params, gameDates);
        int[] best = gameDates.clone();
        double bestScore = state.totalScore();
        long start = System.nanoTime();
        long iterations = 0;
        long candidateDates = 0;
        while (iterations < REPAIR_MOVE_BUDGET) {
            iterations++;
            int game = selectConflictGame(state, source, random);
            int oldDate = gameDates[game];
            int chosenDate = oldDate;
            double bestDelta = 0;
            int trials = 12 + random.nextInt(5);
            for (int trial = 0; trial < trials; trial++) {
                candidateDates++;
                int candidateDate = random.nextInt(dates.size());
                if (candidateDate == oldDate) continue;
                double delta = state.moveDelta(game, candidateDate);
                if (delta < bestDelta || (delta == bestDelta && candidateDate < chosenDate)) {
                    bestDelta = delta;
                    chosenDate = candidateDate;
                }
            }
            if (chosenDate != oldDate && (bestDelta < 0 || random.nextDouble() < 0.002)) {
                state.move(game, chosenDate);
                if (state.totalScore() < bestScore) {
                    bestScore = state.totalScore();
                    best = gameDates.clone();
                }
            }
            if (iterations % 16 == 0 && state.hardViolations() == 0) {
                if (random.nextDouble() < 0.04) state.randomSwap(random);
                if (state.totalScore() < bestScore) { bestScore = state.totalScore(); best = gameDates.clone(); }
            }
        }
        RepairState bestState = new RepairState(source, dates.size(), dailyTargets, params, best);
        if (bestState.hardViolations() != 0) {
            throw new IllegalStateException("schedule repair failed for " + season + " after " + iterations
                + " moves; " + bestState.violationSummary(teams, dates));
        }
        if (Boolean.getBoolean("hockeysim.schedule.timing")) {
            System.out.printf("schedule repair: moves=%d candidateDates=%d elapsedMs=%.1f%n", iterations,
                candidateDates, (System.nanoTime() - start) / 1_000_000.0);
        }
        List<ScheduledMatchup> assigned = new ArrayList<>(source.size());
        for (int game = 0; game < source.size(); game++) {
            Matchup matchup = source.get(game);
            assigned.add(new ScheduledMatchup(dates.get(best[game]), matchup.home(), matchup.away()));
        }
        return List.copyOf(assigned);
    }

    private static int[] pacedInitialPlacement(List<Matchup> games, int dateCount, int[] dailyTargets,
            RandomGenerator random) {
        int[] dates = new int[games.size()];
        List<Integer> pending = new ArrayList<>();
        for (int game = 0; game < games.size(); game++) pending.add(game);
        int[][] counts = new int[TEAM_COUNT][dateCount];
        int[] teamGames = new int[TEAM_COUNT];
        for (int day = 0; day < dateCount; day++) {
            for (int slot = 0; slot < dailyTargets[day]; slot++) {
                int bestAt = -1;
                double best = Double.NEGATIVE_INFINITY;
                for (int at = 0; at < pending.size(); at++) {
                    Matchup game = games.get(pending.get(at));
                    int home = Math.toIntExact(game.home() - 1), away = Math.toIntExact(game.away() - 1);
                    double pace = 84.0 * (day + 1) / dateCount;
                    double score = Math.min(pace - teamGames[home], 3.0) + Math.min(pace - teamGames[away], 3.0);
                    if (counts[home][day] > 0 || counts[away][day] > 0) score -= 1000;
                    score += random.nextDouble() * 0.2;
                    if (score > best) { best = score; bestAt = at; }
                }
                int gameIndex = pending.remove(bestAt);
                dates[gameIndex] = day;
                Matchup placed = games.get(gameIndex);
                int home = Math.toIntExact(placed.home() - 1), away = Math.toIntExact(placed.away() - 1);
                counts[home][day]++; counts[away][day]++; teamGames[home]++; teamGames[away]++;
            }
        }
        return dates;
    }

    private static int selectConflictGame(RepairState state, List<Matchup> games, RandomGenerator random) {
        int selected = random.nextInt(games.size());
        if (random.nextDouble() < 0.10) return selected;
        for (int sample = 0; sample < 24; sample++) {
            int game = random.nextInt(games.size());
            if (state.gameIsInHardConflict(game, games.get(game))) return game;
        }
        return selected;
    }

    private static final class RepairState {
        private final List<Matchup> games;
        private final int[] dates;
        private final int[] daily;
        private final int[] targets;
        private final int[][] total;
        private final int[][] home;
        private final int[][] road;
        private final SeasonScheduleParams params;

        private RepairState(List<Matchup> games, int dateCount, int[] targets, SeasonScheduleParams params, int[] dates) {
            this.games = games; this.targets = targets; this.params = params; this.dates = dates;
            daily = new int[dateCount]; total = new int[TEAM_COUNT][dateCount];
            home = new int[TEAM_COUNT][dateCount]; road = new int[TEAM_COUNT][dateCount];
            for (int index = 0; index < games.size(); index++) add(index, dates[index], 1);
        }

        private void add(int gameIndex, int date, int delta) {
            Matchup game = games.get(gameIndex);
            int h = Math.toIntExact(game.home() - 1), a = Math.toIntExact(game.away() - 1);
            daily[date] += delta; total[h][date] += delta; total[a][date] += delta;
            home[h][date] += delta; road[a][date] += delta;
        }

        private double moveDelta(int gameIndex, int newDate) {
            int oldDate = dates[gameIndex]; Matchup game = games.get(gameIndex);
            int h = Math.toIntExact(game.home() - 1), a = Math.toIntExact(game.away() - 1);
            double before = dailyCost(oldDate) + dailyCost(newDate) + teamCost(h) + teamCost(a);
            add(gameIndex, oldDate, -1); add(gameIndex, newDate, 1);
            double after = dailyCost(oldDate) + dailyCost(newDate) + teamCost(h) + teamCost(a);
            add(gameIndex, newDate, -1); add(gameIndex, oldDate, 1);
            return after - before;
        }

        private void move(int gameIndex, int newDate) { add(gameIndex, dates[gameIndex], -1); dates[gameIndex] = newDate; add(gameIndex, newDate, 1); }

        private double dailyCost(int day) { return 0.03 * (daily[day] - targets[day]) * (daily[day] - targets[day]); }

        private double teamCost(int team) {
            double score = 0;
            int b2b = 0, homeRun = 0, roadRun = 0;
            for (int day = 0; day < daily.length; day++) {
                if (total[team][day] > 1) score += 100_000 * (total[team][day] - 1);
                if (day > 0 && total[team][day] > 0 && total[team][day - 1] > 0) b2b++;
                if (day > 1 && total[team][day] > 0 && total[team][day - 1] > 0 && total[team][day - 2] > 0) score += 100_000;
                if (home[team][day] > 0) { homeRun++; roadRun = 0; }
                else if (road[team][day] > 0) { roadRun++; homeRun = 0; }
                if (homeRun > params.maxHomeStandGames()) score += 100_000;
                if (roadRun > params.maxRoadTripGames()) score += 100_000;
            }
            int b2bDistance = b2b < params.minBackToBacksPerTeam() ? params.minBackToBacksPerTeam() - b2b
                : Math.max(0, b2b - params.maxBackToBacksPerTeam());
            score += b2bDistance * b2bDistance * 4;
            if (b2b > params.hardMaxBackToBacksPerTeam()) score += 100_000 * (b2b - params.hardMaxBackToBacksPerTeam());
            return score;
        }

        private boolean gameIsInHardConflict(int game, Matchup matchup) {
            int day = dates[game];
            int homeId = Math.toIntExact(matchup.home() - 1), awayId = Math.toIntExact(matchup.away() - 1);
            return total[homeId][day] > 1 || total[awayId][day] > 1 ||
                (day > 1 && total[homeId][day - 1] > 0 && total[homeId][day - 2] > 0) ||
                (day > 1 && total[awayId][day - 1] > 0 && total[awayId][day - 2] > 0) ||
                inLongVenueRun(homeId, day, true) || inLongVenueRun(awayId, day, false);
        }

        private boolean inLongVenueRun(int team, int day, boolean isHome) {
            int run = 0;
            for (int index = day; index >= 0; index--) {
                if (total[team][index] == 0) continue;
                if ((isHome ? home[team][index] : road[team][index]) == 0) break;
                run++;
            }
            for (int index = day + 1; index < daily.length; index++) {
                if (total[team][index] == 0) continue;
                if ((isHome ? home[team][index] : road[team][index]) == 0) break;
                run++;
            }
            return run > (isHome ? params.maxHomeStandGames() : params.maxRoadTripGames());
        }

        private double totalScore() {
            double score = 0;
            for (int day = 0; day < daily.length; day++) score += dailyCost(day);
            for (int team = 0; team < TEAM_COUNT; team++) score += teamCost(team);
            return score;
        }

        private int hardViolations() {
            int count = 0;
            for (int team = 0; team < TEAM_COUNT; team++) for (int day = 0; day < daily.length; day++) {
                if (total[team][day] > 1) count += total[team][day] - 1;
                if (day > 1 && total[team][day] > 0 && total[team][day - 1] > 0 && total[team][day - 2] > 0) count++;
                if (home[team][day] > 0 && inLongVenueRun(team, day, true)) count++;
                if (road[team][day] > 0 && inLongVenueRun(team, day, false)) count++;
            }
            return count;
        }

        private void randomSwap(RandomGenerator random) {
            int first = random.nextInt(dates.length), second = random.nextInt(dates.length);
            if (first == second || dates[first] == dates[second]) return;
            int oldFirst = dates[first], oldSecond = dates[second];
            double before = gameSwapCost(first, second);
            add(first, oldFirst, -1); add(second, oldSecond, -1);
            dates[first] = oldSecond; dates[second] = oldFirst;
            add(first, oldSecond, 1); add(second, oldFirst, 1);
            if (gameSwapCost(first, second) > before) {
                add(first, oldSecond, -1); add(second, oldFirst, -1);
                dates[first] = oldFirst; dates[second] = oldSecond;
                add(first, oldFirst, 1); add(second, oldSecond, 1);
            }
        }

        private double gameSwapCost(int first, int second) {
            Matchup a = games.get(first), b = games.get(second);
            int[] affected = {Math.toIntExact(a.home() - 1), Math.toIntExact(a.away() - 1),
                Math.toIntExact(b.home() - 1), Math.toIntExact(b.away() - 1)};
            double score = dailyCost(dates[first]) + dailyCost(dates[second]);
            for (int i = 0; i < affected.length; i++) {
                boolean earlier = false;
                for (int j = 0; j < i; j++) if (affected[j] == affected[i]) earlier = true;
                if (!earlier) score += teamCost(affected[i]);
            }
            return score;
        }

        private String violationSummary(List<SeasonTeam> teams, List<LocalDate> dates) {
            int duplicate = 0, threeInThree = 0;
            List<Long> affected = new ArrayList<>();
            for (int team = 0; team < TEAM_COUNT; team++) {
                boolean bad = false;
                for (int day = 0; day < daily.length; day++) {
                    if (total[team][day] > 1) { duplicate += total[team][day] - 1; bad = true; }
                    if (day > 1 && total[team][day] > 0 && total[team][day - 1] > 0 && total[team][day - 2] > 0) {
                        threeInThree++; bad = true;
                    }
                }
                if (bad) affected.add(teams.get(team).id());
            }
            return "hard violations: same-date=" + duplicate + ", three-in-three=" + threeInThree
                + ", teams=" + affected;
        }
    }

    private static double urgency(TeamScheduleState state, int dayIndex, int dateCount, SeasonScheduleParams params) {
        return (params.regularSeasonGames() * (dayIndex + 1.0) / dateCount - state.gamesPlayed) * 1.4;
    }

    private static double b2bPriority(TeamScheduleState state, LocalDate date, SeasonScheduleParams params) {
        if (state.lastGameDate == null || java.time.temporal.ChronoUnit.DAYS.between(state.lastGameDate, date) != 1) return 0;
        int deficit = params.targetBackToBacksPerTeam() - state.backToBacks;
        return deficit > 0 ? Math.min(3.0, deficit * 0.22) : -1.0;
    }

    private static double travelPenalty(TeamScheduleState state, boolean home) {
        return state.lastWasHome != null && state.lastWasHome == home ? state.currentStreak * 0.08 : 0;
    }

    private static void shuffle(List<Matchup> values, RandomGenerator random) {
        for (int index = values.size() - 1; index > 0; index--) {
            int other = random.nextInt(index + 1);
            Matchup value = values.get(index);
            values.set(index, values.get(other));
            values.set(other, value);
        }
    }

    private static final class TeamScheduleState {
        private LocalDate lastGameDate;
        private LocalDate previousGameDate;
        private Boolean lastWasHome;
        private int currentStreak;
        private int gamesPlayed;
        private int backToBacks;

        private boolean canPlay(LocalDate date, boolean home, SeasonScheduleParams params) {
            if (lastGameDate == null) return true;
            long sinceLast = java.time.temporal.ChronoUnit.DAYS.between(lastGameDate, date);
            if (sinceLast <= 0) return false;
            if (previousGameDate != null && java.time.temporal.ChronoUnit.DAYS.between(previousGameDate, date) <= 2) return false;
            if (sinceLast == 1 && backToBacks >= params.hardMaxBackToBacksPerTeam()) return false;
            return lastWasHome == null || lastWasHome != home || currentStreak < (home
                ? params.maxHomeStandGames() : params.maxRoadTripGames());
        }

        private void played(LocalDate date, boolean home) {
            if (lastGameDate != null && java.time.temporal.ChronoUnit.DAYS.between(lastGameDate, date) == 1) backToBacks++;
            currentStreak = lastWasHome != null && lastWasHome == home ? currentStreak + 1 : 1;
            previousGameDate = lastGameDate;
            lastGameDate = date;
            lastWasHome = home;
            gamesPlayed++;
        }
    }

    private record ScheduledMatchup(LocalDate date, long home, long away) {}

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
}
