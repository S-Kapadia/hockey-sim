package com.hockeysim.engine.sim.deployment;

import com.hockeysim.engine.seam.TeamView;
import java.util.Set;

public record DeploymentContext(TeamView team, TeamView opponent, int scoreDifferential, int secondsRemaining,
        int ownSkaters, int opponentSkaters, Set<Long> unavailablePlayerIds, boolean homeLastChange) {
    public DeploymentContext {
        unavailablePlayerIds = Set.copyOf(unavailablePlayerIds);
        if (secondsRemaining < 0 || ownSkaters < 1 || opponentSkaters < 1) {
            throw new IllegalArgumentException("invalid deployment context");
        }
    }
}
