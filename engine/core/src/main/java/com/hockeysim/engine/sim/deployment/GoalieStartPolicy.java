package com.hockeysim.engine.sim.deployment;

import com.hockeysim.engine.params.SeasonScheduleParams;
import com.hockeysim.engine.rng.GameRandom;
import com.hockeysim.engine.rng.Subsystem;
import com.hockeysim.engine.storage.ScheduleGameRecord;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Schedule-aware, keyed goalie start decisions. */
public final class GoalieStartPolicy {
    public long chooseStarter(long teamId, ScheduleGameRecord current, long nominalStarterId, long backupId,
            List<ScheduleGameRecord> teamSchedule, Map<Long, List<java.time.LocalDate>> startDates,
            SeasonScheduleParams params, GameRandom random) {
        boolean backToBack = teamSchedule.stream()
            .filter(game -> (game.homeTeamId() == teamId || game.awayTeamId() == teamId)
                && game.date().isBefore(current.date()))
            .max(Comparator.comparing(ScheduleGameRecord::date).thenComparingLong(ScheduleGameRecord::id))
            .map(previous -> ChronoUnit.DAYS.between(previous.date(), current.date()) == 1).orElse(false);
        var choice = random.stream(Subsystem.GAME_GOALIE_STARTS, "team:" + teamId);
        if (backToBack && choice.nextDouble() < params.backupStartProbabilityOnBackToBack()) return backupId;
        long workload = startDates.getOrDefault(nominalStarterId, List.of()).stream()
            .filter(date -> date.isBefore(current.date())
                && ChronoUnit.DAYS.between(date, current.date()) < params.goalieWorkloadWindowDays()).count();
        if (workload >= params.goalieWorkloadStarts() || choice.nextDouble() < params.randomStarterRestProbability()) {
            return backupId;
        }
        return nominalStarterId;
    }
}
