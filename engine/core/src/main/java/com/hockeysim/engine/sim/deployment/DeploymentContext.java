package com.hockeysim.engine.sim.deployment;

import com.hockeysim.engine.seam.TeamView;
import com.hockeysim.engine.seam.LineAssignment;
import java.util.Set;

public record DeploymentContext(TeamView team, TeamView opponent, LineAssignment lines,
        int opponentForwardLineIndex, int scoreDifferential, int secondsRemaining,
        int ownSkaters, int opponentSkaters, Set<Long> unavailablePlayerIds, boolean homeLastChange) {
    public DeploymentContext {
        unavailablePlayerIds = Set.copyOf(unavailablePlayerIds);
        if (opponentForwardLineIndex < 0) throw new IllegalArgumentException("opponent line index cannot be negative");
        if (secondsRemaining < 0 || ownSkaters < 1 || opponentSkaters < 1) {
            throw new IllegalArgumentException("invalid deployment context");
        }
    }
}
