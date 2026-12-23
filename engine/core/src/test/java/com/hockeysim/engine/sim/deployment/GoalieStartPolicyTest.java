package com.hockeysim.engine.sim.deployment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.storage.ScheduleGameRecord;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GoalieStartPolicyTest {
    private final varHolder params = new varHolder();

    @Test
    void backupStartsAboutEightyPercentOfSecondBackToBackGames() {
        var first = new ScheduleGameRecord(1, 2026, LocalDate.of(2026, 10, 1), 10, 20, "evening");
        var second = new ScheduleGameRecord(2, 2026, LocalDate.of(2026, 10, 2), 30, 10, "evening");
        int backups = 0;
        for (long seed = 1; seed <= 1000; seed++) {
            if (policy().chooseStarter(10, second, 101, 102, List.of(first, second), Map.of(), params.value,
                    new RngStreams(seed).game(2026, 2)) == 102) backups++;
        }
        assertTrue(backups > 760 && backups < 840, "backup starts=" + backups);
    }

    @Test
    void recentWorkloadForcesBackupAndDecisionsRepeatByGameKey() {
        var current = new ScheduleGameRecord(6, 2026, LocalDate.of(2026, 10, 10), 10, 20, "evening");
        List<LocalDate> starts = List.of(LocalDate.of(2026, 10, 5), LocalDate.of(2026, 10, 6),
            LocalDate.of(2026, 10, 7), LocalDate.of(2026, 10, 8));
        var selected = policy().chooseStarter(10, current, 101, 102, List.of(current), Map.of(101L, starts),
            params.value, new RngStreams(76).game(2026, current.id()));
        assertEquals(102, selected);
        assertEquals(selected, policy().chooseStarter(10, current, 101, 102, List.of(current), Map.of(101L, starts),
            params.value, new RngStreams(76).game(2026, current.id())));
    }

    private GoalieStartPolicy policy() { return new GoalieStartPolicy(); }

    private static final class varHolder {
        private final com.hockeysim.engine.params.SeasonScheduleParams value = ParamsLoader.load(
            Path.of(System.getProperty("paramsDir"))).seasonSchedule();
    }
}
