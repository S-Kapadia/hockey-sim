package com.hockeysim.engine.ops;

import com.hockeysim.engine.event.DomainEvent;
import com.hockeysim.engine.seam.TeamController;
import com.hockeysim.engine.seam.TeamView;
import com.hockeysim.engine.sim.GameEngine;
import com.hockeysim.engine.sim.GameInput;
import com.hockeysim.engine.sim.GameMode;
import com.hockeysim.engine.sim.GameResult;
import com.hockeysim.engine.storage.ScheduleGameRecord;
import com.hockeysim.engine.storage.ScheduleRepository;
import com.hockeysim.engine.storage.GameRepository;
import com.hockeysim.engine.params.SeasonScheduleParams;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.LongFunction;

/** Runs each date's scheduled games as a deterministic batch. */
public final class RegularSeasonRunner implements AutoCloseable {
    private final ScheduleRepository schedules;
    private final GameEngine engine;
    private final LongFunction<TeamController> controllers;
    private final GameResultBatchWriter resultWriter;
    private final Consumer<DomainEvent> defaultEventPublisher;
    private final ExecutorService workers;
    private final int parallelism;
    private final boolean forceSequential;
    private final GameRepository gameResults;
    private final int goalieHistoryWindowDays;
    private java.util.function.Consumer<LocalDate> beforeDate = ignored -> {};
    private java.util.function.BiConsumer<LocalDate, List<GameResult>> afterDate = (ignored, results) -> {};
    private final java.util.Map<Long, List<LocalDate>> goalieStartDates = new java.util.TreeMap<>();
    private long regularSimulationNanos;
    private long playoffSimulationNanos;
    private long persistenceNanos;

    /** Compatibility constructor; writes results one by one in stable order. */
    public RegularSeasonRunner(ScheduleRepository schedules, GameEngine engine,
            LongFunction<TeamController> controllers, Consumer<GameResult> resultWriter,
            Consumer<DomainEvent> eventPublisher) {
        this(schedules, engine, controllers, results -> results.forEach(resultWriter), eventPublisher,
            Math.max(1, Runtime.getRuntime().availableProcessors()), false);
    }

    public RegularSeasonRunner(ScheduleRepository schedules, GameEngine engine,
            LongFunction<TeamController> controllers, GameResultBatchWriter resultWriter,
            Consumer<DomainEvent> eventPublisher, int parallelism, boolean forceSequential) {
        this(schedules, engine, controllers, resultWriter, eventPublisher, parallelism, forceSequential, null, null);
    }

    public RegularSeasonRunner(ScheduleRepository schedules, GameEngine engine,
            LongFunction<TeamController> controllers, GameResultBatchWriter resultWriter,
            Consumer<DomainEvent> eventPublisher, int parallelism, boolean forceSequential,
            GameRepository gameResults, SeasonScheduleParams seasonParams) {
        this.schedules = Objects.requireNonNull(schedules);
        this.engine = Objects.requireNonNull(engine);
        this.controllers = Objects.requireNonNull(controllers);
        this.resultWriter = Objects.requireNonNull(resultWriter);
        this.defaultEventPublisher = Objects.requireNonNull(eventPublisher);
        if (parallelism < 1) throw new IllegalArgumentException("parallelism must be positive");
        this.parallelism = parallelism;
        this.forceSequential = forceSequential;
        this.gameResults = gameResults;
        this.goalieHistoryWindowDays = seasonParams == null ? 0 : seasonParams.goalieWorkloadWindowDays();
        if ((gameResults == null) != (seasonParams == null)) {
            throw new IllegalArgumentException("game results and season params must be supplied together");
        }
        this.workers = Executors.newFixedThreadPool(parallelism, daemonThreadFactory());
    }

    public List<GameResult> runDate(int season, LocalDate date) {
        return runDate(season, date, defaultEventPublisher);
    }

    public List<GameResult> runDate(int season, LocalDate date, Consumer<DomainEvent> eventPublisher) {
        List<ScheduleGameRecord> seasonSchedule = schedules.findSeason(season).stream()
            .sorted(Comparator.comparing(ScheduleGameRecord::date).thenComparingLong(ScheduleGameRecord::id)).toList();
        List<ScheduleGameRecord> games = schedules.findByDate(season, date).stream()
            .sorted(Comparator.comparingLong(ScheduleGameRecord::id)).toList();
        return simulate(date, games, seasonSchedule, eventPublisher);
    }

    public List<GameResult> runSeason(int season) {
        List<ScheduleGameRecord> games = schedules.findSeason(season).stream()
            .sorted(Comparator.comparing(ScheduleGameRecord::date).thenComparingLong(ScheduleGameRecord::id)).toList();
        List<GameResult> all = new ArrayList<>(games.size());
        int index = 0;
        while (index < games.size()) {
            LocalDate date = games.get(index).date();
            int end = index + 1;
            while (end < games.size() && games.get(end).date().equals(date)) end++;
            all.addAll(simulate(date, games.subList(index, end), games, defaultEventPublisher));
            index = end;
        }
        return List.copyOf(all);
    }

