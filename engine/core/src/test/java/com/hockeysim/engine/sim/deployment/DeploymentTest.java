package com.hockeysim.engine.sim.deployment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.hockeysim.engine.seam.LineAssignment;
import com.hockeysim.engine.seam.TeamView;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DeploymentTest {
    private final LineAssignment lines = new LineAssignment(
        List.of(List.of(1L, 2L, 3L), List.of(4L, 5L, 6L)),
        List.of(List.of(7L, 8L), List.of(9L, 10L)), 11L, 12L);

    @Test
    void separateForwardAndDefenseClocksSetTheNextSegmentBoundary() {
        var clocks = new SeparateShiftClocks(new ShiftClock(45), new ShiftClock(52));
        assertEquals(45, clocks.nextBoundarySeconds(60));
        assertEquals(45, clocks.nextBoundarySeconds(45));
        assertEquals(45, clocks.forwards().secondsRemaining());
        assertEquals(52, clocks.defensemen().secondsRemaining());
        assertEquals(true, clocks.forwards().advance(45));
        assertEquals(0, clocks.forwards().secondsRemaining());
        assertEquals(52, clocks.defensemen().secondsRemaining());
        assertEquals(false, clocks.defensemen().advance(45));
        assertEquals(7, clocks.defensemen().secondsRemaining());
        assertEquals(true, clocks.defensemen().advance(7));
        assertEquals(0, clocks.defensemen().secondsRemaining());
    }

    @Test
    void deploymentUsesScoreStateHomeLastChangeAndInjuryAvailability() {
        var deployer = new ScoreDrivenLineDeployment();
        var context = new DeploymentContext(new TeamView(1), new TeamView(2), lines, 0, 0,
            250, 5, 5, Set.of(), true);
        assertEquals(1, deployer.deploy(context).forwardLineIndex());

        var trailing = new DeploymentContext(new TeamView(1), new TeamView(2), lines, 0, -1,
            250, 5, 5, Set.of(), false);
        assertEquals(0, deployer.deploy(trailing).forwardLineIndex());

        var injured = new DeploymentContext(new TeamView(1), new TeamView(2), lines, 0, 0,
            250, 5, 5, Set.of(4L), true);
        assertEquals(0, deployer.deploy(injured).forwardLineIndex());
    }

    @Test
    void homeLastChangeMatchesOpponentAtStoppageAndRefillsAroundInjuredLine() {
        var deployer = new ScoreDrivenLineDeployment();
        var home = deployer.deploy(new DeploymentContext(new TeamView(1), new TeamView(2), lines, 0, 0,
            240, 5, 5, Set.of(), true));
        var away = deployer.deploy(new DeploymentContext(new TeamView(2), new TeamView(1), lines, 0, 0,
            240, 5, 5, Set.of(), false));
        assertEquals(1, home.forwardLineIndex());
        assertEquals(0, away.forwardLineIndex());
        var refill = deployer.deploy(new DeploymentContext(new TeamView(1), new TeamView(2), lines, 0, 0,
            240, 5, 5, Set.of(4L), true));
        assertEquals(0, refill.forwardLineIndex());
        assertFalse(refill.forwards().contains(4L));
    }

    @Test
    void matchupStrengthCanPutTheHomeLineAgainstTheOpponentRank() {
        var deployer = new ScoreDrivenLineDeployment(0.5);
        var matchup = deployer.deploy(new DeploymentContext(new TeamView(1), new TeamView(2), lines, 1, 0,
            240, 5, 5, Set.of(), true));
        assertEquals(1, matchup.forwardLineIndex());
    }

    @Test
    void partialUnitsRemainAvailableWhenEveryLineHasAnInjury() {
        var deployer = new ScoreDrivenLineDeployment();
        var decision = deployer.deploy(new DeploymentContext(new TeamView(1), new TeamView(2), lines, 0, 0,
            240, 5, 5, Set.of(1L, 4L, 7L, 9L), false));
        assertEquals(0, decision.forwardLineIndex());
        assertEquals(List.of(2L, 3L), decision.forwards());
        assertEquals(List.of(8L), decision.defensemen());
    }

    @Test
    void rejectsLineAssignmentsWithDuplicatePlayers() {
        assertThrows(IllegalArgumentException.class, () -> new LineAssignment(
            List.of(List.of(1L, 2L, 3L), List.of(3L, 4L, 5L)), List.of(List.of(6L, 7L)), 8L, 9L));
    }
}
