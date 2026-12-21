package com.hockeysim.engine.sim.deployment;

import java.util.List;

public record DeploymentDecision(int forwardLineIndex, int defensePairIndex, List<Long> forwards,
        List<Long> defensemen) {
    public DeploymentDecision {
        forwards = List.copyOf(forwards);
        defensemen = List.copyOf(defensemen);
    }
}