    public boolean parallelEnabled() { return !forceSequential && parallelism > 1; }
    public int parallelism() { return parallelism; }
    public double regularSimulationSeconds() { return regularSimulationNanos / 1_000_000_000.0; }
    public double playoffSimulationSeconds() { return playoffSimulationNanos / 1_000_000_000.0; }
    public double persistenceSeconds() { return persistenceNanos / 1_000_000_000.0; }

    public void setDateOperations(java.util.function.Consumer<LocalDate> before,
            java.util.function.BiConsumer<LocalDate, List<GameResult>> after) {
        this.beforeDate = Objects.requireNonNull(before);
        this.afterDate = Objects.requireNonNull(after);
    }

    private List<GameResult> simulate(LocalDate date, List<ScheduleGameRecord> games, List<ScheduleGameRecord> seasonSchedule,
            Consumer<DomainEvent> eventPublisher) {
        List<GameResult> ordered = resultWriter.runDate(() -> beforeDate.accept(date), () -> {
            java.util.Map<Long, List<LocalDate>> starts;
            if (gameResults != null && !games.isEmpty()) {
                java.util.Map<Long, List<LocalDate>> loaded = new java.util.TreeMap<>();
                gameResults.findGoalieStarts(games.getFirst().season(), date.minusDays(goalieHistoryWindowDays), date)
                    .forEach(start -> loaded.computeIfAbsent(start.playerId(), ignored -> new ArrayList<>()).add(start.date()));
                starts = loaded.entrySet().stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                    java.util.Map.Entry::getKey, entry -> List.copyOf(entry.getValue())));
            } else {
                starts = goalieStartDates.entrySet().stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                    java.util.Map.Entry::getKey, entry -> List.copyOf(entry.getValue())));
            }
            long simulationStarted = System.nanoTime();
            List<GameResult> completed = parallelEnabled() ? simulateParallel(games, seasonSchedule, starts)
                : simulateSequential(games, seasonSchedule, starts);
            long simulationElapsed = System.nanoTime() - simulationStarted;
            if (!games.isEmpty() && games.getFirst().phase().equals("PLAYOFF")) playoffSimulationNanos += simulationElapsed;
            else regularSimulationNanos += simulationElapsed;
            List<GameResult> results = completed.stream().sorted(Comparator.comparingLong(GameResult::gameId)).toList();
            if (gameResults == null) results.forEach(result -> result.goalieStats().stream().filter(stat -> stat.started())
                .forEach(stat -> goalieStartDates.computeIfAbsent(stat.playerId(), ignored -> new ArrayList<>()).add(result.date())));
            return results;
        }, results -> afterDate.accept(date, results));
        persistenceNanos = (long) (resultWriter.persistenceSeconds() * 1_000_000_000.0);
        for (GameResult result : ordered) {
            eventPublisher.accept(new DomainEvent.GameFinal(result.gameId(), result.homeGoals(), result.awayGoals()));
        }
        return ordered;
    }

    private List<GameResult> simulateSequential(List<ScheduleGameRecord> games, List<ScheduleGameRecord> seasonSchedule,
            java.util.Map<Long, List<LocalDate>> goalieStarts) {
        List<GameResult> results = new ArrayList<>(games.size());
        for (ScheduleGameRecord game : games) results.add(simulateOne(game, seasonSchedule, goalieStarts));
        return results;
    }

    private List<GameResult> simulateParallel(List<ScheduleGameRecord> games, List<ScheduleGameRecord> seasonSchedule,
            java.util.Map<Long, List<LocalDate>> goalieStarts) {
        List<Callable<GameResult>> tasks = games.stream().sorted(Comparator.comparingLong(ScheduleGameRecord::id))
            .<Callable<GameResult>>map(game -> () -> simulateOne(game, seasonSchedule, goalieStarts)).toList();
        try {
            List<Future<GameResult>> futures = workers.invokeAll(tasks);
            List<GameResult> results = new ArrayList<>(futures.size());
            for (Future<GameResult> future : futures) results.add(future.get());
            return results;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while simulating date batch", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            throw new IllegalStateException("game simulation failed", cause);
        }
    }

    private GameResult simulateOne(ScheduleGameRecord game, List<ScheduleGameRecord> seasonSchedule,
            java.util.Map<Long, List<LocalDate>> goalieStarts) {
        TeamController home = Objects.requireNonNull(controllers.apply(game.homeTeamId()), "home controller");
        TeamController away = Objects.requireNonNull(controllers.apply(game.awayTeamId()), "away controller");
        return engine.simulate(new GameInput(game.id(), game.season(), game.date(),
            new TeamView(game.homeTeamId()), new TeamView(game.awayTeamId()), GameMode.valueOf(game.phase()),
            seasonSchedule, goalieStarts), home, away);
    }

    private ThreadFactory daemonThreadFactory() {
        AtomicInteger number = new AtomicInteger();
        return task -> {
            Thread thread = new Thread(task, "hockey-game-sim-" + number.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

    @Override public void close() { workers.shutdown(); }
}
