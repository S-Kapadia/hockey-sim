package com.hockeysim.engine.sim;

import static org.junit.jupiter.api.Assertions.*;

import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.seam.*;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class DefaultGameEngineTest {
    @Test void simulatesACompleteDeterministicGameWithValidSummary() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        var engine = new DefaultGameEngine(params, new RngStreams(12345));
        var input = new GameInput(1, 2026, LocalDate.of(2026, 10, 1), new TeamView(1), new TeamView(2), GameMode.REGULAR_SEASON);
        GameResult first = engine.simulate(input, controller(10), controller(100));
        GameResult second = engine.simulate(input, controller(10), controller(100));
        assertEquals(first, second);
        assertTrue(first.homeGoals() != first.awayGoals());
        assertEquals(first.goals().size(), first.goals().stream().filter(g -> g.gameId() == input.gameId()).count());
        assertEquals(2, first.teamStats().size());
        assertEquals(first.summary().homeShots(), first.teamStats().get(0).shots());
        assertEquals(first.summary().awayShots(), first.teamStats().get(1).shots());
        assertEquals(5, first.summary().shotsByDangerTier().size());
        System.out.printf("E2 sample game: %d-%d, SOG %d-%d, attempts %d-%d, PP %d/%d; scoring=%s; danger=%s%n",
            first.homeGoals(), first.awayGoals(), first.summary().homeShots(), first.summary().awayShots(),
            first.summary().homeAttempts(), first.summary().awayAttempts(), first.summary().powerPlayGoals(),
            first.summary().powerPlayOpportunities(), first.summary().scoringPlays(), first.summary().shotsByDangerTier());
    }

    @Test void playoffOvertimeUsesFiveSkatersAndNeverUsesShootout() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        boolean overtimeSeen = false;
        for (int id=1; id<=40 && !overtimeSeen; id++) {
            var input = new GameInput(id, 2026, LocalDate.of(2026, 10, 1), new TeamView(1), new TeamView(2), GameMode.PLAYOFF);
            var result = new DefaultGameEngine(params, new RngStreams(7)).simulate(input, controller(10), controller(100));
            if (result.wentToOvertime()) {
                overtimeSeen = true;
                assertFalse(result.wentToShootout());
                assertEquals(5, result.summary().overtimeSkatersPerSide());
                assertTrue(result.summary().overtimeSeconds() > 0);
            }
        }
        assertTrue(overtimeSeen, "fixed seed sample should exercise a playoff OT");
    }

    @Test void reportsOneThousandGameLeagueMeansAgainstLoadedD2cRates() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        var engine = new DefaultGameEngine(params, new RngStreams(92317));
        long goals = 0, shots = 0, ppGoals = 0, ppOps = 0;
        for (int id=1; id<=1000; id++) {
            var input = new GameInput(id, 2026, LocalDate.of(2026, 10, 1).plusDays(id % 180),
                new TeamView(1), new TeamView(2), GameMode.REGULAR_SEASON);
            var result = engine.simulate(input, controller(10), controller(100));
            goals += result.homeGoals() + result.awayGoals();
            shots += result.summary().homeShots() + result.summary().awayShots();
            ppGoals += result.summary().powerPlayGoals(); ppOps += result.summary().powerPlayOpportunities();
        }
        System.out.printf("E2 1000 games: goals/game=%.3f shots/game=%.3f PP%%=%.2f%% (D2c 5v5 attempts/60=%.3f, PP opp/team/game=%.3f)%n",
            goals / 1000.0, shots / 1000.0, 100.0 * ppGoals / ppOps,
            params.baseRates().shotAttemptsPer60().get("5v5/tied").central(),
            params.baseRates().ppOpportunitiesPerTeamGame().get("all").central());
        assertTrue(goals > 0 && shots > 0);
    }

    private static TeamController controller(long base) {
        LineAssignment lines = new LineAssignment(List.of(List.of(base,base+1,base+2), List.of(base+3,base+4,base+5),
            List.of(base+6,base+7,base+8), List.of(base+9,base+10,base+11)),
            List.of(List.of(base+12,base+13),List.of(base+14,base+15),List.of(base+16,base+17)),base+18,base+19);
        return new TeamController() {
            public LineAssignment chooseLines(TeamView view) { return lines; }
            public CallupDecision chooseCallups(TeamView view) { return new CallupDecision(); }
            public TradeOutcome respondToTrade(TeamView view, TradeProposal p) { throw new UnsupportedOperationException(); }
            public SigningDecision chooseSignings(TeamView view) { return new SigningDecision(); }
            public DraftPickDecision chooseDraftPick(TeamView view) { return new DraftPickDecision(); }
        };
    }
}
