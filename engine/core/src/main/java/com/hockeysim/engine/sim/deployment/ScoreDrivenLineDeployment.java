package com.hockeysim.engine.sim.deployment;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

public final class ScoreDrivenLineDeployment implements LineDeployment {
    private static final int LATE_GAME_SECONDS = 300;

    @Override
    public DeploymentDecision deploy(DeploymentContext context) {
        int forwardIndex = preferredIndex(context.scoreDifferential(), context.secondsRemaining(),
            context.lines().forwardLines().size());
        int defenseIndex = preferredIndex(context.scoreDifferential(), context.secondsRemaining(),
            context.lines().defensePairs().size());
        if (context.homeLastChange() && context.opponentForwardLineIndex() == 0
                && context.lines().forwardLines().size() > 1 && context.scoreDifferential() == 0) {
            forwardIndex = 1;
        }
        forwardIndex = availableIndex(context.lines().forwardLines(), forwardIndex, context.unavailablePlayerIds());
        defenseIndex = availableIndex(context.lines().defensePairs(), defenseIndex, context.unavailablePlayerIds());
        return new DeploymentDecision(forwardIndex, defenseIndex,
            context.lines().forwardLines().get(forwardIndex).stream()
                .filter(id -> !context.unavailablePlayerIds().contains(id)).toList(),
            context.lines().defensePairs().get(defenseIndex).stream()
                .filter(id -> !context.unavailablePlayerIds().contains(id)).toList());
    }

    private int preferredIndex(int differential, int secondsRemaining, int count) {
        if (count == 1 || secondsRemaining > LATE_GAME_SECONDS) return 0;
        return differential < 0 ? 0 : differential > 0 ? count - 1 : 0;
    }

    private int availableIndex(List<List<Long>> units, int preferred, Set<Long> unavailable) {
        for (int offset = 0; offset < units.size(); offset++) {
            int index = (preferred + offset) % units.size();
            if (units.get(index).stream().noneMatch(unavailable::contains)) return index;
        }
        int bestIndex = -1;
        int bestAvailable = 0;
        for (int offset = 0; offset < units.size(); offset++) {
            int index = (preferred + offset) % units.size();
            int available = (int) units.get(index).stream().filter(id -> !unavailable.contains(id)).count();
            if (available > bestAvailable) {
                bestIndex = index;
                bestAvailable = available;
            }
        }
        if (bestIndex < 0) throw new IllegalStateException("no player remains available in any line unit");
        return bestIndex;
    }
}
