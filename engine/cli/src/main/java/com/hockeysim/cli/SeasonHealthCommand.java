package com.hockeysim.cli;

import com.hockeysim.engine.ops.SeasonHealthService;
import com.hockeysim.engine.ops.SeasonStatsService;
import com.hockeysim.engine.ops.SeasonScheduleGenerator;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.storage.*;
import java.nio.file.Path;

final class SeasonHealthCommand {
    private SeasonHealthCommand() {}
    static void run(Path save, Path paramsDir) {
        var params = ParamsLoader.load(paramsDir);
        try (var connection = Database.open(save)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            var league = new SqliteLeagueRepository(connection).find()
                .orElseThrow(() -> new IllegalArgumentException("save has no league record"));
            var report = new SeasonHealthService().inspect(league.startSeason(),
                new SqliteTeamRepository(connection), new SqliteScheduleRepository(connection),
                new SqliteGameRepository(connection), new SeasonStatsService(new SqliteSeasonStatsRepository(connection)),
                new SqliteRosterSlotRepository(connection), new SqliteInjuredReserveRepository(connection),
                new SqliteFreeAgentRepository(connection), new SqlitePlayoffRepository(connection),
                new SqliteDailyRosterHistoryRepository(connection),
                SeasonScheduleGenerator.seasonStart(league.startSeason(), params.seasonSchedule()),
                SeasonScheduleGenerator.seasonStart(league.startSeason(), params.seasonSchedule())
                    .plusDays(params.seasonSchedule().regularSeasonEndOffsetDays()));
            System.out.println(report.toJson());
            System.out.println("Season health: " + (report.healthy() ? "PASS" : "FAIL"));
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("season health report failed", e);
        }
    }
}
