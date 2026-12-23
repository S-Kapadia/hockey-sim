package com.hockeysim.engine.sim;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.seam.*;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Explicit opt-in baseline for the E3 per-game performance report. */
class GameSimulationBenchmarkTest {
    private static final int WARMUP_GAMES = 50;
    private static final int MEASURED_GAMES = 500;

    @Test
    @Tag("performance")
    void measuresPerGameSimulationCost() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        var engine = new DefaultGameEngine(params, new RngStreams(730031));
        TeamController home = controller(10);
        TeamController away = controller(100);
        long totalGoals = 0;

        for (int game = 1; game <= WARMUP_GAMES; game++) {
            totalGoals += simulate(engine, game, home, away).goals().size();
        }

        long[] elapsedNanos = new long[MEASURED_GAMES];
        for (int game = 1; game <= MEASURED_GAMES; game++) {
            long started = System.nanoTime();
            totalGoals += simulate(engine, WARMUP_GAMES + game, home, away).goals().size();
            elapsedNanos[game - 1] = System.nanoTime() - started;
        }
        Arrays.sort(elapsedNanos);
        double meanMs = Arrays.stream(elapsedNanos).average().orElseThrow() / 1_000_000.0;
        double medianMs = elapsedNanos[MEASURED_GAMES / 2] / 1_000_000.0;
        double p95Ms = elapsedNanos[(int) Math.ceil(MEASURED_GAMES * .95) - 1] / 1_000_000.0;
        double gamesPerSecond = 1_000.0 / meanMs;

        System.out.printf(Locale.ROOT,
            "E3 per-game baseline: java=%s vm=%s os=%s/%s processors=%d warmup=%d measured=%d " +
                "mean_ms=%.3f median_ms=%.3f p95_ms=%.3f games_per_second=%.1f goals=%d%n",
            System.getProperty("java.version"), System.getProperty("java.vm.name"),
            System.getProperty("os.name"), System.getProperty("os.arch"),
            Runtime.getRuntime().availableProcessors(), WARMUP_GAMES, MEASURED_GAMES,
            meanMs, medianMs, p95Ms, gamesPerSecond, totalGoals);
        assertTrue(meanMs > 0 && p95Ms >= medianMs && totalGoals > 0);
    }

    private static GameResult simulate(DefaultGameEngine engine, int game, TeamController home, TeamController away) {
        return engine.simulate(new GameInput(game, 2026, LocalDate.of(2026, 10, 1).plusDays(game % 180),
            new TeamView(1), new TeamView(2), GameMode.REGULAR_SEASON), home, away);
    }

    private static TeamController controller(long base) {
        LineAssignment lines = new LineAssignment(
            List.of(List.of(base, base + 1, base + 2), List.of(base + 3, base + 4, base + 5),
                List.of(base + 6, base + 7, base + 8), List.of(base + 9, base + 10, base + 11)),
            List.of(List.of(base + 12, base + 13), List.of(base + 14, base + 15),
                List.of(base + 16, base + 17)), base + 18, base + 19);
        return new TeamController() {
            public LineAssignment chooseLines(TeamView view) { return lines; }
            public CallupDecision chooseCallups(TeamView view) { return new CallupDecision(); }
            public TradeOutcome respondToTrade(TeamView view, TradeProposal proposal) {
                throw new UnsupportedOperationException();
            }
            public SigningDecision chooseSignings(TeamView view) { return new SigningDecision(); }
            public DraftPickDecision chooseDraftPick(TeamView view) { return new DraftPickDecision(); }
        };
    }
}
