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
import com.hockeysim.engine.sim.deployment.ShiftClock;
import com.hockeysim.engine.sim.shots.*;
import java.util.*;
import java.util.function.Consumer;

/** Deterministic E2 game loop. State and model choices are local to one game. */
public final class DefaultGameEngine implements GameEngine, SegmentLoop {
    private final Params params;
    private final RngStreams random;
    private final Consumer<String> warning;
    private final GameRatingProvider ratings;
    private final Consumer<ShotCenteringSample> centeringSink;

    public DefaultGameEngine(Params params, RngStreams random) { this(params, random, message -> {}); }
    public DefaultGameEngine(Params params, RngStreams random, Consumer<String> warning) {
        this(params, random, warning, GameRatingProvider.average70(params.gamePlay()), sample -> {});
    }
    public DefaultGameEngine(Params params, RngStreams random, Consumer<String> warning,
            GameRatingProvider ratings, Consumer<ShotCenteringSample> centeringSink) {
        this.params = Objects.requireNonNull(params); this.random = Objects.requireNonNull(random);
        this.warning = Objects.requireNonNull(warning);
        this.ratings = Objects.requireNonNull(ratings);
        this.centeringSink = Objects.requireNonNull(centeringSink);
    }

    @Override public GameResult simulate(GameInput input, TeamController home, TeamController away) {
        LineAssignment h = home.chooseLines(input.home()), a = away.chooseLines(input.away());
        GameRandom game = random.game(input.season(), input.gameId());
        long homeGoalieId = game.stream(Subsystem.GAME_GOALIE_STARTS, h.startingGoalieId()).nextInt(6) == 0
            ? h.backupGoalieId() : h.startingGoalieId();
        long awayGoalieId = game.stream(Subsystem.GAME_GOALIE_STARTS, a.startingGoalieId()).nextInt(6) == 0
            ? a.backupGoalieId() : a.startingGoalieId();
        D2cAttemptVolumeModel volume = new D2cAttemptVolumeModel(params.baseRates(), params.gamePlay(), Map.of(), warning);
        Map<String,String> shareParents = Map.of("5v5/all", "5v5", "5v4/all", "5v4", "4v5/all", "4v5",
            "4v4/all", "4v4", "3v3/all", "3v3", "empty_net/all", "empty_net");
        AdjustedAttemptOutcomeModel outcome = new AdjustedAttemptOutcomeModel(params.baseRates(), params.gamePlay(), shareParents, shareParents, warning);
        Map<String,String> dangerParents = new HashMap<>();
        for (String state : List.of("5v5", "5v4", "4v5", "4v4", "3v3", "empty_net"))
            for (DangerTier tier : DangerTier.values())
                dangerParents.put(state + "/all/" + tier.name().toLowerCase(Locale.ROOT),
                    state + "/other/" + tier.name().toLowerCase(Locale.ROOT));
        D2cDangerTierModel danger = new D2cDangerTierModel(params.baseRates(), params.gamePlay(), dangerParents, warning);
        Map<String,String> goalParents = new HashMap<>();
        for (String state : List.of("5v5", "5v4", "4v5", "4v4", "3v3", "empty_net"))
            for (DangerTier tier : DangerTier.values()) {
                String suffix = "/" + tier.name().toLowerCase(Locale.ROOT);
                goalParents.put(state + "/WRIST" + suffix, state + "/SNAP" + suffix);
            }
        D2cGoalModel goalsModel = new D2cGoalModel(params.baseRates(), params.gamePlay(), goalParents, warning);
        WeightedShooterSelector shooter = new WeightedShooterSelector(params.baseRates(),
            params.gamePlay().defaultDefenderAttemptShare(), warning);
        D2cScoringAttributionModel assistModel = new D2cScoringAttributionModel(params.baseRates(), params.gamePlay(), warning);
        int[] score = {0, 0}, attempts = {0, 0}, shots = {0, 0};
        int[] ppRemaining = {0, 0}, ppOps = {0, 0}, ppGoals = {0, 0};
        int[] emptyNetGoals = {0};
        int[] goaliePulls = {0};
        EnumMap<DangerTier,Integer> tierShots = new EnumMap<>(DangerTier.class);
        for (DangerTier tier : DangerTier.values()) tierShots.put(tier, 0);
        List<GoalEvent> events = new ArrayList<>();
        List<InjuryEvent> injuryEvents = new ArrayList<>();
        List<ScoringPlay> plays = new ArrayList<>();
        Map<Long,int[]> skater = new TreeMap<>();
        List<Long> homePlayers = skaters(h), awayPlayers = skaters(a);
        homePlayers.forEach(id -> skater.put(id, new int[13])); awayPlayers.forEach(id -> skater.put(id, new int[13]));
        Map<Long,double[]> goalies = new TreeMap<>();
        goalies.put(homeGoalieId, new double[5]); goalies.put(awayGoalieId, new double[5]);
        double homePace = TeamGamePaceSampler.sample(params.gamePlay().teamGamePaceSigma(),
            game.stream(Subsystem.GAME_ATTEMPTS, "team-game-pace:" + input.home().teamId()));
        double awayPace = TeamGamePaceSampler.sample(params.gamePlay().teamGamePaceSigma(),
            game.stream(Subsystem.GAME_ATTEMPTS, "team-game-pace:" + input.away().teamId()));
        TeamShiftState homeShift = new TeamShiftState(input.home(), h, homeGoalieId, true, skater, homePace);
        TeamShiftState awayShift = new TeamShiftState(input.away(), a, awayGoalieId, false, skater, awayPace);
        refreshDeployments(input, awayShift, homeShift, new int[]{score[1], score[0]}, 1200, true, true, false);
        refreshDeployments(input, homeShift, awayShift, score, 1200, true, true, true);
        int totalRegulation = 3600;
        int period = 1;
        int remaining = 1200;
        int elapsed = 0;
        while (elapsed < totalRegulation) {
            int dt = Math.min(45, Math.min(remaining, Math.min(totalRegulation - elapsed,
                Math.min(homeShift.secondsToBoundary(), awayShift.secondsToBoundary()))));
            boolean stoppage = segment(input, game, volume, outcome, danger, goalsModel, shooter, assistModel, homeShift, awayShift, score, attempts, shots,
                skater, goalies, events, plays, tierShots, injuryEvents, period, remaining, dt, false, ppRemaining, ppOps, ppGoals, emptyNetGoals, goaliePulls);
            boolean[] he = homeShift.advance(dt), ae = awayShift.advance(dt);
            refreshDeployments(input, homeShift, awayShift, score, remaining - dt, stoppage || he[0], stoppage || he[1], stoppage);
            refreshDeployments(input, awayShift, homeShift, new int[]{score[1], score[0]}, remaining - dt, stoppage || ae[0], stoppage || ae[1], stoppage);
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
                        int dt = Math.min(45, Math.min(remaining, Math.min(homeShift.secondsToBoundary(), awayShift.secondsToBoundary())));
                        boolean stoppage = segment(input, game, volume, outcome, danger, goalsModel, shooter, assistModel, homeShift, awayShift, score, attempts, shots,
                            skater, goalies, events, plays, tierShots, injuryEvents, otPeriod, remaining, dt, false, ppRemaining, ppOps, ppGoals, emptyNetGoals, goaliePulls);
                        boolean[] he = homeShift.advance(dt), ae = awayShift.advance(dt);
                        refreshDeployments(input, homeShift, awayShift, score, remaining-dt, stoppage || he[0], stoppage || he[1], stoppage);
                        refreshDeployments(input, awayShift, homeShift, new int[]{score[1],score[0]}, remaining-dt, stoppage || ae[0], stoppage || ae[1], stoppage);
                        overtimeSeconds += dt;
                        remaining -= dt;
                    }
                    otPeriod++;
                }
            } else {
                remaining = 300;
                while (remaining > 0 && score[0] == score[1]) {
                    int dt = Math.min(45, Math.min(remaining, Math.min(homeShift.secondsToBoundary(), awayShift.secondsToBoundary())));
                    boolean stoppage = segment(input, game, volume, outcome, danger, goalsModel, shooter, assistModel, homeShift, awayShift, score, attempts, shots,
                        skater, goalies, events, plays, tierShots, injuryEvents, 4, remaining, dt, true, ppRemaining, ppOps, ppGoals, emptyNetGoals, goaliePulls);
                    boolean[] he = homeShift.advance(dt), ae = awayShift.advance(dt);
                    refreshDeployments(input, homeShift, awayShift, score, remaining-dt, stoppage || he[0], stoppage || he[1], stoppage);
                    refreshDeployments(input, awayShift, homeShift, new int[]{score[1],score[0]}, remaining-dt, stoppage || ae[0], stoppage || ae[1], stoppage);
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
        Comparator<GoalEvent> eventOrder = Comparator.comparingInt(GoalEvent::period)
            .thenComparing(Comparator.comparingInt(GoalEvent::secondsRemaining).reversed());
        events.sort(eventOrder);
        for (int i=0; i<events.size(); i++) {
            GoalEvent e = events.get(i);
            events.set(i, new GoalEvent(e.gameId(), i+1, e.period(), e.secondsRemaining(), e.scoringTeamId(), e.scorerId(),
                e.primaryAssistId(), e.secondaryAssistId(), e.strength(), e.shotType(), e.shotLocation(), e.overtime(),
                e.emptyNet(), e.gameWinning(), e.gameTying(), e.goAhead()));
        }
        plays.sort(Comparator.comparingInt(ScoringPlay::period)
            .thenComparing(Comparator.comparingInt(ScoringPlay::secondsRemaining).reversed()));
        List<SkaterGameStats> stats = new ArrayList<>();
        for (long id : homePlayers) stats.add(stat(input, input.home().teamId(), id, skater.get(id)));
        for (long id : awayPlayers) stats.add(stat(input, input.away().teamId(), id, skater.get(id)));
        List<TeamGameStats> teamStats = List.of(new TeamGameStats(input.gameId(), input.home().teamId(), score[0], score[1], attempts[0], shots[0], 0, 0, ppOps[0], ppGoals[0], ppOps[1], ppGoals[1], 0, 0, 0, 0, 0),
            new TeamGameStats(input.gameId(), input.away().teamId(), score[1], score[0], attempts[1], shots[1], 0, 0, ppOps[1], ppGoals[1], ppOps[0], ppGoals[0], 0, 0, 0, 0, 0));
        List<GoalieGameStats> goalieStats = List.of(new GoalieGameStats(input.gameId(), input.home().teamId(), homeGoalieId, true,
                (int) goalies.get(homeGoalieId)[0], (int) goalies.get(homeGoalieId)[1], (int) goalies.get(homeGoalieId)[2],
                (int) goalies.get(homeGoalieId)[3], goalies.get(homeGoalieId)[4], 0, goalies.get(homeGoalieId)[3] == 0 ? 1 : 0, 0, 0),
            new GoalieGameStats(input.gameId(), input.away().teamId(), awayGoalieId, true,
                (int) goalies.get(awayGoalieId)[0], (int) goalies.get(awayGoalieId)[1], (int) goalies.get(awayGoalieId)[2],
                (int) goalies.get(awayGoalieId)[3], goalies.get(awayGoalieId)[4], 0, goalies.get(awayGoalieId)[3] == 0 ? 1 : 0, 0, 0));
        long winnerId = score[0] > score[1] ? input.home().teamId() : input.away().teamId();
        List<ThreeStar> threeStars = new ThreeStarSelector().select(winnerId, stats, goalieStats);
        GameSummary summary = new GameSummary(plays, threeStars, shootoutHomeGoals, shootoutAwayGoals, tierShots, attempts[0], attempts[1], shots[0], shots[1],
            overtimeSeconds, input.mode() == GameMode.PLAYOFF && ot ? 5 : input.mode() == GameMode.REGULAR_SEASON && ot ? 3 : 0,
            ppOps[0] + ppOps[1], ppGoals[0] + ppGoals[1], emptyNetGoals[0], goaliePulls[0], injuryEvents);
        return new GameResult(input.gameId(), input.date(), input.home().teamId(), input.away().teamId(), score[0], score[1], ot, so,
            summary, events, stats, goalieStats, teamStats);
    }

    private boolean segment(GameInput input, GameRandom game, D2cAttemptVolumeModel volume, AdjustedAttemptOutcomeModel outcome,
            D2cDangerTierModel danger, D2cGoalModel goalModel, WeightedShooterSelector shooter,
            D2cScoringAttributionModel assistModel, TeamShiftState home,
            TeamShiftState away, int[] score, int[] attempts, int[] shots, Map<Long,int[]> stats, Map<Long,double[]> goalies, List<GoalEvent> events,
            List<ScoringPlay> plays, EnumMap<DangerTier,Integer> tierShots, List<InjuryEvent> injuryEvents,
            int period, int remaining, int dt, boolean overtime,
            int[] ppRemaining, int[] ppOps, int[] ppGoals, int[] emptyNetGoals, int[] goaliePulls) {
        boolean stoppage = false;
        D2cPenaltyModel penaltyModel = new D2cPenaltyModel(params.baseRates(), params.gamePlay(), Map.of(), warning);
        OtherEventModel otherEvents = new OtherEventModel(params.baseRates(), params.gamePlay(), Map.of(), warning);
        InGameInjuryModel injuries = new InGameInjuryModel(params.gamePlay());
        GoaliePullPolicy pullPolicy = new GoaliePullPolicy(params.gamePlay());
        EmptyNetModel emptyNetModel = new EmptyNetModel(params.baseRates(), params.gamePlay(), warning);
        for (int side=0; side<2; side++) {
            if (overtime && score[0] != score[1]) break;
            if (ppRemaining[side] > 0) ppRemaining[side] = Math.max(0, ppRemaining[side] - dt);
            var penalty = penaltyModel.sample(new PenaltyContext("5v5/all", dt, 70, 70, 70, 0, 1),
                game.stream(Subsystem.GAME_PENALTIES, "seg:"+period+":"+remaining+":"+side));
            if ((penalty == PenaltyOutcome.MINOR || penalty == PenaltyOutcome.MAJOR) && ppRemaining[1-side] == 0) {
                ppRemaining[1-side] = penalty == PenaltyOutcome.MAJOR ? 300 : 120;
                ppOps[1-side]++;
                stoppage = true;
            }
        }
        boolean[] pulled = new boolean[2];
        if (!overtime && period == 3) {
            pulled[0] = pullPolicy.shouldPull(score[1]-score[0], remaining, ppRemaining[0] > 0);
            pulled[1] = pullPolicy.shouldPull(score[0]-score[1], remaining, ppRemaining[1] > 0);
        }
        for (int side=0; side<2; side++) {
            TeamShiftState team = side == 0 ? home : away;
            if (pulled[side] && !team.goaliePulled) goaliePulls[0]++;
            team.goaliePulled = pulled[side];
        }
        long[] goalieId = {home.goalieId, away.goalieId};
        for (int side=0; side<2; side++) if (!pulled[side]) goalies.get(goalieId[side])[0] += dt;
        for (int side=0; side<2; side++) {
            TeamShiftState own = side == 0 ? home : away;
            boolean shootingAtEmptyNet = pulled[1-side];
            String state = shootingAtEmptyNet ? "empty_net" : overtime ? "3v3"
                : (pulled[side] || ppRemaining[side] > 0) ? "5v4" : ppRemaining[1-side] > 0 ? "4v5" : "5v5";
            String scoreState = score[side] > score[1-side] ? "leading" : score[side] < score[1-side] ? "trailing" : "tied";
            int count = pulled[side]
                ? emptyNetModel.sampleAttempts(dt, 1, own.paceMultiplier, game.stream(Subsystem.GAME_ATTEMPTS, "en:"+period+":"+remaining+":"+side))
                : PoissonSampler.sample(volume.expectedAttempts(new AttemptRateContext(state + "/" + scoreState, 70, 70, 70, dt, 1))
                        * own.paceMultiplier * (state.equals("3v3") ? params.gamePlay().overtimeAttemptMultiplier() : 1.0),
                    game.stream(Subsystem.GAME_ATTEMPTS, "segment:" + period + ":" + remaining + ":team:" + side));
            List<Long> players = new ArrayList<>(own.players());
            if (pulled[side]) own.assignment.forwardLines().stream().flatMap(Collection::stream).sorted()
                .filter(id -> !players.contains(id) && !own.unavailable.contains(id)).findFirst().ifPresent(players::add);
            players.sort(Long::compareTo);
            players.forEach(id -> stats.get(id)[4] += dt);
            for (String eventName : List.of("hit", "takeaway", "giveaway", "blocked-shot")) {
                int eventCount = otherEvents.sampleCount(eventName, dt, 1,
                    game.stream(Subsystem.GAME_OTHER_EVENTS, "seg:"+period+":"+remaining+":"+side+":"+eventName));
                for (int eventIndex=0; eventIndex<eventCount && !players.isEmpty(); eventIndex++) {
                    long creditedPlayer = players.get(game.stream(Subsystem.GAME_OTHER_EVENTS,
                        "attrib:"+period+":"+remaining+":"+side+":"+eventName+":"+eventIndex).nextInt(players.size()));
                    int slot = switch (eventName) { case "hit" -> 7; case "blocked-shot" -> 10;
                        case "takeaway" -> 11; default -> 12; };
                    stats.get(creditedPlayer)[slot]++;
                }
            }
            for (long playerId : players) {
                if (injuries.injured(dt, 1, 1, 1,
                        game.stream(Subsystem.GAME_INJURIES, "seg:"+period+":"+remaining+":player:"+playerId))) {
                    own.unavailable.add(playerId);
                    long teamId = side == 0 ? input.home().teamId() : input.away().teamId();
                    int injuryTime = dt > 1 ? remaining - game.stream(Subsystem.GAME_INJURIES,
                        "time:seg:"+period+":"+remaining+":player:"+playerId).nextInt(1, dt) : remaining;
                    injuryEvents.add(new InjuryEvent(teamId, playerId, period, injuryTime));
                    stoppage = true;
                }
            }
            for (int i=0; i<count; i++) {
                attempts[side]++;
                List<ShotCandidate> candidates = players.stream().map(id -> new ShotCandidate(id, 1.0/players.size(), 1, ratings.shotGeneration(id),
                    own.assignment.defensePairs().stream().anyMatch(pair -> pair.contains(id)))).toList();
                long scorer = shooter.select(candidates, ratings.shotGenerationReference(), params.gamePlay().shooterSelectionG(),
                    game.stream(Subsystem.GAME_SHOOTER_SELECTION, "seg:"+period+":"+remaining+":"+side+":"+i));
                DangerTier tier = danger.sample(new DangerContext(state + "/all", 70, 70, 0, 70, 1),
                    game.stream(Subsystem.GAME_DANGER_TIER, "seg:"+period+":"+remaining+":"+side+":"+i));
                long defendingGoalieId = goalieId[1-side];
                TeamShiftState defendingState = side == 0 ? away : home;
                double defenceRating = defendingState.decision.defensemen().stream().mapToDouble(ratings::defensiveRating)
                    .average().orElse(ratings.defenceReference());
                double goalieRating = shootingAtEmptyNet ? ratings.goalieReference() : ratings.goalieZoneRating(defendingGoalieId, tier);
                centeringSink.accept(new ShotCenteringSample(ratings.shooterRating(scorer) - ratings.shooterReference(),
                    goalieRating - ratings.goalieReference(), defenceRating - ratings.defenceReference()));
                var result = outcome.sample(new ShotContext(state + "/all", 70, 70, 70, 1),
                    game.stream(Subsystem.GAME_ATTEMPT_OUTCOME, "seg:"+period+":"+remaining+":"+side+":"+i));
                int[] scorerStats = stats.get(scorer);
                if (result == AttemptOutcome.BLOCKED) { scorerStats[2]++; continue; }
                tierShots.merge(tier, 1, Integer::sum);
                if (result == AttemptOutcome.MISSED) { scorerStats[1]++; continue; }
                shots[side]++; scorerStats[0]++;
                double p = shootingAtEmptyNet ? emptyNetModel.goalProbability(1) : 0;
                if (!shootingAtEmptyNet) p = goalModel.probability(new GoalProbabilityContext(state + "/WRIST", tier,
                    ratings.shooterRating(scorer), goalieRating, defenceRating, ratings.shooterReference(),
                    ratings.goalieReference(), ratings.defenceReference(), 0, 1));
                if (!pulled[1-side]) {
                    goalies.get(defendingGoalieId)[1]++;
                    goalies.get(defendingGoalieId)[4] += p;
                }
                if (dt <= 1 || game.stream(Subsystem.GAME_GOALS, "seg:"+period+":"+remaining+":"+side+":"+i).nextDouble() >= p) {
                    if (!pulled[1-side]) goalies.get(defendingGoalieId)[2]++;
                    continue;
                }
                if (!pulled[1-side]) goalies.get(defendingGoalieId)[3]++;
                if (shootingAtEmptyNet) emptyNetGoals[0]++;
                stoppage = true;
                int eventRemaining = remaining - game.stream(Subsystem.GAME_GOALS,
                    "time:seg:"+period+":"+remaining+":"+side+":"+i).nextInt(1, dt);
                score[side]++; scorerStats[3]++;
                if (ppRemaining[side] > 0) ppGoals[side]++;
                List<AssistCandidate> assistCandidates = players.stream().filter(id -> id != scorer)
                    .map(id -> new AssistCandidate(id, 1.0 / Math.max(1, players.size()), 70, 0,
                        own.assignment.defensePairs().stream().anyMatch(pair -> pair.contains(id)))).toList();
                GoalAssists credited = assistModel.choose(assistCandidates, scorer, 1,
                    game.stream(Subsystem.GAME_ASSISTS, "seg:"+period+":"+remaining+":"+side+":"+i));
                credited.primary().ifPresent(id -> stats.get(id)[8]++);
                credited.secondary().ifPresent(id -> stats.get(id)[9]++);
                long team = side == 0 ? input.home().teamId() : input.away().teamId();
                Strength strength = shootingAtEmptyNet ? Strength.EMPTY_NET : ppRemaining[side] > 0 ? Strength.POWER_PLAY
                    : ppRemaining[1-side] > 0 ? Strength.SHORT_HANDED : Strength.EVEN_STRENGTH;
                TeamShiftState defendingTeam = side == 0 ? away : home;
                List<Long> defending = new ArrayList<>(defendingTeam.players());
                if (pulled[1-side]) defendingTeam.assignment.forwardLines().stream().flatMap(Collection::stream).sorted()
                    .filter(id -> !defending.contains(id) && !defendingTeam.unavailable.contains(id)).findFirst().ifPresent(defending::add);
                applyPlusMinus(players, defending, strength, stats);
                int seq = events.size()+1;
                GoalEvent event = new GoalEvent(input.gameId(), seq, period, eventRemaining, team, scorer, credited.primary(),
                    credited.secondary(), strength, "WRIST", tier.name(), overtime, shootingAtEmptyNet, false,
                    score[side] == score[1-side], score[side] > score[1-side]);
                events.add(event); plays.add(new ScoringPlay(period, eventRemaining, team, scorer, credited.primary(), credited.secondary(),
                    strength, tier.name()+" wrist shot"));
                if (overtime) break;
            }
        }
        return stoppage;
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

    static void applyPlusMinus(List<Long> scoringTeamOnIce, List<Long> defendingTeamOnIce, Strength strength,
            Map<Long, int[]> stats) {
        if (strength == Strength.POWER_PLAY) return;
        scoringTeamOnIce.forEach(id -> stats.get(id)[6]++);
        defendingTeamOnIce.forEach(id -> stats.get(id)[6]--);
    }
    private void refreshDeployments(GameInput input, TeamShiftState own, TeamShiftState opponent, int[] ownScore,
            int secondsRemaining, boolean refreshForwards, boolean refreshDefense, boolean stoppage) {
        if (!refreshForwards && !refreshDefense) return;
        boolean initial = own.decision == null;
        if (initial) { refreshForwards = true; refreshDefense = true; }
        int ownDiff = ownScore[0] - ownScore[1];
        var selected = new ScoreDrivenLineDeployment().deploy(new DeploymentContext(own.view, opponent.view,
            own.assignment, opponent.decision == null ? 0 : opponent.decision.forwardLineIndex(), ownDiff,
            Math.max(0, secondsRemaining), 5, 5, own.unavailable, own.home && stoppage));
        int fIndex = refreshForwards ? (stoppage || initial ? selected.forwardLineIndex()
            : nextAvailable(own.assignment.forwardLines(), own.decision.forwardLineIndex(), own.unavailable))
            : own.decision.forwardLineIndex();
        int dIndex = refreshDefense ? (stoppage || initial ? selected.defensePairIndex()
            : nextAvailable(own.assignment.defensePairs(), own.decision.defensePairIndex(), own.unavailable))
            : own.decision.defensePairIndex();
        if (refreshForwards) {
            own.forwardClock = new ShiftClock(shiftSeconds("F"));
            own.assignment.forwardLines().get(fIndex).forEach(id -> own.stats.get(id)[5]++);
        }
        if (refreshDefense) {
            own.defenseClock = new ShiftClock(shiftSeconds("D"));
            own.assignment.defensePairs().get(dIndex).forEach(id -> own.stats.get(id)[5]++);
        }
        own.decision = new DeploymentDecision(fIndex, dIndex, own.assignment.forwardLines().get(fIndex),
            own.assignment.defensePairs().get(dIndex));
    }

    private int shiftSeconds(String group) {
        double authored = group.equals("F") ? 45 : 50;
        double value = com.hockeysim.engine.params.FittedRateResolver.resolve("mean_shift_seconds", group,
            params.baseRates().meanShiftSeconds(), Map.of(), 1, authored, warning);
        return Math.max(1, (int) Math.round(value));
    }
    private static int nextAvailable(List<List<Long>> units, int current, Set<Long> unavailable) {
        for (int offset = 1; offset <= units.size(); offset++) {
            int index = (current + offset) % units.size();
            if (units.get(index).stream().noneMatch(unavailable::contains)) return index;
        }
        throw new IllegalStateException("no available shift unit");
    }

    private static final class TeamShiftState {
        final com.hockeysim.engine.seam.TeamView view;
        final LineAssignment assignment;
        final long goalieId;
        final boolean home;
        final double paceMultiplier;
        boolean goaliePulled;
        final Set<Long> unavailable = new HashSet<>();
        final Map<Long,int[]> stats = new TreeMap<>();
        DeploymentDecision decision;
        ShiftClock forwardClock, defenseClock;
        TeamShiftState(com.hockeysim.engine.seam.TeamView view, LineAssignment assignment, long goalieId, boolean home,
                Map<Long,int[]> allStats, double paceMultiplier) {
            this.view = view; this.assignment = assignment; this.goalieId = goalieId; this.home = home;
            this.paceMultiplier = paceMultiplier;
            skaters(assignment).forEach(id -> stats.put(id, allStats.get(id)));
        }
        int secondsToBoundary() { return Math.min(forwardClock.secondsRemaining(), defenseClock.secondsRemaining()); }
        boolean[] advance(int seconds) { return new boolean[]{forwardClock.advance(seconds), defenseClock.advance(seconds)}; }
        List<Long> players() {
            return java.util.stream.Stream.concat(decision.forwards().stream(), decision.defensemen().stream()).sorted().toList();
        }
    }

    private static List<Long> skaters(LineAssignment assignment) {
        return java.util.stream.Stream.concat(assignment.forwardLines().stream(), assignment.defensePairs().stream())
            .flatMap(Collection::stream).distinct().sorted().toList();
    }
    private static SkaterGameStats stat(GameInput in, long team, long player, int[] x) {
        return new SkaterGameStats(in.gameId(), team, player, x[3], x[8], x[9], x[0], x[1], x[2], x[6], x[4], x[4], 0, 0, x[5],
            x[7],0,x[10],x[11],x[12],0,0,0,0,0);
    }
}
