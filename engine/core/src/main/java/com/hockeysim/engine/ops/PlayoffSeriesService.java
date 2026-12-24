package com.hockeysim.engine.ops;

import com.hockeysim.engine.storage.*;
import java.time.LocalDate;
import java.util.*;

/** Seeds and advances the fixed divisional bracket, scheduling one game per active series at a time. */
public final class PlayoffSeriesService {
    private final TeamRepository teams;
    private final ScheduleRepository schedules;
    private final GameRepository games;
    private final PlayoffRepository playoffs;
    private final StandingsService standings = new StandingsService();

    public PlayoffSeriesService(TeamRepository teams, ScheduleRepository schedules, GameRepository games,
            PlayoffRepository playoffs) {
        this.teams = teams; this.schedules = schedules; this.games = games; this.playoffs = playoffs;
    }

    public void advanceBeforeDay(int season, LocalDate date, LocalDate playoffStart) {
        if (date.isBefore(playoffStart) || games.findSeason(season).size() != 1_344) return;
        List<PlayoffSeriesRecord> series = playoffs.findSeason(season);
        if (series.isEmpty()) {
            series = seedFirstRound(season);
            playoffs.saveSeries(series);
        }
        updateResults(season, series);
        series = playoffs.findSeason(season);
        createNextRoundWhenReady(season, series);
        series = playoffs.findSeason(season);
        scheduleNextGames(season, date, playoffStart, series);
    }

    private List<PlayoffSeriesRecord> seedFirstRound(int season) {
        List<TeamStanding> ranked = standings.compute(season, teams, games);
        Map<Long, Integer> rank = ranks(ranked);
        List<Club> clubs = teams.findAll().stream().map(t -> new Club(teams.findIdByAbbrev(t.abbrev()), t.conference(), t.division()))
            .sorted(Comparator.comparing(Club::conference).thenComparing(Club::division).thenComparingInt(c -> rank.get(c.teamId())))
            .toList();
        List<PlayoffSeriesRecord> result = new ArrayList<>();
        List<String> conferences = clubs.stream().map(Club::conference).distinct().sorted().toList();
        for (int confIndex = 0; confIndex < conferences.size(); confIndex++) {
            String conference = conferences.get(confIndex);
            List<Club> conferenceClubs = clubs.stream().filter(c -> c.conference().equals(conference)).toList();
            Map<String, List<Club>> byDivision = new TreeMap<>();
            conferenceClubs.forEach(c -> byDivision.computeIfAbsent(c.division(), ignored -> new ArrayList<>()).add(c));
            List<Map.Entry<String, List<Club>>> divisions = new ArrayList<>(byDivision.entrySet());
            List<Map.Entry<String, List<Club>>> winners = divisions.stream()
                .sorted(Comparator.comparingInt(e -> rank.get(e.getValue().getFirst().teamId()))).toList();
            List<Club> wildcards = divisions.stream().flatMap(e -> e.getValue().stream().skip(3))
                .sorted(Comparator.comparingInt(c -> rank.get(c.teamId()))).limit(2).toList();
            if (winners.size() != 2 || wildcards.size() != 2 || divisions.size() != 2) {
                throw new IllegalStateException("playoff bracket requires two divisions and two wildcards per conference");
            }
            Club champ0 = winners.get(0).getValue().getFirst();
            Club champ1 = winners.get(1).getValue().getFirst();
            result.add(series(season, 1, conference, "D0_WC", champ0.teamId(), wildcards.get(1).teamId(), rank, confIndex, 0));
            result.add(series(season, 1, conference, "D1_WC", champ1.teamId(), wildcards.get(0).teamId(), rank, confIndex, 1));
            result.add(series(season, 1, conference, "D0_23", winners.get(0).getValue().get(1).teamId(),
                winners.get(0).getValue().get(2).teamId(), rank, confIndex, 2));
            result.add(series(season, 1, conference, "D1_23", winners.get(1).getValue().get(1).teamId(),
                winners.get(1).getValue().get(2).teamId(), rank, confIndex, 3));
        }
        return List.copyOf(result);
    }

    private void updateResults(int season, List<PlayoffSeriesRecord> series) {
        Map<Long, Long> seriesByGame = new HashMap<>();
        schedules.findSeasonByPhase(season, "PLAYOFF").forEach(g -> seriesByGame.put(g.id(), g.seriesId()));
        Map<Long, int[]> wins = new HashMap<>();
        for (GameRecord game : games.findSeasonByPhase(season, "PLAYOFF")) {
            Long seriesId = seriesByGame.get(game.id());
            if (seriesId == null) continue;
            long winner = game.homeGoals() > game.awayGoals() ? game.homeTeamId() : game.awayTeamId();
            int[] counts = wins.computeIfAbsent(seriesId, ignored -> new int[2]);
            PlayoffSeriesRecord record = series.stream().filter(s -> s.id() == seriesId).findFirst().orElseThrow();
            counts[winner == record.homeTeamId() ? 0 : 1]++;
        }
        for (PlayoffSeriesRecord record : series) {
            int[] count = wins.getOrDefault(record.id(), new int[2]);
            Long winner = null;
            if (count[0] >= 4) winner = record.homeTeamId();
            else if (count[1] >= 4) winner = record.awayTeamId();
            playoffs.updateSeries(new PlayoffSeriesRecord(record.id(), record.season(), record.round(), record.conference(),
                record.bracketKey(), record.homeTeamId(), record.awayTeamId(), record.homeSeed(), record.awaySeed(),
                count[0], count[1], winner == null ? "ACTIVE" : "COMPLETE", winner));
        }
    }

