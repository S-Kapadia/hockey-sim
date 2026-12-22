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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.LongFunction;

/** Runs the stored regular-season schedule in stable date/game-ID order. */
public final class RegularSeasonRunner {
    private final ScheduleRepository schedules;
    private final GameEngine engine;
    private final LongFunction<TeamController> controllers;
    private final Consumer<GameResult> resultWriter;
    private final Consumer<DomainEvent> eventPublisher;

    public RegularSeasonRunner(ScheduleRepository schedules, GameEngine engine,
            LongFunction<TeamController> controllers, Consumer<GameResult> resultWriter,
            Consumer<DomainEvent> eventPublisher) {
        this.schedules = Objects.requireNonNull(schedules);
        this.engine = Objects.requireNonNull(engine);
        this.controllers = Objects.requireNonNull(controllers);
        this.resultWriter = Objects.requireNonNull(resultWriter);
        this.eventPublisher = Objects.requireNonNull(eventPublisher);
    }

    public List<GameResult> runDate(int season, LocalDate date) {
        List<ScheduleGameRecord> games = schedules.findByDate(season, date).stream()
            .sorted(Comparator.comparingLong(ScheduleGameRecord::id)).toList();
        return simulate(games);
    }

    public List<GameResult> runSeason(int season) {
        List<ScheduleGameRecord> games = schedules.findSeason(season).stream()
            .sorted(Comparator.comparing(ScheduleGameRecord::date).thenComparingLong(ScheduleGameRecord::id)).toList();
        return simulate(games);
    }

    private List<GameResult> simulate(List<ScheduleGameRecord> games) {
        List<GameResult> completed = new ArrayList<>(games.size());
        for (ScheduleGameRecord game : games) {
            TeamController home = Objects.requireNonNull(controllers.apply(game.homeTeamId()), "home controller");
            TeamController away = Objects.requireNonNull(controllers.apply(game.awayTeamId()), "away controller");
            GameResult result = engine.simulate(new GameInput(game.id(), game.season(), game.date(),
                new TeamView(game.homeTeamId()), new TeamView(game.awayTeamId()), GameMode.REGULAR_SEASON), home, away);
            resultWriter.accept(result);
            eventPublisher.accept(new DomainEvent.GameFinal(result.gameId(), result.homeGoals(), result.awayGoals()));
            completed.add(result);
        }
        return List.copyOf(completed);
    }
}
