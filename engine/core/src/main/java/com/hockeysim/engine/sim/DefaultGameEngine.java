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
        long homeGoalieId = game.stream(Subsystem.GAME_GOALIE_STARTS, h.startingGoalieId()).nextDouble() < params.gamePlay().goalieBackupStartProbability()
            ? h.backupGoalieId() : h.startingGoalieId();
        long awayGoalieId = game.stream(Subsystem.GAME_GOALIE_STARTS, a.startingGoalieId()).nextDouble() < params.gamePlay().goalieBackupStartProbability()
            ? a.backupGoalieId() : a.startingGoalieId();
        D2cAttemptVolumeModel volume = new D2cAttemptVolumeModel(params.baseRates(), params.gamePlay(), Map.of(), warning);
        Map<String,String> shareParents = Map.of("5v5/all", "5v5", "5v4/all", "5v4", "4v5/all", "4v5",
            "4v4/all", "4v4", "3v3/all", "3v3", "empty_net/all", "empty_net");
        AdjustedAttemptOutcomeModel outcome = new AdjustedAttemptOutcomeModel(params.baseRates(), params.gamePlay(), shareParents, shareParents, warning);
        D2cFaceoffModel faceoffs = new D2cFaceoffModel(params.baseRates(), params.gamePlay(), warning);
        double faceoffsPerGame = faceoffs.fittedFaceoffsPerGame(1);
        Map<String,String> dangerParents = new HashMap<>();
        for (String state : List.of("5v5", "5v4", "4v5", "4v4", "3v3", "empty_net"))
            for (DangerTier tier : DangerTier.values()) {
                dangerParents.put(state + "/all/" + tier.name().toLowerCase(Locale.ROOT),
                    state + "/other/" + tier.name().toLowerCase(Locale.ROOT));
                for (String position : List.of("D", "F")) {
                    for (String context : List.of("other", "rush", "rebound")) {
                        dangerParents.put(state + "/" + position + "/" + context + "/"
                            + tier.name().toLowerCase(Locale.ROOT), state + "/" + context + "/"
                            + tier.name().toLowerCase(Locale.ROOT));
                    }
                }
            }
        D2cDangerTierModel danger = new D2cDangerTierModel(params.baseRates(), params.gamePlay(), dangerParents, warning);
        Map<String,String> goalParents = new HashMap<>();
        for (String state : List.of("5v5", "5v4", "4v5", "4v4", "3v3", "empty_net"))
            for (DangerTier tier : DangerTier.values()) {
                String suffix = "/" + tier.name().toLowerCase(Locale.ROOT);
                goalParents.put(state + "/WRIST" + suffix, state + "/SNAP" + suffix);
                for (String position : List.of("D", "F")) for (String shotType : List.of("WRIST", "SNAP", "SLAP", "BACK", "TIP")) {
                    goalParents.put(state + "/" + position + "/" + shotType + suffix, state + "/" + shotType + suffix);
                }
            }
        D2cGoalModel goalsModel = new D2cGoalModel(params.baseRates(), params.gamePlay(), goalParents, warning);
        D2cReboundModel reboundModel = new D2cReboundModel(params.baseRates(), params.gamePlay(), warning);
        WeightedShooterSelector shooter = new WeightedShooterSelector(params.baseRates(),
            params.gamePlay().defaultDefenderAttemptShare(), params.gamePlay().shooterHighEndScale(), warning);
        D2cScoringAttributionModel assistModel = new D2cScoringAttributionModel(params.baseRates(), params.gamePlay(), warning);
        int[] score = {0, 0}, attempts = {0, 0}, shots = {0, 0};
        int[] ppRemaining = {0, 0}, ppOps = {0, 0}, ppGoals = {0, 0};
        int[] emptyNetGoals = {0};
        int[] goaliePulls = {0};
        EnumMap<DangerTier,Integer> tierShots = new EnumMap<>(DangerTier.class);
        Map<String, Integer> tierShotsByPosition = new TreeMap<>();
        for (DangerTier tier : DangerTier.values()) tierShots.put(tier, 0);
        List<GoalEvent> events = new ArrayList<>();
        List<ReboundEvent> reboundEvents = new ArrayList<>();
        List<InjuryEvent> injuryEvents = new ArrayList<>();
        List<ScoringPlay> plays = new ArrayList<>();
        Map<Long,int[]> skater = new TreeMap<>();
        Map<Long,SkaterExtra> skaterExtra = new TreeMap<>();
        List<Long> homePlayers = skaters(h), awayPlayers = skaters(a);
        homePlayers.forEach(id -> { skater.put(id, new int[20]); skaterExtra.put(id, new SkaterExtra()); });
        awayPlayers.forEach(id -> { skater.put(id, new int[20]); skaterExtra.put(id, new SkaterExtra()); });
        Map<Long,double[]> goalies = new TreeMap<>();
        goalies.put(homeGoalieId, new double[8]); goalies.put(awayGoalieId, new double[8]);
        Map<Long,GoalieExtra> goalieExtra = new TreeMap<>();
        goalieExtra.put(homeGoalieId, new GoalieExtra()); goalieExtra.put(awayGoalieId, new GoalieExtra());
        double homePace = TeamGamePaceSampler.sample(params.gamePlay().teamGamePaceSigma(),
            game.stream(Subsystem.GAME_ATTEMPTS, "team-game-pace:" + input.home().teamId()));
        double awayPace = TeamGamePaceSampler.sample(params.gamePlay().teamGamePaceSigma(),
            game.stream(Subsystem.GAME_ATTEMPTS, "team-game-pace:" + input.away().teamId()));
        TeamShiftState homeShift = new TeamShiftState(input.home(), h, homeGoalieId, true, skater, skaterExtra, homePace);
        TeamShiftState awayShift = new TeamShiftState(input.away(), a, awayGoalieId, false, skater, skaterExtra, awayPace);
        refreshDeployments(input, awayShift, homeShift, new int[]{score[1], score[0]}, 1200, true, true, false);
        refreshDeployments(input, homeShift, awayShift, score, 1200, true, true, true);
        int totalRegulation = 3600;
        int period = 1;
        int remaining = 1200;
        int elapsed = 0;
        while (elapsed < totalRegulation) {
            int dt = Math.min(45, Math.min(remaining, Math.min(totalRegulation - elapsed,
                Math.min(homeShift.secondsToBoundary(), awayShift.secondsToBoundary()))));
            boolean stoppage = segment(input, game, volume, outcome, danger, goalsModel, reboundModel, shooter, assistModel, faceoffs, faceoffsPerGame, homeShift, awayShift, score, attempts, shots,
                skater, goalies, goalieExtra, events, reboundEvents, plays, tierShots, tierShotsByPosition, injuryEvents, period, remaining, dt, false, ppRemaining, ppOps, ppGoals, emptyNetGoals, goaliePulls);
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
                        boolean stoppage = segment(input, game, volume, outcome, danger, goalsModel, reboundModel, shooter, assistModel, faceoffs, faceoffsPerGame, homeShift, awayShift, score, attempts, shots,
                            skater, goalies, goalieExtra, events, reboundEvents, plays, tierShots, tierShotsByPosition, injuryEvents, otPeriod, remaining, dt, false, ppRemaining, ppOps, ppGoals, emptyNetGoals, goaliePulls);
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
                    boolean stoppage = segment(input, game, volume, outcome, danger, goalsModel, reboundModel, shooter, assistModel, faceoffs, faceoffsPerGame, homeShift, awayShift, score, attempts, shots,
                        skater, goalies, goalieExtra, events, reboundEvents, plays, tierShots, tierShotsByPosition, injuryEvents, 4, remaining, dt, true, ppRemaining, ppOps, ppGoals, emptyNetGoals, goaliePulls);
                    boolean[] he = homeShift.advance(dt), ae = awayShift.advance(dt);
                    refreshDeployments(input, homeShift, awayShift, score, remaining-dt, stoppage || he[0], stoppage || he[1], stoppage);
                    refreshDeployments(input, awayShift, homeShift, new int[]{score[1],score[0]}, remaining-dt, stoppage || ae[0], stoppage || ae[1], stoppage);
                    overtimeSeconds += dt;
                    remaining -= dt;
                }
            }
            if (score[0] == score[1] && input.mode() == GameMode.REGULAR_SEASON) {
                so = true;
                int[] shoot = shootout(game, h, a, score, homeGoalieId, awayGoalieId, goalies);
                shootoutHomeGoals = shoot[0]; shootoutAwayGoals = shoot[1];
                if (score[0] == score[1]) { // sudden death is bounded only by a keyed eventual decision
                    int round = 0;
                    while (score[0] == score[1]) {
                        var r = game.stream(Subsystem.GAME_SHOOTOUT, "sudden:" + round++);
                        int side = round % 2 == 1 ? 0 : 1;
                        long goalie = side == 0 ? awayGoalieId : homeGoalieId;
                        goalies.get(goalie)[5]++;
                        if (r.nextDouble() < .33) score[side]++;
                        else goalies.get(goalie)[6]++;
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
        for (long id : homePlayers) stats.add(stat(input, input.home().teamId(), id, skater.get(id), skaterExtra.get(id), events));
        for (long id : awayPlayers) stats.add(stat(input, input.away().teamId(), id, skater.get(id), skaterExtra.get(id), events));
        List<TeamGameStats> teamStats = List.of(teamStat(input, homeShift, input.home().teamId(), score[0], score[1], attempts[0], shots[0], ppOps[0], ppGoals[0], ppOps[1], ppGoals[1], skater, events),
            teamStat(input, awayShift, input.away().teamId(), score[1], score[0], attempts[1], shots[1], ppOps[1], ppGoals[1], ppOps[0], ppGoals[0], skater, events));
        boolean homeWin = score[0] > score[1];
        int homeWins = homeWin ? 1 : 0, homeLosses = !homeWin && !ot ? 1 : 0, homeOtLosses = !homeWin && ot ? 1 : 0;
        int awayWins = !homeWin ? 1 : 0, awayLosses = homeWin && !ot ? 1 : 0, awayOtLosses = homeWin && ot ? 1 : 0;
        List<GoalieGameStats> goalieStats = List.of(new GoalieGameStats(input.gameId(), input.home().teamId(), homeGoalieId, true,
                (int) goalies.get(homeGoalieId)[0], (int) goalies.get(homeGoalieId)[1], (int) goalies.get(homeGoalieId)[2],
                (int) goalies.get(homeGoalieId)[3], goalies.get(homeGoalieId)[4], (int) goalies.get(homeGoalieId)[7], goalies.get(homeGoalieId)[3] == 0 ? 1 : 0,
                (int) goalies.get(homeGoalieId)[5], (int) goalies.get(homeGoalieId)[6],
                goalieComponents(homeGoalieId, homeWins, homeLosses, homeOtLosses, goalieExtra)),
            new GoalieGameStats(input.gameId(), input.away().teamId(), awayGoalieId, true,
                (int) goalies.get(awayGoalieId)[0], (int) goalies.get(awayGoalieId)[1], (int) goalies.get(awayGoalieId)[2],
                (int) goalies.get(awayGoalieId)[3], goalies.get(awayGoalieId)[4], (int) goalies.get(awayGoalieId)[7], goalies.get(awayGoalieId)[3] == 0 ? 1 : 0,
                (int) goalies.get(awayGoalieId)[5], (int) goalies.get(awayGoalieId)[6],
                goalieComponents(awayGoalieId, awayWins, awayLosses, awayOtLosses, goalieExtra)));
        long winnerId = score[0] > score[1] ? input.home().teamId() : input.away().teamId();
        List<ThreeStar> threeStars = new ThreeStarSelector().select(winnerId, stats, goalieStats);
        GameSummary summary = new GameSummary(plays, threeStars, shootoutHomeGoals, shootoutAwayGoals, tierShots, attempts[0], attempts[1], shots[0], shots[1],
            overtimeSeconds, input.mode() == GameMode.PLAYOFF && ot ? 5 : input.mode() == GameMode.REGULAR_SEASON && ot ? 3 : 0,
            ppOps[0] + ppOps[1], ppGoals[0] + ppGoals[1], emptyNetGoals[0], goaliePulls[0], injuryEvents, reboundEvents,
            tierShotsByPosition);
        return new GameResult(input.gameId(), input.date(), input.home().teamId(), input.away().teamId(), score[0], score[1], ot, so,
            summary, events, stats, goalieStats, teamStats);
    }

    private boolean segment(GameInput input, GameRandom game, D2cAttemptVolumeModel volume, AdjustedAttemptOutcomeModel outcome,
            D2cDangerTierModel danger, D2cGoalModel goalModel, D2cReboundModel reboundModel, WeightedShooterSelector shooter,
            D2cScoringAttributionModel assistModel, D2cFaceoffModel faceoffModel, double faceoffsPerGame, TeamShiftState home,
            TeamShiftState away, int[] score, int[] attempts, int[] shots, Map<Long,int[]> stats, Map<Long,double[]> goalies,
            Map<Long,GoalieExtra> goalieExtra, List<GoalEvent> events, List<ReboundEvent> reboundEvents,
            List<ScoringPlay> plays, EnumMap<DangerTier,Integer> tierShots, Map<String, Integer> tierShotsByPosition,
            List<InjuryEvent> injuryEvents,
            int period, int remaining, int dt, boolean overtime,
            int[] ppRemaining, int[] ppOps, int[] ppGoals, int[] emptyNetGoals, int[] goaliePulls) {
        boolean stoppage = false;
        D2cPenaltyModel penaltyModel = new D2cPenaltyModel(params.baseRates(), params.gamePlay(), Map.of(), warning);
        OtherEventModel otherEvents = new OtherEventModel(params.baseRates(), params.gamePlay(), Map.of(), warning);
        InGameInjuryModel injuries = new InGameInjuryModel(params.gamePlay());
        GoaliePullPolicy pullPolicy = new GoaliePullPolicy(params.gamePlay());
        EmptyNetModel emptyNetModel = new EmptyNetModel(params.baseRates(), params.gamePlay(), warning);
        int faceoffCount = PoissonSampler.sample(faceoffsPerGame * dt / 3600.0,
            game.stream(Subsystem.GAME_FACEOFFS, "count:" + period + ":" + remaining));
        for (int faceoff = 0; faceoff < faceoffCount; faceoff++) {
            List<Long> homeIce = home.players(), awayIce = away.players();
            long homeCenter = centerId(homeIce), awayCenter = centerId(awayIce);
            var result = faceoffModel.sample(new FaceoffContext(ratings.faceoffRating(homeCenter), ratings.faceoffRating(awayCenter), 1),
                game.stream(Subsystem.GAME_FACEOFFS, "draw:" + period + ":" + remaining + ":" + faceoff));
            recordFaceoff(homeIce, awayIce, homeCenter, awayCenter, result, home, away);
        }
        for (int side=0; side<2; side++) {
            if (overtime && score[0] != score[1]) break;
            if (ppRemaining[side] > 0) ppRemaining[side] = Math.max(0, ppRemaining[side] - dt);
            var penalty = penaltyModel.sample(new PenaltyContext("5v5/all", dt, 70, 70, 70, 0, 1),
                game.stream(Subsystem.GAME_PENALTIES, "seg:"+period+":"+remaining+":"+side));
            boolean penalized = penalty == PenaltyOutcome.MINOR || penalty == PenaltyOutcome.DOUBLE_MINOR
                || penalty == PenaltyOutcome.MAJOR;
            if (penalized) {
                TeamShiftState penalizedTeam = side == 0 ? home : away;
                TeamShiftState drawingTeam = side == 0 ? away : home;
                if (!penalizedTeam.players().isEmpty()) {
                    long offender = keyedPlayer(penalizedTeam.players(), game.stream(Subsystem.GAME_PENALTIES,
                        "offender:"+period+":"+remaining+":"+side));
                    stats.get(offender)[16] += penalty == PenaltyOutcome.MAJOR ? 5
                        : penalty == PenaltyOutcome.DOUBLE_MINOR ? 4 : 2;
                    stats.get(offender)[17]++;
                }
                if (!drawingTeam.players().isEmpty()) {
                    long drawn = keyedPlayer(drawingTeam.players(), game.stream(Subsystem.GAME_PENALTIES,
                        "drawn:"+period+":"+remaining+":"+side));
                    stats.get(drawn)[18]++;
                }
            }
            if (penalized && ppRemaining[1-side] == 0) {
                ppRemaining[1-side] = penalty == PenaltyOutcome.MAJOR ? 300
                    : penalty == PenaltyOutcome.DOUBLE_MINOR ? 240 : 120;
                ppOps[1-side]++;
                TeamShiftState drawingTeam = side == 0 ? away : home;
                drawingTeam.powerPlayDefensePairIndex = drawingTeam.assignment.defensePairs().size() > 1
                    && game.stream(Subsystem.GAME_DEPLOYMENT, "pp-defense-pair:"+period+":"+remaining+":"+drawingTeam.view.teamId())
                        .nextDouble() >= params.gamePlay().powerPlayTopPairShare() ? 1 : 0;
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
            int count = shootingAtEmptyNet
                ? emptyNetModel.sampleAttempts(dt, 1, own.paceMultiplier, game.stream(Subsystem.GAME_ATTEMPTS, "en:"+period+":"+remaining+":"+side))
                : PoissonSampler.sample(volume.expectedAttempts(new AttemptRateContext(state + "/" + scoreState, 70, 70, 70, dt, 1))
                        * own.paceMultiplier * (state.equals("3v3") ? params.gamePlay().overtimeAttemptMultiplier() : 1.0),
                    game.stream(Subsystem.GAME_ATTEMPTS, "segment:" + period + ":" + remaining + ":team:" + side));
            List<Long> players = new ArrayList<>(state.equals("5v4") && !pulled[side]
                ? pp1Players(own.assignment, own.unavailable, own.powerPlayDefensePairIndex) : own.players());
            if (pulled[side]) own.assignment.forwardLines().stream().flatMap(Collection::stream).sorted()
                .filter(id -> !players.contains(id) && !own.unavailable.contains(id)).findFirst().ifPresent(players::add);
            players.sort(Long::compareTo);
            int strengthToiSlot = ppRemaining[side] > 0 ? 14 : ppRemaining[1-side] > 0 ? 15 : 13;
            players.forEach(id -> { stats.get(id)[4] += dt; stats.get(id)[strengthToiSlot] += dt; });
            TeamShiftState defendingTeam = side == 0 ? away : home;
            List<Long> defenders = new ArrayList<>(defendingTeam.players());
            if (pulled[1-side]) defendingTeam.assignment.forwardLines().stream().flatMap(Collection::stream).sorted()
                .filter(id -> !defenders.contains(id) && !defendingTeam.unavailable.contains(id)).findFirst().ifPresent(defenders::add);
            for (String eventName : List.of("hit", "takeaway", "giveaway", "blocked-shot")) {
                int eventCount = otherEvents.sampleCount(eventName, dt, 1,
                    game.stream(Subsystem.GAME_OTHER_EVENTS, "seg:"+period+":"+remaining+":"+side+":"+eventName));
                for (int eventIndex=0; eventIndex<eventCount && !players.isEmpty(); eventIndex++) {
                    List<Long> candidates = eventName.equals("blocked-shot") ? defenders : players;
                    if (candidates.isEmpty()) continue;
                    long creditedPlayer = candidates.get(game.stream(Subsystem.GAME_OTHER_EVENTS,
                        "attrib:"+period+":"+remaining+":"+side+":"+eventName+":"+eventIndex).nextInt(candidates.size()));
                    int slot = switch (eventName) { case "hit" -> 7; case "blocked-shot" -> 10;
                        case "takeaway" -> 11; default -> 12; };
                    stats.get(creditedPlayer)[slot]++;
                    if (eventName.equals("hit") && !defenders.isEmpty()) {
                        long hitTakenBy = keyedPlayer(defenders, game.stream(Subsystem.GAME_OTHER_EVENTS,
                            "hit-taken:"+period+":"+remaining+":"+side+":"+eventIndex));
                        stats.get(hitTakenBy)[19]++;
                    }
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
                if (overtime && score[0] != score[1]) break;
                attempts[side]++;
                boolean fiveOnFive = state.equals("5v5");
                if (fiveOnFive) {
                    players.forEach(id -> own.extra.get(id).attemptsFor++);
                    defenders.forEach(id -> defendingTeam.extra.get(id).attemptsAgainst++);
                }
                List<ShotCandidate> candidates = players.stream().map(id -> new ShotCandidate(id, 1.0/players.size(), 1, ratings.shotGeneration(id),
                    own.assignment.defensePairs().stream().anyMatch(pair -> pair.contains(id)))).toList();
                long scorer = shooter.select(candidates, ratings.shotGenerationReference(), params.gamePlay().shooterSelectionG(),
                    game.stream(Subsystem.GAME_SHOOTER_SELECTION, "seg:"+period+":"+remaining+":"+side+":"+i));
                String position = ratings.position(scorer).equals("D") ? "D" : "F";
                String shotType = ShotTypeSampler.sample(params.baseRates().shotTypeMix(), position,
                    ratings.archetype(scorer), game.stream(Subsystem.GAME_SHOT_TYPE,
                        "seg:"+period+":"+remaining+":"+side+":"+i));
                own.extra.get(scorer).shotsByType.merge(shotType.toLowerCase(Locale.ROOT), 1, Integer::sum);
                DangerTier tier = danger.sample(new DangerContext(state + "/" + position + "/all", 70, 70, 0, 70, 1),
                    game.stream(Subsystem.GAME_DANGER_TIER, "seg:"+period+":"+remaining+":"+side+":"+i));
                tierShots.merge(tier, 1, Integer::sum);
                tierShotsByPosition.merge(position + "/" + tier.name().toLowerCase(Locale.ROOT), 1, Integer::sum);
                String shotZone = sampleSaveZone(params.saveZoneMix().forShot(shotType, tier.name()),
                    game.stream(Subsystem.GAME_SHOT_LOCATION, "seg:"+period+":"+remaining+":"+side+":"+i));
                long defendingGoalieId = goalieId[1-side];
                TeamShiftState defendingState = side == 0 ? away : home;
                double defenceRating = defendingState.decision.defensemen().stream().mapToDouble(ratings::defensiveRating)
                    .average().orElse(ratings.defenceReference());
                double goalieRating = shootingAtEmptyNet ? ratings.goalieReference() : ratings.goalieZoneRating(defendingGoalieId, shotZone);
                centeringSink.accept(new ShotCenteringSample(ratings.shooterRating(scorer) - ratings.shooterReference(),
                    goalieRating - ratings.goalieReference(), defenceRating - ratings.defenceReference()));
                var result = shootingAtEmptyNet ? AttemptOutcome.ON_NET
                    : outcome.sample(new ShotContext(state + "/" + position, 70, 70, 70, 1),
                        game.stream(Subsystem.GAME_ATTEMPT_OUTCOME, "seg:"+period+":"+remaining+":"+side+":"+i));
                int[] scorerStats = stats.get(scorer);
                if (result == AttemptOutcome.BLOCKED) { scorerStats[2]++; continue; }
                if (result == AttemptOutcome.MISSED) { scorerStats[1]++; continue; }
                shots[side]++; scorerStats[0]++;
                if (fiveOnFive) {
                    players.forEach(id -> own.extra.get(id).shotsFor++);
                    defenders.forEach(id -> defendingTeam.extra.get(id).shotsAgainst++);
                }
                if (ppRemaining[side] > 0 && !shootingAtEmptyNet) own.ppShots++;
                if (ppRemaining[1-side] > 0 && !shootingAtEmptyNet) defendingTeam.pkShotsAgainst++;
                double p = shootingAtEmptyNet ? emptyNetModel.goalProbability(1) : 0;
                if (!shootingAtEmptyNet) p = goalModel.probability(new GoalProbabilityContext(state + "/" + position + "/" + shotType, tier,
                    ratings.shooterRating(scorer), goalieRating, defenceRating, ratings.shooterReference(),
                    ratings.goalieReference(), ratings.defenceReference(), 0, 1));
                if (!pulled[1-side]) {
                    goalies.get(defendingGoalieId)[1]++;
                    goalies.get(defendingGoalieId)[4] += p;
                    goalieExtra.get(defendingGoalieId).shotsByDangerTier.merge(tier.name().toLowerCase(Locale.ROOT), 1, Integer::sum);
                    goalieExtra.get(defendingGoalieId).shotsByZone.merge(shotZone, 1, Integer::sum);
                }
                own.expectedGoalsFor += p;
                defendingTeam.expectedGoalsAgainst += p;
                own.extra.get(scorer).individualXg += p;
                if (fiveOnFive) {
                    for (long id : players) own.extra.get(id).xgFor += p;
                    for (long id : defenders) defendingTeam.extra.get(id).xgAgainst += p;
                }
                if (dt <= 1 || game.stream(Subsystem.GAME_GOALS, "seg:"+period+":"+remaining+":"+side+":"+i).nextDouble() >= p) {
                    if (!pulled[1-side]) {
                        goalies.get(defendingGoalieId)[2]++;
                        goalieExtra.get(defendingGoalieId).savesByDangerTier.merge(tier.name().toLowerCase(Locale.ROOT), 1, Integer::sum);
                        goalieExtra.get(defendingGoalieId).savesByZone.merge(shotZone, 1, Integer::sum);
                        double reboundChance = reboundModel.probability(goalieRating, ratings.goalieReference(), 1);
                        if (game.stream(Subsystem.GAME_REBOUND, "seg:"+period+":"+remaining+":"+side+":"+i).nextDouble() < reboundChance) {
                            goalies.get(defendingGoalieId)[7]++;
                            int offset = dt > 1 ? game.stream(Subsystem.GAME_REBOUND,
                                "time:seg:"+period+":"+remaining+":"+side+":"+i).nextInt(1, dt) : 0;
                            long defendingTeamId = side == 0 ? input.away().teamId() : input.home().teamId();
                            reboundEvents.add(new ReboundEvent(period, remaining - offset, defendingTeamId,
                                defendingGoalieId, scorer, shotType, shotZone));
                        }
                    }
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
                .map(id -> new AssistCandidate(id, 1.0 / Math.max(1, players.size()), ratings.playmakingRating(id), 0,
                        own.assignment.defensePairs().stream().anyMatch(pair -> pair.contains(id)))).toList();
                GoalAssists credited = assistModel.choose(assistCandidates, scorer, 1, ppRemaining[side] > 0,
                    game.stream(Subsystem.GAME_ASSISTS, "seg:"+period+":"+remaining+":"+side+":"+i));
                credited.primary().ifPresent(id -> stats.get(id)[8]++);
                credited.secondary().ifPresent(id -> stats.get(id)[9]++);
                long team = side == 0 ? input.home().teamId() : input.away().teamId();
                Strength strength = shootingAtEmptyNet ? Strength.EMPTY_NET : ppRemaining[side] > 0 ? Strength.POWER_PLAY
                    : ppRemaining[1-side] > 0 ? Strength.SHORT_HANDED : Strength.EVEN_STRENGTH;
                List<Long> defending = defenders;
                if (fiveOnFive) {
                    players.forEach(id -> own.extra.get(id).goalsFor++);
                    defenders.forEach(id -> defendingTeam.extra.get(id).goalsAgainst++);
                }
                applyPlusMinus(players, defending, strength, stats);
                int seq = events.size()+1;
                GoalEvent event = new GoalEvent(input.gameId(), seq, period, eventRemaining, team, scorer, credited.primary(),
                    credited.secondary(), strength, shotType, shotZone, overtime, shootingAtEmptyNet, false,
                    score[side] == score[1-side], score[side] > score[1-side]);
                events.add(event); plays.add(new ScoringPlay(period, eventRemaining, team, scorer, credited.primary(), credited.secondary(),
                    strength, tier.name()+" wrist shot"));
                if (overtime) break;
            }
        }
        return stoppage;
    }

    private static List<Long> pp1Players(LineAssignment assignment, Set<Long> unavailable, int defensePairIndex) {
        return java.util.stream.Stream.concat(assignment.forwardLines().get(0).stream(), assignment.defensePairs().get(defensePairIndex).stream())
            .filter(id -> !unavailable.contains(id)).sorted().toList();
    }

    private static String sampleSaveZone(double[] shares, java.util.random.RandomGenerator random) {
        String[] zones = {"glove_high", "glove_low", "blocker_high", "blocker_low", "five_hole"};
        double roll = random.nextDouble();
        for (int i=0;i<shares.length;i++) { roll -= shares[i]; if (roll < 0) return zones[i]; }
        return zones[zones.length-1];
    }

    private static long keyedPlayer(List<Long> players, java.util.random.RandomGenerator random) {
        return players.stream().sorted().toList().get(random.nextInt(players.size()));
    }
    private int[] shootout(GameRandom game, LineAssignment home, LineAssignment away, int[] score,
            long homeGoalieId, long awayGoalieId, Map<Long,double[]> goalieStats) {
        int[] goals = {0,0};
        for (int round=0; round<3; round++) for (int side=0; side<2; side++) {
            LineAssignment lines = side==0 ? home : away;
            long player = skaters(lines).get(round % skaters(lines).size());
            double logOdds = Math.log(.33 / .67)
                + params.gamePlay().shootoutShooterCoefficient() * (70 - 70) / 10.0
                - params.gamePlay().shootoutGoalieCoefficient() * (70 - 70) / 10.0;
            boolean made = game.stream(Subsystem.GAME_SHOOTOUT, player).nextDouble() < 1.0 / (1.0 + Math.exp(-logOdds));
            long goalie = side == 0 ? awayGoalieId : homeGoalieId;
            goalieStats.get(goalie)[5]++;
            if (!made) goalieStats.get(goalie)[6]++;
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

    private static final class SkaterExtra {
        int attemptsFor, attemptsAgainst, shotsFor, shotsAgainst, goalsFor, goalsAgainst;
        double xgFor, xgAgainst, individualXg;
        final int[] faceoffs = new int[6];
        final int[] zoneStarts = new int[3];
        final Map<String,Integer> shotsByType = new TreeMap<>();
    }

    private static final class GoalieExtra {
        final Map<String,Integer> savesByDangerTier = new TreeMap<>();
        final Map<String,Integer> shotsByDangerTier = new TreeMap<>();
        final Map<String,Integer> savesByZone = new TreeMap<>();
        final Map<String,Integer> shotsByZone = new TreeMap<>();
    }

    private static GoalieGameComponents goalieComponents(long goalieId, int wins, int losses, int overtimeLosses,
            Map<Long,GoalieExtra> extras) {
        GoalieExtra extra = extras.get(goalieId);
        return new GoalieGameComponents(wins, losses, overtimeLosses, extra.savesByDangerTier,
            extra.shotsByDangerTier, extra.savesByZone, extra.shotsByZone);
    }

    private static final class TeamShiftState {
        final com.hockeysim.engine.seam.TeamView view;
        final LineAssignment assignment;
        final long goalieId;
        final boolean home;
        final double paceMultiplier;
        int powerPlayDefensePairIndex;
        boolean goaliePulled;
        final Set<Long> unavailable = new HashSet<>();
        final Map<Long,int[]> stats = new TreeMap<>();
        final Map<Long,SkaterExtra> extra;
        int faceoffsWon, faceoffsLost, ppShots, pkShotsAgainst;
        double expectedGoalsFor, expectedGoalsAgainst;
        DeploymentDecision decision;
        ShiftClock forwardClock, defenseClock;
        TeamShiftState(com.hockeysim.engine.seam.TeamView view, LineAssignment assignment, long goalieId, boolean home,
                Map<Long,int[]> allStats, Map<Long,SkaterExtra> extra, double paceMultiplier) {
            this.view = view; this.assignment = assignment; this.goalieId = goalieId; this.home = home;
            this.paceMultiplier = paceMultiplier;
            this.extra = extra;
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
    private long centerId(List<Long> players) {
        return players.stream().filter(id -> ratings.position(id).equals("C"))
            .max(Comparator.comparingDouble((Long id) -> ratings.faceoffRating(id)).thenComparingLong(id -> -id))
            .or(() -> players.stream().max(Comparator.comparingDouble((Long id) -> ratings.faceoffRating(id)).thenComparingLong(id -> -id)))
            .orElseThrow(() -> new IllegalStateException("no faceoff taker on ice"));
    }

    private static void recordFaceoff(List<Long> homeIce, List<Long> awayIce, long homeCenter, long awayCenter, FaceoffOutcome outcome,
            TeamShiftState home, TeamShiftState away) {
        int homeZone = outcome.zone() == FaceoffZone.OFFENSIVE ? 0 : outcome.zone() == FaceoffZone.DEFENSIVE ? 1 : 2;
        int awayZone = homeZone == 0 ? 1 : homeZone == 1 ? 0 : 2;
        for (long id : homeIce) home.extra.get(id).zoneStarts[homeZone]++;
        for (long id : awayIce) away.extra.get(id).zoneStarts[awayZone]++;
        if (outcome.homeWon()) {
            home.extra.get(homeCenter).faceoffs[homeZone * 2]++;
            away.extra.get(awayCenter).faceoffs[awayZone * 2 + 1]++;
            home.faceoffsWon++; away.faceoffsLost++;
        } else {
            away.extra.get(awayCenter).faceoffs[awayZone * 2]++;
            home.extra.get(homeCenter).faceoffs[homeZone * 2 + 1]++;
            away.faceoffsWon++; home.faceoffsLost++;
        }
    }

    private static TeamGameStats teamStat(GameInput input, TeamShiftState shift, long teamId, int goalsFor,
            int goalsAgainst, int attempts, int shots, int ppOps, int ppGoals, int pkOps, int pkGoalsAgainst,
            Map<Long, int[]> stats, List<GoalEvent> events) {
        int actualGoalsFor = shift.stats.keySet().stream().mapToInt(id -> stats.get(id)[3]).sum();
        int actualGoalsAgainst = (int) events.stream().filter(e -> e.scoringTeamId() != teamId).count();
        int hits = shift.stats.keySet().stream().mapToInt(id -> stats.get(id)[7]).sum();
        int blocks = shift.stats.keySet().stream().mapToInt(id -> stats.get(id)[10]).sum();
        int pim = shift.stats.keySet().stream().mapToInt(id -> stats.get(id)[16]).sum();
        return new TeamGameStats(input.gameId(), teamId, actualGoalsFor, actualGoalsAgainst, attempts, shots,
            shift.expectedGoalsFor, shift.expectedGoalsAgainst,
            ppOps, ppGoals, pkOps, pkGoalsAgainst, shift.faceoffsWon, shift.faceoffsLost, hits, blocks, pim,
            new TeamGameComponents(shift.ppShots, shift.pkShotsAgainst));
    }

    private static SkaterGameStats stat(GameInput in, long team, long player, int[] x, SkaterExtra extra,
            List<GoalEvent> events) {
        List<GoalEvent> credited = events.stream().filter(e -> e.scoringTeamId() == team).toList();
        int ppg = (int) credited.stream().filter(e -> e.scorerId() == player && e.strength() == Strength.POWER_PLAY).count();
        int ppa = (int) credited.stream().filter(e -> e.strength() == Strength.POWER_PLAY
            && (e.primaryAssistId().orElse(-1) == player || e.secondaryAssistId().orElse(-1) == player)).count();
        int shg = (int) credited.stream().filter(e -> e.scorerId() == player && e.strength() == Strength.SHORT_HANDED).count();
        int sha = (int) credited.stream().filter(e -> e.strength() == Strength.SHORT_HANDED
            && (e.primaryAssistId().orElse(-1) == player || e.secondaryAssistId().orElse(-1) == player)).count();
        int gwg = (int) credited.stream().filter(e -> e.scorerId() == player && e.gameWinning()).count();
        int otg = (int) credited.stream().filter(e -> e.scorerId() == player && e.overtime()).count();
        int eng = (int) credited.stream().filter(e -> e.scorerId() == player && e.emptyNet()).count();
        int tying = (int) credited.stream().filter(e -> e.scorerId() == player && e.gameTying()).count();
        int goAhead = (int) credited.stream().filter(e -> e.scorerId() == player && e.goAhead()).count();
        int third = (int) credited.stream().filter(e -> e.scorerId() == player && e.period() == 3).count();
        Map<String,Integer> goalsByType = new TreeMap<>();
        credited.stream().filter(e -> e.scorerId() == player).forEach(e -> goalsByType.merge(e.shotType().toLowerCase(Locale.ROOT), 1, Integer::sum));
        Map<String,Integer> shotsByType = extra.shotsByType;
        SkaterGameComponents components = new SkaterGameComponents(ppg, ppa, shg, sha, gwg, otg, eng, tying,
            goAhead, third, extra.individualXg, goalsByType, shotsByType, extra.attemptsFor, extra.attemptsAgainst,
            extra.shotsFor, extra.shotsAgainst, extra.xgFor, extra.xgAgainst, extra.goalsFor, extra.goalsAgainst,
            extra.zoneStarts[0], extra.zoneStarts[1], extra.zoneStarts[2], extra.faceoffs[0], extra.faceoffs[1],
            extra.faceoffs[2], extra.faceoffs[3], extra.faceoffs[4], extra.faceoffs[5]);
        return new SkaterGameStats(in.gameId(), team, player, x[3], x[8], x[9], x[0], x[1], x[2], x[6], x[4], x[13], x[14], x[15], x[5],
            x[7],x[19],x[10],x[11],x[12],x[16],x[17],x[18],0,0,components);
    }
}