    private void createNextRoundWhenReady(int season, List<PlayoffSeriesRecord> series) {
        int completedRound = 0;
        for (int round = 1; round <= 3; round++) {
            int currentRound = round;
            List<PlayoffSeriesRecord> current = series.stream().filter(s -> s.round() == currentRound).toList();
            if (current.isEmpty() || current.stream().anyMatch(s -> !s.complete())) break;
            completedRound = round;
        }
        int nextRound = completedRound + 1;
        if (completedRound == 0 || series.stream().anyMatch(s -> s.round() == nextRound)) return;
        Map<Long, Integer> rank = ranks(standings.compute(season, teams, games));
        List<PlayoffSeriesRecord> next = new ArrayList<>();
        if (completedRound == 1) {
            int ordinal = 0;
            for (String conference : series.stream().map(PlayoffSeriesRecord::conference).distinct().sorted().toList()) {
                List<PlayoffSeriesRecord> prior = series.stream().filter(s -> s.round() == 1 && s.conference().equals(conference)).toList();
                next.add(series(season, 2, conference, "D0", winner(prior, "D0_WC"), winner(prior, "D0_23"), rank,
                    ordinal, 0));
                next.add(series(season, 2, conference, "D1", winner(prior, "D1_WC"), winner(prior, "D1_23"), rank,
                    ordinal, 1));
                ordinal++;
            }
        } else if (completedRound == 2) {
            int ordinal = 0;
            for (String conference : series.stream().map(PlayoffSeriesRecord::conference).distinct().sorted().toList()) {
                List<PlayoffSeriesRecord> prior = series.stream().filter(s -> s.round() == 2 && s.conference().equals(conference)).toList();
                next.add(series(season, 3, conference, "CF", winner(prior, "D0"), winner(prior, "D1"), rank,
                    ordinal++, 0));
            }
        } else if (completedRound == 3) {
            List<PlayoffSeriesRecord> prior = series.stream().filter(s -> s.round() == 3).toList();
            List<String> conferences = prior.stream().map(PlayoffSeriesRecord::conference).sorted().toList();
            if (conferences.size() == 2) next.add(series(season, 4, "Final", "Cup", winner(prior, "CF", conferences.get(0)),
                winner(prior, "CF", conferences.get(1)), rank, 0, 0));
        }
        playoffs.saveSeries(next);
    }

    private void scheduleNextGames(int season, LocalDate date, LocalDate playoffStart, List<PlayoffSeriesRecord> series) {
        List<ScheduleGameRecord> scheduled = schedules.findSeasonByPhase(season, "PLAYOFF");
        Set<Long> played = games.findSeasonByPhase(season, "PLAYOFF").stream().map(GameRecord::id).collect(java.util.stream.Collectors.toSet());
        for (PlayoffSeriesRecord record : series.stream().filter(s -> !s.complete()).toList()) {
            List<ScheduleGameRecord> seriesGames = scheduled.stream().filter(g -> g.seriesId() == record.id())
                .sorted(Comparator.comparingInt(ScheduleGameRecord::seriesGameNumber)).toList();
            if (seriesGames.stream().anyMatch(g -> !played.contains(g.id()))) continue;
            int gameNumber = seriesGames.size() + 1;
            if (gameNumber > 7) throw new IllegalStateException("active playoff series has seven completed games");
            LocalDate gameDate = seriesGames.isEmpty() ? playoffStart : seriesGames.getLast().date()
                .plusDays(gameNumber == 4 && record.id() % 3 == 0 ? 1 : 2);
            if (gameDate.isBefore(date)) gameDate = date;
            boolean home = gameNumber == 1 || gameNumber == 2 || gameNumber == 5 || gameNumber == 7;
            long homeTeam = home ? record.homeTeamId() : record.awayTeamId();
            long awayTeam = home ? record.awayTeamId() : record.homeTeamId();
            long gameId = ((long) season << 32) | (0x60000000L + (record.id() & 0xffffL) * 10 + gameNumber);
            schedules.saveAll(List.of(new ScheduleGameRecord(gameId, season, gameDate, homeTeam, awayTeam,
                "evening", "PLAYOFF", record.id(), gameNumber)));
        }
    }

    private static PlayoffSeriesRecord series(int season, int round, String conference, String key, long first, long second,
            Map<Long, Integer> ranks, int conferenceIndex, int slot) {
        boolean firstHome = ranks.get(first) < ranks.get(second);
        long home = firstHome ? first : second, away = firstHome ? second : first;
        long id = ((long) season << 32) | (0x70000000L + round * 100L + conferenceIndex * 10L + slot);
        return new PlayoffSeriesRecord(id, season, round, conference, key, home, away, ranks.get(home), ranks.get(away),
            0, 0, "ACTIVE", null);
    }

    private static long winner(List<PlayoffSeriesRecord> series, String key) {
        return winner(series, key, null);
    }
    private static long winner(List<PlayoffSeriesRecord> series, String key, String conference) {
        return series.stream().filter(s -> s.bracketKey().equals(key)
            && (conference == null || s.conference().equals(conference))).findFirst().orElseThrow().winnerTeamId();
    }
    private static Map<Long, Integer> ranks(List<TeamStanding> standings) {
        Map<Long, Integer> rank = new HashMap<>();
        for (int i = 0; i < standings.size(); i++) rank.put(standings.get(i).teamId(), i + 1);
        return rank;
    }
    private record Club(long teamId, String conference, String division) {}
}
