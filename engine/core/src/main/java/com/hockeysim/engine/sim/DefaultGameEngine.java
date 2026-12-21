package com.hockeysim.engine.sim;

import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.rng.GameRandom;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.rng.Subsystem;
import com.hockeysim.engine.sim.penalties.D2cPenaltyModel;
import com.hockeysim.engine.sim.penalties.PenaltyContext;
import com.hockeysim.engine.sim.penalties.PenaltyOutcome;
import com.hockeysim.engine.seam.LineAssignment;
import com.hockeysim.engine.seam.TeamController;
import com.hockeysim.engine.sim.deployment.DeploymentContext;
import com.hockeysim.engine.sim.deployment.DeploymentDecision;
import com.hockeysim.engine.sim.deployment.ScoreDrivenLineDeployment;
import com.hockeysim.engine.sim.shots.*;
import java.util.*;
import java.util.function.Consumer;

/** Deterministic E2 game loop. State and model choices are local to one game. */
public final class DefaultGameEngine implements GameEngine, SegmentLoop {
    private final Params params;
    private final RngStreams random;
    private final Consumer<String> warning;

    public DefaultGameEngine(Params params, RngStreams random) { this(params, random, message -> {}); }
    public DefaultGameEngine(Params params, RngStreams random, Consumer<String> warning) {
        this.params = Objects.requireNonNull(params); this.random = Objects.requireNonNull(random);
        this.warning = Objects.requireNonNull(warning);
    }

    @Override public GameResult simulate(GameInput input, TeamController home, TeamController away) {
        LineAssignment h = home.chooseLines(input.home()), a = away.chooseLines(input.away());
        GameRandom game = random.game(input.season(), input.gameId());
        D2cAttemptVolumeModel volume = new D2cAttemptVolumeModel(params.baseRates(), params.gamePlay(), Map.of(), warning);
        AdjustedAttemptOutcomeModel outcome = new AdjustedAttemptOutcomeModel(params.baseRates(), params.gamePlay(), Map.of(), Map.of(), warning);
        D2cDangerTierModel danger = new D2cDangerTierModel(params.baseRates(), params.gamePlay(), Map.of(), warning);
        D2cGoalModel goalsModel = new D2cGoalModel(params.baseRates(), params.gamePlay(), Map.of(), warning);
        WeightedShooterSelector shooter = new WeightedShooterSelector(params.baseRates(),
            params.gamePlay().defaultDefenderAttemptShare(), warning);
        int[] score = {0, 0}, attempts = {0, 0}, shots = {0, 0};
        int[] ppRemaining = {0, 0}, ppOps = {0, 0}, ppGoals = {0, 0};
        EnumMap<DangerTier,Integer> tierShots = new EnumMap<>(DangerTier.class);
        for (DangerTier tier : DangerTier.values()) tierShots.put(tier, 0);
        List<GoalEvent> events = new ArrayList<>();
        List<ScoringPlay> plays = new ArrayList<>();
        Map<Long,int[]> skater = new TreeMap<>();
        List<Long> homePlayers = skaters(h), awayPlayers = skaters(a);
        homePlayers.forEach(id -> skater.put(id, new int[8])); awayPlayers.forEach(id -> skater.put(id, new int[8]));
        int totalRegulation = 3600;
        int period = 1;
        int remaining = 1200;
        int elapsed = 0;
        while (elapsed < totalRegulation) {
            int dt = Math.min(45, Math.min(remaining, totalRegulation - elapsed));
            segment(input, game, volume, outcome, danger, goalsModel, shooter, h, a, score, attempts, shots,
                skater, events, plays, tierShots, period, remaining, dt, false, ppRemaining, ppOps, ppGoals);
            elapsed += dt; remaining -= dt;
            if (remaining == 0 && elapsed < totalRegulation) { period++; remaining = 1200; }
        }
        boolean ot = false, so = false;
        int shootoutHomeGoals = 0, shootoutAwayGoals = 0;
        int overtimeSeconds = 0;
        if (score[0] == score[1]) {
            ot = true;
            if (input.mode() == GameMode.PLAYOFF) {
                int otPeriod = 4;
                while (score[0] == score[1]) {
                    remaining = 1200;
                    while (remaining > 0 && score[0] == score[1]) {
                        int dt = Math.min(45, remaining);
                        segment(input, game, volume, outcome, danger, goalsModel, shooter, h, a, score, attempts, shots,
                            skater, events, plays, tierShots, otPeriod, remaining, dt, false, ppRemaining, ppOps, ppGoals);
                        overtimeSeconds += dt;
                        remaining -= dt;
                    }
                    otPeriod++;
                }
            } else {
                remaining = 300;
                while (remaining > 0 && score[0] == score[1]) {
                    int dt = Math.min(45, remaining);
                    segment(input, game, volume, outcome, danger, goalsModel, shooter, h, a, score, attempts, shots,
                        skater, events, plays, tierShots, 4, remaining, dt, true, ppRemaining, ppOps, ppGoals);
                    overtimeSeconds += dt;
                    remaining -= dt;
                }
            }
            if (score[0] == score[1] && input.mode() == GameMode.REGULAR_SEASON) {
                so = true;
                int[] shoot = shootout(game, h, a, score);
                shootoutHomeGoals = shoot[0]; shootoutAwayGoals = shoot[1];
                if (score[0] == score[1]) { // sudden death is bounded only by a keyed eventual decision
                    int round = 0;
                    while (score[0] == score[1]) {
                        var r = game.stream(Subsystem.GAME_SHOOTOUT, "sudden:" + round++);
                        int side = round % 2 == 1 ? 0 : 1;
                        if (r.nextDouble() < .33) score[side]++;
                    }
                }
                if (score[0] > score[1]) score[0] = score[1] + 1; else score[1] = score[0] + 1;
                // Record shootout goals separately from regulation/OT goal events.
                plays.add(new ScoringPlay(5, 0, score[0] > score[1] ? input.home().teamId() : input.away().teamId(),
                    score[0] > score[1] ? h.startingGoalieId() : a.startingGoalieId(), OptionalLong.empty(), OptionalLong.empty(),
                    Strength.EVEN_STRENGTH, "Shootout " + shoot[0] + "-" + shoot[1]));
            }
        }
        List<SkaterGameStats> stats = new ArrayList<>();
        for (long id : homePlayers) stats.add(stat(input, input.home().teamId(), id, skater.get(id)));
        for (long id : awayPlayers) stats.add(stat(input, input.away().teamId(), id, skater.get(id)));
        List<TeamGameStats> teamStats = List.of(new TeamGameStats(input.gameId(), input.home().teamId(), score[0], score[1], attempts[0], shots[0], 0, 0, ppOps[0], ppGoals[0], ppOps[1], ppGoals[1], 0, 0, 0, 0, 0),
            new TeamGameStats(input.gameId(), input.away().teamId(), score[1], score[0], attempts[1], shots[1], 0, 0, ppOps[1], ppGoals[1], ppOps[0], ppGoals[0], 0, 0, 0, 0, 0));
        GameSummary summary = new GameSummary(plays, List.of(), shootoutHomeGoals, shootoutAwayGoals, tierShots, attempts[0], attempts[1], shots[0], shots[1],
            overtimeSeconds, input.mode() == GameMode.PLAYOFF && ot ? 5 : input.mode() == GameMode.REGULAR_SEASON && ot ? 3 : 0,
            ppOps[0] + ppOps[1], ppGoals[0] + ppGoals[1]);
        return new GameResult(input.gameId(), input.date(), input.home().teamId(), input.away().teamId(), score[0], score[1], ot, so,
            summary, events, stats, List.of(), teamStats);
    }

