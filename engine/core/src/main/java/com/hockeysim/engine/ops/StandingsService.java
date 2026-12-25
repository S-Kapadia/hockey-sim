package com.hockeysim.engine.ops;

import com.hockeysim.engine.storage.GameRecord;
import com.hockeysim.engine.storage.GameRepository;
import com.hockeysim.engine.storage.TeamRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Recomputes standings from persisted results; it stores no duplicated mutable standings state. */
public final class StandingsService {
    public List<TeamStanding> compute(int season, TeamRepository teams, GameRepository games) {
        return compute(teams.findAllIds(), games.findSeason(season));
    }

    public List<TeamStanding> compute(List<Long> teamIds, List<GameRecord> games) {
        List<Long> orderedTeams = teamIds.stream().distinct().sorted().toList();
        Map<Long, MutableStanding> totals = new LinkedHashMap<>();
        orderedTeams.forEach(id -> totals.put(id, new MutableStanding(id)));
        List<GameRecord> orderedGames = games.stream()
            .sorted(Comparator.comparing(GameRecord::date).thenComparingLong(GameRecord::id)).toList();
        for (GameRecord game : orderedGames) {
            MutableStanding home = requireTeam(totals, game.homeTeamId());
            MutableStanding away = requireTeam(totals, game.awayTeamId());
            home.gamesPlayed++;
            away.gamesPlayed++;
            home.goalsFor += game.homeGoals(); home.goalsAgainst += game.awayGoals();
            away.goalsFor += game.awayGoals(); away.goalsAgainst += game.homeGoals();
            long winner = winner(game);
            MutableStanding winning = winner == game.homeTeamId() ? home : away;
            MutableStanding losing = winner == game.homeTeamId() ? away : home;
            winning.wins++;
            winning.points += 2;
            if (!game.wentToShootout()) winning.regulationPlusOvertimeWins++;
            if (!game.wentToOvertime() && !game.wentToShootout()) winning.regulationWins++;
            if (game.wentToOvertime()) {
                losing.overtimeLosses++;
                losing.points++;
            } else {
                losing.losses++;
            }
            home.lastTen.add(resultFor(game, game.homeTeamId(), winner));
            away.lastTen.add(resultFor(game, game.awayTeamId(), winner));
        }
        List<MutableStanding> sorted = new ArrayList<>(totals.values());
        sorted.sort(Comparator.comparingInt((MutableStanding team) -> team.points).reversed()
            .thenComparingInt(team -> team.gamesPlayed)
            .thenComparing(Comparator.comparingInt((MutableStanding team) -> team.regulationWins).reversed())
            .thenComparing(Comparator.comparingInt((MutableStanding team) -> team.regulationPlusOvertimeWins).reversed())
            .thenComparing(Comparator.comparingInt((MutableStanding team) -> team.wins).reversed()));
        List<MutableStanding> ordered = new ArrayList<>(sorted.size());
        for (int start = 0; start < sorted.size();) {
            int end = start + 1;
            while (end < sorted.size() && samePreHeadToHeadKeys(sorted.get(start), sorted.get(end))) end++;
            List<MutableStanding> tieGroup = new ArrayList<>(sorted.subList(start, end));
            Map<Long, Double> headToHead = headToHeadPointsPercentage(tieGroup.stream().map(team -> team.teamId).toList(), orderedGames);
            tieGroup.forEach(team -> team.headToHeadPointsPercentage = headToHead.getOrDefault(team.teamId, 0.0));
            tieGroup.sort(Comparator.comparingDouble((MutableStanding team) -> headToHead.getOrDefault(team.teamId, 0.0)).reversed()
                .thenComparing(Comparator.comparingInt((MutableStanding team) -> team.goalsFor - team.goalsAgainst).reversed())
                .thenComparing(Comparator.comparingInt((MutableStanding team) -> team.goalsFor).reversed())
                .thenComparingLong(team -> team.teamId));
            ordered.addAll(tieGroup);
            start = end;
        }
        return ordered.stream().map(MutableStanding::freeze).toList();
    }

