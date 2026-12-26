package com.hockeysim.api;

import com.hockeysim.engine.League;
import com.hockeysim.engine.calendar.AdvanceTarget;
import com.hockeysim.engine.event.DomainEvent;
import com.hockeysim.engine.ops.DailyRosterOperations;
import com.hockeysim.engine.ops.PlayoffSeriesService;
import com.hockeysim.engine.ops.RegularSeasonDayAdvanceHandler;
import com.hockeysim.engine.ops.RegularSeasonRunner;
import com.hockeysim.engine.ops.RosterRatingProvider;
import com.hockeysim.engine.ops.SeasonScheduleGenerator;
import com.hockeysim.engine.ops.SeasonTeam;
import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.sim.DefaultGameEngine;
import com.hockeysim.engine.storage.CalibrationRosterPlayer;
import com.hockeysim.engine.storage.Database;
import com.hockeysim.engine.storage.GameRepository;
import com.hockeysim.engine.storage.GameResultWriter;
import com.hockeysim.engine.storage.LeagueRecord;
import com.hockeysim.engine.storage.PlayoffRepository;
import com.hockeysim.engine.storage.ScheduleRepository;
import com.hockeysim.engine.storage.SqliteCalibrationRosterRepository;
import com.hockeysim.engine.storage.SqliteGameRepository;
import com.hockeysim.engine.storage.SqlitePlayoffRepository;
import com.hockeysim.engine.storage.SqliteScheduleRepository;
import com.hockeysim.engine.storage.SqliteTeamRepository;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Service;

@Service
public final class SimulationCoordinator implements AutoCloseable {
    public enum Operation { DAY, WEEK, REGULAR_SEASON, PLAYOFFS }
    public record Progress(String state, Operation operation, LocalDate currentDate, String phase,
            int completedDays, String message, boolean seasonComplete) {}

