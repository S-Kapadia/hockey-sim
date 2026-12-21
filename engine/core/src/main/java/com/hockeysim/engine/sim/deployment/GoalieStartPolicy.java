package com.hockeysim.engine.sim.deployment;

import com.hockeysim.engine.rng.GameRandom;
import com.hockeysim.engine.rng.Subsystem;
import com.hockeysim.engine.storage.ScheduleGameRecord;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;

/** E2 placeholder starter policy, to be revisited with E3 goalie workload decisions. */
public final class GoalieStartPolicy {
    public long chooseStarter(long teamId, ScheduleGameRecord current, long nominalStarterId, long backupId,
            List<ScheduleGameRecord> teamSchedule, GameRandom random) {
        boolean backToBack = teamSchedule.stream()
            .filter(game -> game.homeTeamId() == teamId || game.awayTeamId() == teamId)
            .filter(game -> game.date().isBefore(current.date()))
            .max(Comparator.comparing(ScheduleGameRecord::date).thenComparingLong(ScheduleGameRecord::id))
            .map(previous -> ChronoUnit.DAYS.between(previous.date(), current.date()) == 1)
            .orElse(false);
        if (backToBack) return backupId;
        return random.stream(Subsystem.GAME_GOALIE_STARTS, nominalStarterId).nextInt(6) == 0
            ? backupId : nominalStarterId;
    }
}
