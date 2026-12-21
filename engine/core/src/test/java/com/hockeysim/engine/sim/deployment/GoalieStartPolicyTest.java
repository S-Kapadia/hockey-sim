package com.hockeysim.engine.sim.deployment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.storage.ScheduleGameRecord;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class GoalieStartPolicyTest {
    @Test
    void startsBackupForSecondConsecutiveDayGameInConstructedSchedule() {
        var first = new ScheduleGameRecord(1, 2026, LocalDate.of(2026, 10, 1), 10, 20, "evening");
        var second = new ScheduleGameRecord(2, 2026, LocalDate.of(2026, 10, 2), 30, 10, "evening");
        long selected = new GoalieStartPolicy().chooseStarter(10, second, 101, 102, List.of(first, second),
            new RngStreams(22).game(2026, 2));
        assertEquals(102, selected);
    }

    @Test
    void restDecisionIsKeyedByGameAndStarter() {
        var policy = new GoalieStartPolicy();
        var schedule = java.util.stream.IntStream.range(0, 48)
            .mapToObj(day -> new ScheduleGameRecord(day + 1, 2026, LocalDate.of(2026, 10, 1).plusDays(day * 3L),
                10, 20, "evening")).toList();
        int backups = 0;
        int repeatedBackups = 0;
        for (var game : schedule) {
            long selected = policy.chooseStarter(10, game, 101, 102, schedule,
                new RngStreams(76).game(2026, game.id()));
            if (selected == 102) backups++;
            if (policy.chooseStarter(10, game, 101, 102, schedule,
                    new RngStreams(76).game(2026, game.id())) == 102) repeatedBackups++;
        }
        assertTrue(backups > 0 && backups < schedule.size());
        assertEquals(backups, repeatedBackups);
    }
}