    private final LeagueService leagues;
    private final ExecutorService executor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "league-simulation");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, AtomicReference<Progress>> progressByLeague = new ConcurrentHashMap<>();

    public SimulationCoordinator(LeagueService leagues) { this.leagues = leagues; }

    public Progress start(String leagueId, Operation operation) {
        LeagueService.LeagueSummary summary = leagues.open(leagueId);
        if (!leagues.tryAcquireSimulationOwner(leagueId)) {
            throw new SimulationConflictException("A simulation is already running for this league.");
        }
        boolean seasonComplete;
        try {
            seasonComplete = leagues.isSeasonComplete(leagueId, summary.season());
        } catch (RuntimeException failure) {
            leagues.releaseSimulationOwner(leagueId);
            throw failure;
        }
        if (seasonComplete) {
            leagues.releaseSimulationOwner(leagueId);
            throw new SimulationConflictException("Season complete. No more simulations are available.");
        }
        AtomicReference<Progress> state = new AtomicReference<>(new Progress("RUNNING", operation,
            summary.currentDate(), summary.phase(), 0, "Simulation queued.", false));
        progressByLeague.put(leagueId, state);
        try {
            executor.submit(() -> {
                try {
                    simulate(leagueId, operation, state);
                } catch (Exception failure) {
                    state.updateAndGet(current -> new Progress("FAILED", operation, current.currentDate(), current.phase(),
                        current.completedDays(), failure.getMessage() == null ? "Simulation failed." : failure.getMessage(), false));
                } finally {
                    leagues.releaseSimulationOwner(leagueId);
                }
            });
        } catch (RejectedExecutionException rejected) {
            progressByLeague.remove(leagueId, state);
            leagues.releaseSimulationOwner(leagueId);
            throw new SimulationConflictException("The simulation service is shutting down.");
        }
        return state.get();
    }

    public Progress progress(String leagueId) {
        AtomicReference<Progress> current = progressByLeague.get(leagueId);
        if (current != null) return current.get();
        LeagueService.LeagueSummary summary = leagues.open(leagueId);
        boolean complete = leagues.isSeasonComplete(leagueId, summary.season());
        return new Progress(complete ? "COMPLETE" : "IDLE", null, summary.currentDate(), summary.phase(), 0,
            complete ? "Season complete." : null, complete);
    }

    private void simulate(String leagueId, Operation operation, AtomicReference<Progress> state) throws IOException, SQLException {
        Path save = leagues.savePathForSimulationOwner(leagueId);
        Params params = ParamsLoader.load(leagues.paramsDirectory());
        try (Connection connection = Database.open(save)) {
            League.open(connection);
            LeagueRecord record = new com.hockeysim.engine.storage.SqliteLeagueRepository(connection).find().orElseThrow();
            SqliteTeamRepository teams = new SqliteTeamRepository(connection);
            ScheduleRepository schedules = new SqliteScheduleRepository(connection);
            List<SeasonTeam> scheduleTeams = teams.findAllScheduleData().stream()
                .map(team -> new SeasonTeam(team.teamId(), team.conference(), team.division())).toList();
            schedules.saveSeasonIfAbsent(record.startSeason(), new SeasonScheduleGenerator().generate(scheduleTeams,
                record.startSeason(), params.seasonSchedule(), new RngStreams(record.seed())));

            var allRatings = new SqliteCalibrationRosterRepository(connection).findAllPlayerRatings();
            var gameEngine = new DefaultGameEngine(params, new RngStreams(record.seed()), ignored -> {},
                new RosterRatingProvider(allRatings, params.gamePlay()), ignored -> {});
            int season = record.startSeason();
            GameRepository games = new SqliteGameRepository(connection);
            PlayoffRepository playoffRecords = new SqlitePlayoffRepository(connection);
            PlayoffSeriesService playoffs = new PlayoffSeriesService(teams, schedules, games, playoffRecords);
            DailyRosterOperations daily = new DailyRosterOperations(connection, season, teams.findAllIds(), allRatings);
            Map<Long, com.hockeysim.engine.seam.TeamController> controllers = new TreeMap<>();
            LocalDate regularEnd = SeasonScheduleGenerator.seasonStart(record.startSeason(), params.seasonSchedule())
                .plusDays(params.seasonSchedule().regularSeasonEndOffsetDays());
            LocalDate playoffStart = regularEnd.plusDays(params.seasonSchedule().playoffStartDaysAfterEnd());

            try (RegularSeasonRunner runner = new RegularSeasonRunner(schedules, gameEngine, controllers::get,
                    new GameResultWriter(connection), ignored -> {}, Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors())),
                    false, games, params.seasonSchedule())) {
                runner.setDateOperations(date -> {}, (date, results) -> {
                    if (!results.isEmpty()) daily.afterGames(date, results);
                });
                RegularSeasonDayAdvanceHandler handler = new RegularSeasonDayAdvanceHandler(runner, date -> {
                    playoffs.advanceBeforeDay(season, date, playoffStart);
                    controllers.putAll(daily.beforeGames(date));
                });
                League league = League.open(connection, params.version(), (calendarDay, events) -> {
                    handler.onDay(calendarDay, events);
                    state.updateAndGet(previous -> new Progress("RUNNING", operation, calendarDay.date(),
                        calendarDay.phase().name(), previous.completedDays() + 1, "Simulating " + calendarDay.phase().name().toLowerCase().replace('_', ' ') + ".", false));
                });
                runOperation(league, operation, record.startSeason(), regularEnd, playoffRecords, daily, state);
            }
        }
    }

    private void runOperation(League league, Operation operation, int season, LocalDate regularEnd,
            PlayoffRepository playoffs, DailyRosterOperations daily, AtomicReference<Progress> state) {
        switch (operation) {
            case DAY -> advanceDays(league, 1, season, playoffs, state);
            case WEEK -> advanceDays(league, 7, season, playoffs, state);
            case REGULAR_SEASON -> {
                while (league.calendar().currentDate().isBefore(regularEnd) && !isComplete(playoffs, season)) {
                    advanceDays(league, 1, season, playoffs, state);
                }
            }
            case PLAYOFFS -> {
                int limit = 400;
                while (!isComplete(playoffs, season) && limit-- > 0) advanceDays(league, 1, season, playoffs, state);
                if (!isComplete(playoffs, season)) throw new IllegalStateException("Playoffs did not complete within 400 days.");
            }
        }
        boolean complete = isComplete(playoffs, season);
        if (complete) daily.finishSeason(league.calendar().currentDate());
        state.updateAndGet(previous -> new Progress(complete ? "COMPLETE" : "SUCCEEDED", operation,
            league.calendar().currentDate(), league.calendar().currentPhase().name(), previous.completedDays(),
            complete ? "Season complete." : "Simulation finished.", complete));
    }

    private static void advanceDays(League league, int days, int season, PlayoffRepository playoffs,
            AtomicReference<Progress> state) {
        for (int day = 0; day < days && !isComplete(playoffs, season); day++) {
            league.advance(new AdvanceTarget.Days(1));
        }
    }

    private static boolean isComplete(PlayoffRepository playoffs, int season) {
        List<com.hockeysim.engine.storage.PlayoffSeriesRecord> series = playoffs.findSeason(season);
        return series.size() == 15 && series.stream().allMatch(com.hockeysim.engine.storage.PlayoffSeriesRecord::complete);
    }

    @Override public void close() { executor.shutdownNow(); }
}
