package com.hockeysim.engine.ops;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.hockeysim.engine.storage.GameRecord;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class StandingsServiceTest {
    @Test
    void suddenDeathWinnerFallsBackToFinalGameScoreWhenRegulationShootoutAttemptsAreTied() {
        var game = new GameRecord(1, LocalDate.of(2026, 10, 1), 1, 2, 4, 3, true, true, 3, 3);
        var standings = new StandingsService().compute(List.of(1L, 2L), List.of(game));
        assertEquals(1, standings.getFirst().teamId());
        assertEquals(2, standings.getFirst().points());
        assertEquals(0.0, standings.getFirst().headToHeadPointsPercentage());
        assertEquals(1, standings.get(1).overtimeLosses());
        assertEquals(0.0, standings.get(1).headToHeadPointsPercentage());
    }

    @Test
    void exposesHeadToHeadPointsPercentageWhenPrecedingTiebreakersAreEqual() {
        List<GameRecord> games = List.of(
            game(1, 1, 1, 2, 3, 0, false, false, 0, 0),
            game(2, 2, 2, 1, 1, 0, false, false, 0, 0));

        List<TeamStanding> table = standings.compute(List.of(1L, 2L), games);

        assertEquals(0.5, table.getFirst().headToHeadPointsPercentage());
        assertEquals(0.5, table.get(1).headToHeadPointsPercentage());
    }
    private final StandingsService standings = new StandingsService();

    @Test
    void calculatesRegulationAndOvertimeRecordsPointsAndL10() {
        List<GameRecord> games = List.of(
            game(1, 1, 1, 2, 3, 1, false, false, 0, 0),
            game(2, 2, 3, 1, 1, 2, true, false, 0, 0),
            game(3, 3, 1, 2, 2, 2, true, true, 0, 1),
            game(4, 4, 1, 3, 0, 1, false, false, 0, 0));

        TeamStanding first = standings.compute(List.of(1L, 2L, 3L), games).getFirst();

        assertEquals(4, first.gamesPlayed());
        assertEquals("2-1-1", first.record());
        assertEquals(1, first.regulationWins());
        assertEquals(2, first.regulationPlusOvertimeWins());
        assertEquals(5, first.points());
        assertEquals("2-1-1", first.lastTen());
    }

    @Test
    void fewerGamesPlayedRanksAheadWhenMidseasonPointsAreTied() {
        List<GameRecord> games = List.of(
            game(1, 1, 1, 3, 2, 0, false, false, 0, 0),
            game(2, 2, 2, 4, 1, 2, true, false, 0, 0),
            game(3, 3, 2, 5, 1, 2, true, false, 0, 0));

        List<TeamStanding> table = standings.compute(List.of(1L, 2L, 3L, 4L, 5L), games);

        assertEquals(1, table.get(0).teamId());
        assertEquals(2, table.get(0).points());
        assertEquals(1, table.get(0).gamesPlayed());
        TeamStanding teamTwo = table.stream().filter(row -> row.teamId() == 2).findFirst().orElseThrow();
        assertEquals(2, teamTwo.points());
        assertEquals(2, teamTwo.gamesPlayed());
        assertEquals(1, table.getFirst().teamId());
    }

    @Test
    void appliesRegulationWinsThenRowThenTotalWinsInTheSpecifiedOrder() {
        List<GameRecord> games = List.of(
            game(1, 1, 1, 3, 2, 0, false, false, 0, 0),
            game(2, 2, 4, 1, 1, 0, false, false, 0, 0),
            game(3, 3, 5, 2, 1, 2, true, false, 0, 0),
            game(4, 4, 6, 2, 2, 1, false, false, 0, 0),
            game(5, 5, 7, 8, 1, 1, true, true, 1, 0),
            game(6, 6, 9, 7, 2, 0, false, false, 0, 0),
            game(7, 7, 10, 11, 1, 2, true, false, 0, 0),
            game(8, 8, 10, 12, 1, 2, true, false, 0, 0));

        List<TeamStanding> table = standings.compute(
            java.util.stream.LongStream.rangeClosed(1, 12).boxed().toList(), games);
        List<Long> tiedLeaders = table.stream().filter(team -> team.points() == 2 && team.gamesPlayed() == 2)
            .map(TeamStanding::teamId).limit(4).toList();

        assertEquals(List.of(1L, 2L, 7L, 10L), tiedLeaders);
    }

    @Test
    void headToHeadDropsFirstExtraHomeGameInOddSeriesBeforeGoalDifferential() {
        List<GameRecord> games = List.of(
            game(1, 1, 1, 2, 1, 0, false, false, 0, 0),
            game(2, 2, 2, 1, 5, 0, false, false, 0, 0),
            game(3, 3, 1, 2, 1, 0, false, false, 0, 0),
            game(4, 4, 1, 3, 0, 1, false, false, 0, 0),
            game(5, 5, 2, 4, 1, 0, false, false, 0, 0));

        List<TeamStanding> table = standings.compute(List.of(1L, 2L, 3L, 4L), games);

        TeamStanding teamOne = table.stream().filter(row -> row.teamId() == 1).findFirst().orElseThrow();
        TeamStanding teamTwo = table.stream().filter(row -> row.teamId() == 2).findFirst().orElseThrow();
        assertEquals(teamOne.points(), teamTwo.points());
        assertEquals(teamOne.gamesPlayed(), teamTwo.gamesPlayed());
        assertEquals(teamOne.wins(), teamTwo.wins());
        assertEquals(teamOne.regulationWins(), teamTwo.regulationWins());
        assertEquals(teamOne.regulationPlusOvertimeWins(), teamTwo.regulationPlusOvertimeWins());
        assertEquals(2, table.get(0).teamId(), "after excluding team 1's first extra home game, goal differential breaks the tie");
    }

    @Test
    void threeClubTieUsesHeadToHeadPointsPercentage() {
        List<GameRecord> games = new java.util.ArrayList<>();
        long id = 1;
        int day = 1;
        for (long[] pair : List.of(new long[] {1, 2}, new long[] {1, 3}, new long[] {2, 3})) {
            for (int game = 0; game < 3; game++) {
                long home = game < 2 ? pair[0] : pair[1];
                long away = home == pair[0] ? pair[1] : pair[0];
                boolean teamOneWins = pair[0] == 1 && pair[1] == 3 ? game == 1 : game > 0;
                boolean homeWins = teamOneWins == (home == pair[0]);
                boolean overtime = false;
                games.add(game(id++, day++, home, away, homeWins ? 2 : 0, homeWins ? 0 : 2,
                    overtime, false, 0, 0));
            }
        }
        List<TeamStanding> table = standings.compute(List.of(1L, 2L, 3L), games);

        assertEquals(List.of(1L, 2L, 3L), table.stream().map(TeamStanding::teamId).sorted().toList());
        assertEquals(List.of(6, 6, 6), table.stream().map(TeamStanding::points).toList());
    }

    private static GameRecord game(long id, int day, long home, long away, int homeGoals, int awayGoals,
            boolean overtime, boolean shootout, int shootoutHome, int shootoutAway) {
        return new GameRecord(id, LocalDate.of(2026, 10, day), home, away, homeGoals, awayGoals,
            overtime, shootout, shootoutHome, shootoutAway);
    }
}
