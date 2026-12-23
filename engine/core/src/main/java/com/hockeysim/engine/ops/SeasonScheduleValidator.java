package com.hockeysim.engine.ops;

import com.hockeysim.engine.params.SeasonScheduleParams;
import com.hockeysim.engine.params.SeasonScheduleParams.ClosedDateRange;
import com.hockeysim.engine.storage.ScheduleGameRecord;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Hard constraint checks for the generated regular-season schedule. */
public final class SeasonScheduleValidator {
    private SeasonScheduleValidator() {}

    public static void validate(List<ScheduleGameRecord> games, List<SeasonTeam> teams, LocalDate seasonStart,
            LocalDate seasonEnd, List<ClosedDateRange> blocked, SeasonScheduleParams params) {
        if (games.size() != 1_344) fail("expected 1,344 games, got " + games.size());
        Map<Long, SeasonTeam> byId = new HashMap<>();
        teams.forEach(team -> byId.put(team.id(), team));
        Map<Long, List<ScheduleGameRecord>> byTeam = new HashMap<>();
        Map<String, int[]> pairCounts = new HashMap<>();
        Map<LocalDate, Integer> dailyGames = new HashMap<>();
        int[] weekdayGames = new int[7];
        Set<Long> ids = new HashSet<>();
        for (ScheduleGameRecord game : games) {
            if (!ids.add(game.id())) fail("duplicate game ID " + game.id());
            if (game.date().isBefore(seasonStart) || game.date().isAfter(seasonEnd)) fail("game outside season: " + game.id());
            if (blocked.stream().anyMatch(range -> range.contains(game.date()))) fail("game on blocked date: " + game.date());
            if (!byId.containsKey(game.homeTeamId()) || !byId.containsKey(game.awayTeamId())) fail("unknown team in game " + game.id());
            byTeam.computeIfAbsent(game.homeTeamId(), ignored -> new ArrayList<>()).add(game);
            byTeam.computeIfAbsent(game.awayTeamId(), ignored -> new ArrayList<>()).add(game);
            long first = Math.min(game.homeTeamId(), game.awayTeamId());
            long second = Math.max(game.homeTeamId(), game.awayTeamId());
            int[] pair = pairCounts.computeIfAbsent(first + "/" + second, ignored -> new int[3]);
            pair[0]++;
            if (game.homeTeamId() == first) pair[1]++;
            else pair[2]++;
            dailyGames.merge(game.date(), 1, Integer::sum);
            weekdayGames[game.date().getDayOfWeek().getValue() % 7]++;
        }
        if (byTeam.size() != 32) fail("schedule does not include all 32 teams");
        for (SeasonTeam team : teams) {
            List<ScheduleGameRecord> teamGames = byTeam.getOrDefault(team.id(), List.of()).stream()
                .sorted(Comparator.comparing(ScheduleGameRecord::date).thenComparingLong(ScheduleGameRecord::id)).toList();
            if (teamGames.size() != 84) fail("team " + team.id() + " does not have 84 games");
            long home = teamGames.stream().filter(game -> game.homeTeamId() == team.id()).count();
            if (home != 42) fail("team " + team.id() + " does not have 42 home games");
            int backToBacks = 0;
            int homeRun = 0;
            int roadRun = 0;
            for (int index = 0; index < teamGames.size(); index++) {
                ScheduleGameRecord game = teamGames.get(index);
                boolean isHome = game.homeTeamId() == team.id();
                homeRun = isHome ? homeRun + 1 : 0;
                roadRun = isHome ? 0 : roadRun + 1;
                if (homeRun > params.maxHomeStandGames()) fail("home stand over limit for team " + team.id());
                if (roadRun > params.maxRoadTripGames()) fail("road trip over limit for team " + team.id());
                if (index == 0) continue;
                long days = ChronoUnit.DAYS.between(teamGames.get(index - 1).date(), game.date());
                if (days == 1) backToBacks++;
                if (days < 1) fail("team plays twice on one date: " + team.id());
                if (index >= 2 && ChronoUnit.DAYS.between(teamGames.get(index - 2).date(), game.date()) <= 2) {
                    fail("team has three games in three days: " + team.id());
                }
            }
            if (backToBacks > params.hardMaxBackToBacksPerTeam()) {
                fail("team " + team.id() + " has out-of-range back-to-backs: " + backToBacks);
            }
        }
        for (var entry : pairCounts.entrySet()) {
            String[] idsForPair = entry.getKey().split("/");
            SeasonTeam first = byId.get(Long.parseLong(idsForPair[0]));
            SeasonTeam second = byId.get(Long.parseLong(idsForPair[1]));
            boolean sameDivision = first.conference().equals(second.conference()) && first.division().equals(second.division());
            boolean sameConference = first.conference().equals(second.conference());
            int expected = sameDivision ? params.divisionGamesPerOpponent()
                : sameConference ? params.conferenceNonDivisionGamesPerOpponent() : params.interConferenceGamesPerOpponent();
            int[] counts = entry.getValue();
            if (counts[0] != expected) fail("wrong matchup count for pair " + entry.getKey());
            if (sameDivision && counts[1] != 2) fail("division home balance failed for pair " + entry.getKey());
            if (!sameConference && (counts[1] != 1 || counts[2] != 1)) fail("interconference home balance failed for pair " + entry.getKey());
            if (sameConference && !sameDivision && Math.max(counts[1], counts[2]) != 2) {
                fail("conference nondivision home balance failed for pair " + entry.getKey());
            }
        }
        if (dailyGames.size() < 180) fail("schedule uses fewer than 180 game dates: " + dailyGames.size());
        for (var entry : dailyGames.entrySet()) {
            if (entry.getValue() < 1 || entry.getValue() > 16) fail("daily game count outside 1–16 on " + entry.getKey());
        }
        for (DayOfWeek day : DayOfWeek.values()) {
            double share = weekdayGames[day.getValue() % 7] / (double) games.size();
            if (Math.abs(share - params.weekdayGameShares().get(day)) > params.weekdayShareTolerance() + 1e-9) {
                fail("weekday game share outside tolerance for " + day);
            }
        }
    }

    private static void fail(String message) {
        throw new IllegalStateException("invalid generated schedule: " + message);
    }
}