    private void segment(GameInput input, GameRandom game, D2cAttemptVolumeModel volume, AdjustedAttemptOutcomeModel outcome,
            D2cDangerTierModel danger, D2cGoalModel goalModel, WeightedShooterSelector shooter, LineAssignment home,
            LineAssignment away, int[] score, int[] attempts, int[] shots, Map<Long,int[]> stats, List<GoalEvent> events,
            List<ScoringPlay> plays, EnumMap<DangerTier,Integer> tierShots, int period, int remaining, int dt, boolean overtime,
            int[] ppRemaining, int[] ppOps, int[] ppGoals) {
        D2cPenaltyModel penaltyModel = new D2cPenaltyModel(params.baseRates(), params.gamePlay(), Map.of(), warning);
        for (int side=0; side<2; side++) {
            if (ppRemaining[side] > 0) ppRemaining[side] = Math.max(0, ppRemaining[side] - dt);
            var penalty = penaltyModel.sample(new PenaltyContext("5v5/all", dt, 70, 70, 70, 0, 1),
                game.stream(Subsystem.GAME_PENALTIES, "seg:"+period+":"+remaining+":"+side));
            if (penalty == PenaltyOutcome.MINOR && ppRemaining[1-side] == 0) {
                ppRemaining[1-side] = 120;
                ppOps[1-side]++;
            }
        }
        for (int side=0; side<2; side++) {
            LineAssignment own = side == 0 ? home : away, opp = side == 0 ? away : home;
            String state = overtime ? "3v3" : ppRemaining[side] > 0 ? "5v4" : "5v5";
            double expected = volume.expectedAttempts(new AttemptRateContext(state + "/tied", 70, 70, 70, dt, 1));
            int count = PoissonSampler.sample(expected, game.stream(Subsystem.GAME_ATTEMPTS, "segment:" + period + ":" + remaining + ":team:" + side));
            ScoreDrivenLineDeployment deployment = new ScoreDrivenLineDeployment();
            DeploymentDecision awayDeployment = deployment.deploy(new DeploymentContext(input.away(), input.home(), away,
                0, score[1] - score[0], remaining, 5, 5, Set.of(), false));
            DeploymentDecision homeDeployment = deployment.deploy(new DeploymentContext(input.home(), input.away(), home,
                awayDeployment.forwardLineIndex(), score[0] - score[1], remaining, 5, 5, Set.of(), true));
            DeploymentDecision deployed = side == 0 ? homeDeployment : awayDeployment;
            List<Long> players = java.util.stream.Stream.concat(deployed.forwards().stream(), deployed.defensemen().stream())
                .sorted().toList();
            for (int i=0; i<count; i++) {
                attempts[side]++;
                List<ShotCandidate> candidates = players.stream().map(id -> new ShotCandidate(id, 1.0/players.size(), 1, 70,
                    own.defensePairs().stream().anyMatch(pair -> pair.contains(id)))).toList();
                long scorer = shooter.select(candidates, 70, params.gamePlay().shooterSelectionG(),
                    game.stream(Subsystem.GAME_SHOOTER_SELECTION, "seg:"+period+":"+remaining+":"+side+":"+i));
                var result = outcome.sample(new ShotContext(state + "/all", 70, 70, 70, 1),
                    game.stream(Subsystem.GAME_ATTEMPT_OUTCOME, "seg:"+period+":"+remaining+":"+side+":"+i));
                int[] scorerStats = stats.get(scorer);
                if (result == AttemptOutcome.BLOCKED) { scorerStats[2]++; continue; }
                if (result == AttemptOutcome.MISSED) { scorerStats[1]++; continue; }
                shots[side]++; scorerStats[0]++;
                DangerTier tier = danger.sample(new DangerContext(state + "/all", 70, 70, 0, 70, 1),
                    game.stream(Subsystem.GAME_DANGER_TIER, "seg:"+period+":"+remaining+":"+side+":"+i));
                tierShots.merge(tier, 1, Integer::sum);
                double p = goalModel.probability(new GoalProbabilityContext(state + "/WRIST", tier, 70, 70, 70, 70, 0, 1));
                if (game.stream(Subsystem.GAME_GOALS, "seg:"+period+":"+remaining+":"+side+":"+i).nextDouble() >= p) continue;
                score[side]++; scorerStats[3]++;
                if (ppRemaining[side] > 0) ppGoals[side]++;
                long team = side == 0 ? input.home().teamId() : input.away().teamId();
                int seq = events.size()+1;
                GoalEvent event = new GoalEvent(input.gameId(), seq, period, remaining, team, scorer, OptionalLong.empty(),
                    OptionalLong.empty(), Strength.EVEN_STRENGTH, "WRIST", tier.name(), overtime, false, false,
                    score[side] == score[1-side], score[side] > score[1-side]);
                events.add(event); plays.add(new ScoringPlay(period, remaining, team, scorer, OptionalLong.empty(), OptionalLong.empty(),
                    Strength.EVEN_STRENGTH, tier.name()+" wrist shot"));
            }
        }
    }
    private int[] shootout(GameRandom game, LineAssignment home, LineAssignment away, int[] score) {
        int[] goals = {0,0};
        for (int round=0; round<3; round++) for (int side=0; side<2; side++) {
            LineAssignment lines = side==0 ? home : away;
            long player = skaters(lines).get(round % skaters(lines).size());
            double logOdds = Math.log(.33 / .67)
                + params.gamePlay().shootoutShooterCoefficient() * (70 - 70) / 10.0
                - params.gamePlay().shootoutGoalieCoefficient() * (70 - 70) / 10.0;
            boolean made = game.stream(Subsystem.GAME_SHOOTOUT, player).nextDouble() < 1.0 / (1.0 + Math.exp(-logOdds));
            if (made) { goals[side]++; score[side]++; }
        }
        return goals;
    }
    private static List<Long> skaters(LineAssignment assignment) {
        return java.util.stream.Stream.concat(assignment.forwardLines().stream(), assignment.defensePairs().stream())
            .flatMap(Collection::stream).distinct().sorted().toList();
    }
    private static SkaterGameStats stat(GameInput in, long team, long player, int[] x) {
        return new SkaterGameStats(in.gameId(), team, player, x[3], 0, 0, x[0], x[1], x[2], 0, 0, 0, 0, 0, 0,
            0,0,0,0,0,0,0,0,0,0);
    }
}