    private static Map<Long, Double> headToHeadPointsPercentage(List<Long> teamIds, List<GameRecord> games) {
        Map<Long, Integer> points = new HashMap<>();
        Map<Long, Integer> possiblePoints = new HashMap<>();
        Set<Long> included = new HashSet<>(teamIds);
        for (int firstIndex = 0; firstIndex < teamIds.size(); firstIndex++) {
            long first = teamIds.get(firstIndex);
            for (int secondIndex = firstIndex + 1; secondIndex < teamIds.size(); secondIndex++) {
                long second = teamIds.get(secondIndex);
                List<GameRecord> pair = games.stream().filter(game ->
                    (game.homeTeamId() == first && game.awayTeamId() == second)
                        || (game.homeTeamId() == second && game.awayTeamId() == first)).toList();
                Long excludeGame = excludedExtraHomeGame(first, second, pair);
                for (GameRecord game : pair) {
                    if (excludeGame != null && game.id() == excludeGame) continue;
                    long winner = winner(game);
                    points.merge(game.homeTeamId(), winner == game.homeTeamId() ? 2 : game.wentToOvertime() ? 1 : 0, Integer::sum);
                    points.merge(game.awayTeamId(), winner == game.awayTeamId() ? 2 : game.wentToOvertime() ? 1 : 0, Integer::sum);
                    possiblePoints.merge(game.homeTeamId(), 2, Integer::sum);
                    possiblePoints.merge(game.awayTeamId(), 2, Integer::sum);
                }
            }
        }
        Map<Long, Double> percentages = new HashMap<>();
        for (long teamId : teamIds) {
            int possible = possiblePoints.getOrDefault(teamId, 0);
            percentages.put(teamId, possible == 0 ? 0.0 : points.getOrDefault(teamId, 0) / (double) possible);
        }
        return percentages;
    }

    private static Long excludedExtraHomeGame(long first, long second, List<GameRecord> pair) {
        if (pair.size() % 2 == 0) return null;
        long firstHome = pair.stream().filter(game -> game.homeTeamId() == first).count();
        long secondHome = pair.size() - firstHome;
        if (firstHome == secondHome) return null;
        long teamWithExtraHome = firstHome > secondHome ? first : second;
        return pair.stream().filter(game -> game.homeTeamId() == teamWithExtraHome)
            .min(Comparator.comparing(GameRecord::date).thenComparingLong(GameRecord::id))
            .map(GameRecord::id).orElse(null);
    }

    private static boolean samePreHeadToHeadKeys(MutableStanding first, MutableStanding second) {
        return first.points == second.points && first.gamesPlayed == second.gamesPlayed
            && first.regulationWins == second.regulationWins
            && first.regulationPlusOvertimeWins == second.regulationPlusOvertimeWins && first.wins == second.wins;
    }

    private static char resultFor(GameRecord game, long team, long winner) {
        if (winner == team) return 'W';
        return game.wentToOvertime() ? 'O' : 'L';
    }

    private static long winner(GameRecord game) {
        if (game.wentToShootout()) {
            if (game.shootoutHomeGoals() != game.shootoutAwayGoals()) {
                return game.shootoutHomeGoals() > game.shootoutAwayGoals() ? game.homeTeamId() : game.awayTeamId();
            }
            // Sudden-death shootout goals are recorded in the final game score,
            // while the regulation-attempt count can remain tied.
            if (game.homeGoals() != game.awayGoals()) {
                return game.homeGoals() > game.awayGoals() ? game.homeTeamId() : game.awayTeamId();
            }
            throw new IllegalArgumentException("shootout game has no shootout winner: " + game.id());
        }
        if (game.homeGoals() == game.awayGoals()) {
            throw new IllegalArgumentException("non-shootout game is tied: " + game.id());
        }
        return game.homeGoals() > game.awayGoals() ? game.homeTeamId() : game.awayTeamId();
    }

    private static MutableStanding requireTeam(Map<Long, MutableStanding> totals, long teamId) {
        MutableStanding team = totals.get(teamId);
        if (team == null) throw new IllegalArgumentException("game references unknown team " + teamId);
        return team;
    }

    private static final class MutableStanding {
        private final long teamId;
        private int gamesPlayed;
        private int wins;
        private int regulationWins;
        private int regulationPlusOvertimeWins;
        private int losses;
        private int overtimeLosses;
        private int points;
        private int goalsFor;
        private int goalsAgainst;
        private double headToHeadPointsPercentage;
        private final List<Character> lastTen = new ArrayList<>();

        private MutableStanding(long teamId) { this.teamId = teamId; }

        private TeamStanding freeze() {
            int start = Math.max(0, lastTen.size() - 10);
            int lastWins = 0, lastLosses = 0, lastOtl = 0;
            for (int index = start; index < lastTen.size(); index++) {
                char result = lastTen.get(index);
                if (result == 'W') lastWins++;
                else if (result == 'O') lastOtl++;
                else lastLosses++;
            }
            return new TeamStanding(teamId, gamesPlayed, wins, regulationWins, regulationPlusOvertimeWins,
                losses, overtimeLosses, points, goalsFor, goalsAgainst, headToHeadPointsPercentage,
                lastWins, lastLosses, lastOtl);
        }
    }
}
