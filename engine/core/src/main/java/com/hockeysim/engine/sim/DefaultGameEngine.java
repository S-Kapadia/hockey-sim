package com.hockeysim.engine.sim;

import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.rng.GameRandom;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.rng.Subsystem;
import com.hockeysim.engine.sim.penalties.D2cPenaltyModel;
import com.hockeysim.engine.sim.penalties.PenaltyContext;
import com.hockeysim.engine.sim.penalties.PenaltyOutcome;
import com.hockeysim.engine.sim.penalties.PenaltyBox;
import com.hockeysim.engine.seam.LineAssignment;
import com.hockeysim.engine.seam.TeamController;
import com.hockeysim.engine.sim.deployment.DeploymentContext;
import com.hockeysim.engine.sim.deployment.DeploymentDecision;
import com.hockeysim.engine.sim.deployment.GoalieStartPolicy;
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
        var scheduledGame = input.seasonSchedule().stream().filter(item -> item.id() == input.gameId()).findFirst()
            .orElseGet(() -> new com.hockeysim.engine.storage.ScheduleGameRecord(input.gameId(), input.season(),
                input.date(), input.home().teamId(), input.away().teamId(), "evening"));
        var goaliePolicy = new GoalieStartPolicy();
        long homeGoalieId = goaliePolicy.chooseStarter(input.home().teamId(), scheduledGame, h.startingGoalieId(),
            h.backupGoalieId(), input.seasonSchedule(), input.goalieStartDates(), params.seasonSchedule(), game);
        long awayGoalieId = goaliePolicy.chooseStarter(input.away().teamId(), scheduledGame, a.startingGoalieId(),
            a.backupGoalieId(), input.seasonSchedule(), input.goalieStartDates(), params.seasonSchedule(), game);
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
        int[] fights = {0};
        PenaltyBox[] penaltyBoxes = {new PenaltyBox(), new PenaltyBox()};
        int[] ppOps = {0, 0}, ppGoals = {0, 0};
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
            game.stream(Subsystem.GAME_ATTEMPTS, "team-game-pace:" + input.home().teamId()))
            * (1 + params.gamePlay().homeIceShotVolumeBias());
        double awayPace = TeamGamePaceSampler.sample(params.gamePlay().teamGamePaceSigma(),
            game.stream(Subsystem.GAME_ATTEMPTS, "team-game-pace:" + input.away().teamId()))
            * (1 - params.gamePlay().homeIceShotVolumeBias());
        Map<String,long[]> shiftLengthTotals = new TreeMap<>();
        Map<String,long[]> fiveOnFiveUnitStats = new TreeMap<>();
        Map<String,Long> fiveOnFiveForwardMatchupSeconds = new TreeMap<>();
        TeamShiftState homeShift = new TeamShiftState(input.home(), h, homeGoalieId, true, skater, skaterExtra, homePace, shiftLengthTotals);
        TeamShiftState awayShift = new TeamShiftState(input.away(), a, awayGoalieId, false, skater, skaterExtra, awayPace, shiftLengthTotals);
        refreshDeployments(input, awayShift, homeShift, new int[]{score[1], score[0]}, 1200, true, true, false);
        refreshDeployments(input, homeShift, awayShift, score, 1200, true, true, true);
        logInputDigest(input, h, a, homeGoalieId, awayGoalieId, homeShift, awayShift);
        int totalRegulation = 3600;
        int period = 1;
        int remaining = 1200;
        int elapsed = 0;
        int loopIterations = 0;
        while (elapsed < totalRegulation) {
            refreshIfClockExpired(input, homeShift, awayShift, score, remaining);
            refreshIfClockExpired(input, awayShift, homeShift, new int[]{score[1], score[0]}, remaining);
            int dt = Math.min(45, Math.min(remaining, Math.min(totalRegulation - elapsed,
                Math.min(homeShift.secondsToBoundary(), awayShift.secondsToBoundary()))));
            guardGameProgress(++loopIterations, dt, period, remaining, homeShift, awayShift, penaltyBoxes);
            boolean stoppage = segment(input, game, volume, outcome, danger, goalsModel, reboundModel, shooter, assistModel, faceoffs, faceoffsPerGame, homeShift, awayShift, score, attempts, shots,
                skater, goalies, goalieExtra, events, reboundEvents, plays, tierShots, tierShotsByPosition, injuryEvents, period, remaining, dt, false, penaltyBoxes, ppOps, ppGoals, emptyNetGoals, goaliePulls, fights, fiveOnFiveUnitStats, fiveOnFiveForwardMatchupSeconds);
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
                        refreshIfClockExpired(input, homeShift, awayShift, score, remaining);
                        refreshIfClockExpired(input, awayShift, homeShift, new int[]{score[1], score[0]}, remaining);
                        int dt = Math.min(45, Math.min(remaining, Math.min(homeShift.secondsToBoundary(), awayShift.secondsToBoundary())));
                        guardGameProgress(++loopIterations, dt, otPeriod, remaining, homeShift, awayShift, penaltyBoxes);
                        boolean stoppage = segment(input, game, volume, outcome, danger, goalsModel, reboundModel, shooter, assistModel, faceoffs, faceoffsPerGame, homeShift, awayShift, score, attempts, shots,
                            skater, goalies, goalieExtra, events, reboundEvents, plays, tierShots, tierShotsByPosition, injuryEvents, otPeriod, remaining, dt, false, penaltyBoxes, ppOps, ppGoals, emptyNetGoals, goaliePulls, fights, fiveOnFiveUnitStats, fiveOnFiveForwardMatchupSeconds);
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
                    refreshIfClockExpired(input, homeShift, awayShift, score, remaining);
                    refreshIfClockExpired(input, awayShift, homeShift, new int[]{score[1], score[0]}, remaining);
                    int dt = Math.min(45, Math.min(remaining, Math.min(homeShift.secondsToBoundary(), awayShift.secondsToBoundary())));
                    guardGameProgress(++loopIterations, dt, 4, remaining, homeShift, awayShift, penaltyBoxes);
                    boolean stoppage = segment(input, game, volume, outcome, danger, goalsModel, reboundModel, shooter, assistModel, faceoffs, faceoffsPerGame, homeShift, awayShift, score, attempts, shots,
                        skater, goalies, goalieExtra, events, reboundEvents, plays, tierShots, tierShotsByPosition, injuryEvents, 4, remaining, dt, true, penaltyBoxes, ppOps, ppGoals, emptyNetGoals, goaliePulls, fights, fiveOnFiveUnitStats, fiveOnFiveForwardMatchupSeconds);
                    boolean[] he = homeShift.advance(dt), ae = awayShift.advance(dt);
                    refreshDeployments(input, homeShift, awayShift, score, remaining-dt, stoppage || he[0], stoppage || he[1], stoppage);
                    refreshDeployments(input, awayShift, homeShift, new int[]{score[1],score[0]}, remaining-dt, stoppage || ae[0], stoppage || ae[1], stoppage);
                    overtimeSeconds += dt;
                    remaining -= dt;
                }
            }
            if (score[0] == score[1] && input.mode() == GameMode.REGULAR_SEASON) {
                so = true;
                int tiedScoreBeforeShootout = score[0];
                int[] shoot = shootout(game, h, a, score, homeGoalieId, awayGoalieId, goalies);
                shootoutHomeGoals = shoot[0]; shootoutAwayGoals = shoot[1];
                if (score[0] == score[1]) { // sudden death is bounded only by a keyed eventual decision
                    int round = 0;
                    while (shootoutHomeGoals == shootoutAwayGoals) {
                        for (int side = 0; side < 2; side++) {
                            var r = game.stream(Subsystem.GAME_SHOOTOUT, "sudden:" + round + ":" + side);
                            long goalie = side == 0 ? awayGoalieId : homeGoalieId;
                            goalies.get(goalie)[5]++;
                            if (r.nextDouble() < .33) {
                                if (side == 0) shootoutHomeGoals++; else shootoutAwayGoals++;
                                score[side]++;
                            } else goalies.get(goalie)[6]++;
                        }
                        round++;
                    }
                }
                if (shootoutHomeGoals > shootoutAwayGoals) {
                    score[0] = tiedScoreBeforeShootout + 1;
                    score[1] = tiedScoreBeforeShootout;
                } else {
                    score[0] = tiedScoreBeforeShootout;
                    score[1] = tiedScoreBeforeShootout + 1;
                }
                // Record shootout goals separately from regulation/OT goal events.
                plays.add(new ScoringPlay(5, 0, score[0] > score[1] ? input.home().teamId() : input.away().teamId(),
                    score[0] > score[1] ? h.startingGoalieId() : a.startingGoalieId(), OptionalLong.empty(), OptionalLong.empty(),
                    Strength.EVEN_STRENGTH, "Shootout " + shootoutHomeGoals + "-" + shootoutAwayGoals));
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
        boolean regularSeason = input.mode() == GameMode.REGULAR_SEASON;
        int homeWins = homeWin ? 1 : 0, homeLosses = !homeWin && (!ot || !regularSeason) ? 1 : 0,
            homeOtLosses = !homeWin && ot && regularSeason ? 1 : 0;
        int awayWins = !homeWin ? 1 : 0, awayLosses = homeWin && (!ot || !regularSeason) ? 1 : 0,
            awayOtLosses = homeWin && ot && regularSeason ? 1 : 0;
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
        homeShift.finishShifts(); awayShift.finishShifts();
        Map<String, ShiftLengthSummary> shiftLengths = new TreeMap<>();
        shiftLengthTotals.forEach((key, value) -> shiftLengths.put(key, new ShiftLengthSummary((int) value[0], value[1])));
        GameSummary summary = new GameSummary(plays, threeStars, shootoutHomeGoals, shootoutAwayGoals, tierShots, attempts[0], attempts[1], shots[0], shots[1],
            overtimeSeconds, input.mode() == GameMode.PLAYOFF && ot ? 5 : input.mode() == GameMode.REGULAR_SEASON && ot ? 3 : 0,
            ppOps[0] + ppOps[1], ppGoals[0] + ppGoals[1], emptyNetGoals[0], goaliePulls[0], injuryEvents, reboundEvents,
            tierShotsByPosition, shiftLengths, fights[0], onIceUnitStats(fiveOnFiveUnitStats), fiveOnFiveForwardMatchupSeconds);
        return new GameResult(input.gameId(), input.date(), input.home().teamId(), input.away().teamId(), score[0], score[1], ot, so,
            summary, events, stats, goalieStats, teamStats);
    }

    private void logInputDigest(GameInput input, LineAssignment homeLines, LineAssignment awayLines,
            long homeStarter, long awayStarter, TeamShiftState home, TeamShiftState away) {
        if (!Boolean.getBoolean("hockeysim.input.digest")) return;
        String lines = homeLines + "|" + awayLines;
        String goalies = homeStarter + ":" + homeLines.backupGoalieId() + "|" + awayStarter + ":" + awayLines.backupGoalieId();
        String schedule = input.gameId() + ":" + input.season() + ":" + input.date() + ":" + input.home().teamId()
            + ":" + input.away().teamId() + ":" + input.mode() + "|" + input.seasonSchedule().stream()
            .map(g -> g.id() + ":" + g.date() + ":" + g.homeTeamId() + ":" + g.awayTeamId() + ":" + g.phase())
            .collect(java.util.stream.Collectors.joining(";"));
        String history = new java.util.TreeMap<>(input.goalieStartDates()).entrySet().stream()
            .map(e -> e.getKey() + ":" + e.getValue().stream().sorted().toList())
            .collect(java.util.stream.Collectors.joining(";"));
        java.util.Set<Long> ids = new java.util.TreeSet<>();
        java.util.stream.Stream.of(homeLines, awayLines).forEach(assignment -> {
            assignment.forwardLines().forEach(ids::addAll); assignment.defensePairs().forEach(ids::addAll);
            ids.add(assignment.startingGoalieId()); ids.add(assignment.backupGoalieId());
        });
        String ratingValues = ids.stream().map(id -> id + ":" + ratings.position(id) + ":" + ratings.archetype(id)
            + ":" + ratings.shotGeneration(id) + ":" + ratings.shooterRating(id) + ":" + ratings.defensiveRating(id)
            + ":" + ratings.playmakingRating(id) + ":" + ratings.faceoffRating(id) + ":" + ratings.goalieZoneRating(id, "glove_high")
            + ":" + ratings.goalieZoneRating(id, "glove_low") + ":" + ratings.goalieZoneRating(id, "blocker_high")
            + ":" + ratings.goalieZoneRating(id, "blocker_low") + ":" + ratings.goalieZoneRating(id, "five_hole"))
            .collect(java.util.stream.Collectors.joining(";"));
        String pp = ppPlayers(homeLines, Set.of(), 0, 0) + "|" + ppPlayers(homeLines, Set.of(),
            Math.min(1, homeLines.defensePairs().size() - 1), Math.min(1, homeLines.forwardLines().size() - 1)) + "|"
            + ppPlayers(awayLines, Set.of(), 0, 0) + "|" + ppPlayers(awayLines, Set.of(),
            Math.min(1, awayLines.defensePairs().size() - 1), Math.min(1, awayLines.forwardLines().size() - 1));
        String pk = pkPlayers(home, 0) + "|" + pkPlayers(home, 1) + "|" + pkPlayers(away, 0) + "|" + pkPlayers(away, 1);
        String[] fields = {"lines=" + digest(lines), "goalies=" + digest(goalies), "schedule=" + digest(schedule),
            "goalieHistory=" + digest(history), "ratings=" + digest(ratingValues), "rng=" + digest(random.gameKeyDescriptor(input.season(), input.gameId())),
            "params=" + params.version().sha256Hash(), "pp=" + digest(pp), "pk=" + digest(pk)};
        String all = digest(String.join("|", fields));
        System.out.println("GAME_INPUT_DIGEST|" + input.gameId() + "|" + input.date() + "|" + all + "|" + String.join("|", fields));
    }

    private static String digest(String value) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private static double goalieWasStartedYesterday(long goalieId, GameInput input, double fatigueShift) {
        boolean startedYesterday = input.goalieStartDates().getOrDefault(goalieId, List.of()).stream()
            .anyMatch(date -> java.time.temporal.ChronoUnit.DAYS.between(date, input.date()) == 1);
        // The authored shift is on goalie performance/save logit; this model adds to opponent goal logit.
        return startedYesterday ? -fatigueShift : 0.0;
    }

    private static void guardGameProgress(int iteration, int dt, int period, int remaining,
            TeamShiftState home, TeamShiftState away, PenaltyBox[] boxes) {
        if (dt > 0 && iteration <= 10_000) return;
        throw new IllegalStateException("game progress stalled: iteration=" + iteration + ", dt=" + dt
            + ", period=" + period + ", remaining=" + remaining + ", home=" + home.clockState()
            + ", away=" + away.clockState() + ", homePenaltyBox=" + boxes[0].describe()
            + ", awayPenaltyBox=" + boxes[1].describe());
    }

    private void refreshIfClockExpired(GameInput input, TeamShiftState own, TeamShiftState opponent,
            int[] score, int remaining) {
        boolean forwards = own.hasExpiredForwardClock(), defense = own.hasExpiredDefenseClock();
        if (forwards || defense) refreshDeployments(input, own, opponent, score, remaining, forwards, defense, false);
    }

    private static void addFiveOnFiveUnitTime(TeamShiftState team, Map<String,long[]> totals, int seconds) {
        addUnitTime(totals, "F" + (team.decision.forwardLineIndex() + 1), seconds);
        addUnitTime(totals, "D" + (team.decision.defensePairIndex() + 1), seconds);
    }

    private static void addUnitTime(Map<String,long[]> totals, String unit, int seconds) {
        totals.computeIfAbsent(unit, ignored -> new long[3])[0] += seconds;
    }

    private static void recordFiveOnFiveUnitShot(TeamShiftState attacking, TeamShiftState defending,
            Map<String,long[]> totals) {
        totals.computeIfAbsent("F" + (attacking.decision.forwardLineIndex() + 1), ignored -> new long[3])[1]++;
        totals.computeIfAbsent("D" + (attacking.decision.defensePairIndex() + 1), ignored -> new long[3])[1]++;
        totals.computeIfAbsent("F" + (defending.decision.forwardLineIndex() + 1), ignored -> new long[3])[2]++;
        totals.computeIfAbsent("D" + (defending.decision.defensePairIndex() + 1), ignored -> new long[3])[2]++;
    }

    private static Map<String,GameSummary.OnIceUnitStat> onIceUnitStats(Map<String,long[]> totals) {
        Map<String,GameSummary.OnIceUnitStat> result = new TreeMap<>();
        totals.forEach((unit, values) -> result.put(unit, new GameSummary.OnIceUnitStat(values[0],
            Math.toIntExact(values[1]), Math.toIntExact(values[2]))));
        return Map.copyOf(result);
    }

    private boolean segment(GameInput input, GameRandom game, D2cAttemptVolumeModel volume, AdjustedAttemptOutcomeModel outcome,
            D2cDangerTierModel danger, D2cGoalModel goalModel, D2cReboundModel reboundModel, WeightedShooterSelector shooter,
            D2cScoringAttributionModel assistModel, D2cFaceoffModel faceoffModel, double faceoffsPerGame, TeamShiftState home,
            TeamShiftState away, int[] score, int[] attempts, int[] shots, Map<Long,int[]> stats, Map<Long,double[]> goalies,
            Map<Long,GoalieExtra> goalieExtra, List<GoalEvent> events, List<ReboundEvent> reboundEvents,
            List<ScoringPlay> plays, EnumMap<DangerTier,Integer> tierShots, Map<String, Integer> tierShotsByPosition,
            List<InjuryEvent> injuryEvents,
            int period, int remaining, int dt, boolean overtime,
            PenaltyBox[] penaltyBoxes, int[] ppOps, int[] ppGoals, int[] emptyNetGoals, int[] goaliePulls, int[] fights,
            Map<String,long[]> fiveOnFiveUnitStats, Map<String,Long> fiveOnFiveForwardMatchupSeconds) {
        boolean stoppage = false;
        D2cPenaltyModel penaltyModel = new D2cPenaltyModel(params.baseRates(), params.gamePlay(), Map.of(), warning);
        OtherEventModel otherEvents = new OtherEventModel(params.baseRates(), params.gamePlay(), Map.of(), warning);
        InGameInjuryModel injuries = new InGameInjuryModel(params.gamePlay());
        GoaliePullPolicy pullPolicy = new GoaliePullPolicy(params.gamePlay());
        EmptyNetModel emptyNetModel = new EmptyNetModel(params.baseRates(), params.gamePlay(), warning);
        int[] ppRemaining = {penaltyBoxes[1].shortHandedSeconds(), penaltyBoxes[0].shortHandedSeconds()};
        if (penaltyModel.fightOccurs(dt, game.stream(Subsystem.GAME_PENALTIES,
                "fight:" + period + ":" + remaining))) {
            recordFight(home.players(), away.players(), stats, fights, game.stream(Subsystem.GAME_PENALTIES,
                "fight-attribution:" + period + ":" + remaining));
        }
        penaltyBoxes[0].advance(dt); penaltyBoxes[1].advance(dt);
        ppRemaining[0] = penaltyBoxes[1].shortHandedSeconds(); ppRemaining[1] = penaltyBoxes[0].shortHandedSeconds();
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
            TeamShiftState penalizedTeam = side == 0 ? home : away;
            TeamShiftState drawingTeam = side == 0 ? away : home;
            double discipline = averageRating(penalizedTeam.players(), ratings::disciplineRating);
            double physical = averageRating(penalizedTeam.players(), ratings::physicalRating);
            double agitators = drawingTeam.players().stream().filter(id -> ratings.archetype(id).toLowerCase(Locale.ROOT)
                .contains("agitator")).count() / (double)Math.max(1, drawingTeam.players().size());
            var penalty = penaltyModel.sample(new PenaltyContext("5v5/all", dt, discipline, physical, 70, agitators, 1),
                game.stream(Subsystem.GAME_PENALTIES, "seg:"+period+":"+remaining+":"+side));
            boolean penalized = penalty == PenaltyOutcome.MINOR || penalty == PenaltyOutcome.DOUBLE_MINOR
                || penalty == PenaltyOutcome.MAJOR || penalty == PenaltyOutcome.COINCIDENTAL_MINORS;
            if (penalized) {
                if (!penalizedTeam.players().isEmpty()) {
                    double meanPhysical = averageRating(penalizedTeam.players(), ratings::physicalRating);
                    double meanDiscipline = averageRating(penalizedTeam.players(), ratings::disciplineRating);
                    long offender = weightedPlayer(penalizedTeam.players(), game.stream(Subsystem.GAME_PENALTIES,
                        "offender:"+period+":"+remaining+":"+side), id -> Math.exp(
                            params.gamePlay().penaltyPhysicalCoefficient() * (ratings.physicalRating(id)-meanPhysical)/10.0
                            + params.gamePlay().penaltyDisciplineCoefficient() * (ratings.disciplineRating(id)-meanDiscipline)/10.0));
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
            if (penalized && penalty == PenaltyOutcome.COINCIDENTAL_MINORS) {
                penaltyBoxes[0].addCoincidentalMinor(); penaltyBoxes[1].addCoincidentalMinor();
                stoppage = true;
            } else if (penalized) {
                boolean existingPenalty = penaltyBoxes[side].isShortHanded();
                penaltyBoxes[side].add(penalty == PenaltyOutcome.MAJOR ? new PenaltyBox.Penalty(300, false, false)
                    : penalty == PenaltyOutcome.DOUBLE_MINOR ? new PenaltyBox.Penalty(240, true, true)
                    : new PenaltyBox.Penalty(120, true, false));
                ppRemaining[1-side] = penaltyBoxes[side].shortHandedSeconds();
                if (!existingPenalty) {
                    ppOps[1-side]++;
                    drawingTeam.powerPlayForwardLineIndex = game.stream(Subsystem.GAME_DEPLOYMENT,
                        "pp-forward-unit:" + period + ":" + remaining + ":" + drawingTeam.view.teamId()).nextDouble()
                        < params.gamePlay().powerPlayTopPairShare() ? 0 : 1;
                    drawingTeam.powerPlayDefensePairIndex = Math.min(drawingTeam.powerPlayForwardLineIndex,
                        drawingTeam.assignment.defensePairs().size() - 1);
                }
                stoppage = true;
            }
        }
        ppRemaining[0] = penaltyBoxes[1].shortHandedSeconds(); ppRemaining[1] = penaltyBoxes[0].shortHandedSeconds();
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
            own.powerPlayActive = ppRemaining[side] > 0;
            own.penaltyKillActive = ppRemaining[1-side] > 0;
            boolean shootingAtEmptyNet = pulled[1-side];
            boolean coincidental = penaltyBoxes[0].hasCoincidental() && penaltyBoxes[1].hasCoincidental()
                && !penaltyBoxes[0].isShortHanded() && !penaltyBoxes[1].isShortHanded();
            String state = manpowerState(shootingAtEmptyNet, overtime, coincidental, pulled[side],
                ppRemaining[side], ppRemaining[1-side], penaltyBoxes[side].manDownCount(),
                penaltyBoxes[1-side].manDownCount());
            String scoreState = score[side] > score[1-side] ? "leading" : score[side] < score[1-side] ? "trailing" : "tied";
            List<Long> players = new ArrayList<>((state.equals("5v4") || state.equals("5v3")) && !pulled[side]
                ? ppPlayers(own.assignment, own.unavailable, own.powerPlayDefensePairIndex, own.powerPlayForwardLineIndex)
                : state.equals("4v5") || state.equals("3v5") ? pkPlayers(own) : own.players());
            int ownSkaters = state.contains("v") ? Integer.parseInt(state.substring(0, state.indexOf('v'))) : 5;
            trimSkaters(players, ownSkaters, own.assignment);
            if (pulled[side]) own.assignment.forwardLines().stream().flatMap(Collection::stream).sorted()
                .filter(id -> !players.contains(id) && !own.unavailable.contains(id)).findFirst().ifPresent(players::add);
            players.sort(Long::compareTo);
            String shiftKind = state.equals("5v4") || state.equals("5v3")
                ? own.powerPlayForwardLineIndex == 0 ? "PP1" : "PP2"
                : state.equals("4v5") || state.equals("3v5") ? "PK" + (own.pkUnitIndex + 1) : "EV";
            updateOnIce(own, players, shiftKind);
            int strengthToiSlot = ppRemaining[side] > 0 ? 14 : ppRemaining[1-side] > 0 ? 15 : 13;
            players.forEach(id -> { stats.get(id)[4] += dt; stats.get(id)[strengthToiSlot] += dt; });
            TeamShiftState defendingTeam = side == 0 ? away : home;
            List<Long> defenders = new ArrayList<>(defendingTeam.players());
            int defendingSkaters = state.contains("v") ? Integer.parseInt(state.substring(state.indexOf('v') + 1)) : 5;
            trimSkaters(defenders, defendingSkaters, defendingTeam.assignment);
            if (pulled[1-side]) defendingTeam.assignment.forwardLines().stream().flatMap(Collection::stream).sorted()
                .filter(id -> !defenders.contains(id) && !defendingTeam.unavailable.contains(id)).findFirst().ifPresent(defenders::add);
            if (state.equals("5v5")) {
                addFiveOnFiveUnitTime(own, fiveOnFiveUnitStats, dt);
                String matchup = "F" + (own.decision.forwardLineIndex() + 1) + "_vs_F"
                    + (defendingTeam.decision.forwardLineIndex() + 1);
                fiveOnFiveForwardMatchupSeconds.merge(matchup, (long)dt, Long::sum);
            }
            OnIceAttemptRatings unitRatings = OnIceAttemptRatings.from(players, defenders, ratings);
            int count = shootingAtEmptyNet
                ? emptyNetModel.sampleAttempts(dt, 1, own.paceMultiplier, game.stream(Subsystem.GAME_ATTEMPTS, "en:"+period+":"+remaining+":"+side))
                : PoissonSampler.sample(volume.expectedAttempts(new AttemptRateContext(state + "/" + scoreState,
                        unitRatings.offence(), unitRatings.defence(), ratings.offenceReference(),
                        ratings.onIceDefenceReference(), dt, 1))
                        * own.paceMultiplier * (state.equals("3v3") ? params.gamePlay().overtimeAttemptMultiplier() : 1.0),
                    game.stream(Subsystem.GAME_ATTEMPTS, "segment:" + period + ":" + remaining + ":team:" + side));
            for (String eventName : List.of("hit", "takeaway", "giveaway", "blocked-shot")) {
                int eventCount = otherEvents.sampleCount(eventName, dt, 1,
                    game.stream(Subsystem.GAME_OTHER_EVENTS, "seg:"+period+":"+remaining+":"+side+":"+eventName));
                for (int eventIndex=0; eventIndex<eventCount && !players.isEmpty(); eventIndex++) {
                    List<Long> candidates = eventName.equals("blocked-shot") ? defenders : players;
                    if (candidates.isEmpty()) continue;
                    var attributionRng = game.stream(Subsystem.GAME_OTHER_EVENTS,
                        "attrib:"+period+":"+remaining+":"+side+":"+eventName+":"+eventIndex);
                    long creditedPlayer;
                    if (eventName.equals("hit")) {
                        double meanPhysical = averageRating(candidates, ratings::physicalRating);
                        creditedPlayer = weightedPlayer(candidates, attributionRng, id -> Math.exp(
                            params.gamePlay().hitPhysicalCoefficient() * (ratings.physicalRating(id)-meanPhysical)/10.0));
                    } else creditedPlayer = candidates.get(attributionRng.nextInt(candidates.size()));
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
                    int durationDays = params.injuryDuration().sampleDays(game.stream(Subsystem.GAME_INJURIES,
                        "duration:player:" + playerId));
                    injuryEvents.add(new InjuryEvent(teamId, playerId, period, injuryTime, durationDays));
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
                    recordFiveOnFiveUnitShot(own, defendingTeam, fiveOnFiveUnitStats);
                }
                if (ppRemaining[side] > 0 && !shootingAtEmptyNet) own.ppShots++;
                if (ppRemaining[1-side] > 0 && !shootingAtEmptyNet) defendingTeam.pkShotsAgainst++;
                double p = shootingAtEmptyNet ? emptyNetModel.goalProbability(1) : 0;
                if (!shootingAtEmptyNet) p = goalModel.probability(new GoalProbabilityContext(state + "/" + position + "/" + shotType, tier,
                    ratings.shooterRating(scorer), goalieRating, defenceRating, ratings.shooterReference(),
                    ratings.goalieReference(), ratings.defenceReference(), goalieWasStartedYesterday(defendingGoalieId,
                        input, params.seasonSchedule().backToBackGoalieFatigueLogitShift()), side == 0, 1));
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
                boolean powerPlayGoal = ppRemaining[side] > 0;
                boolean shortHandedGoal = ppRemaining[1-side] > 0;
                if (powerPlayGoal) ppGoals[side]++;
                if (powerPlayGoal) penaltyBoxes[1-side].onPowerPlayGoal();
                ppRemaining[side] = penaltyBoxes[1-side].shortHandedSeconds();
                List<AssistCandidate> assistCandidates = players.stream().filter(id -> id != scorer)
                .map(id -> new AssistCandidate(id, 1.0 / Math.max(1, players.size()), ratings.playmakingRating(id), 0,
                        own.assignment.defensePairs().stream().anyMatch(pair -> pair.contains(id)))).toList();
                GoalAssists credited = assistModel.choose(assistCandidates, scorer, 1, powerPlayGoal,
                    game.stream(Subsystem.GAME_ASSISTS, "seg:"+period+":"+remaining+":"+side+":"+i));
                credited.primary().ifPresent(id -> stats.get(id)[8]++);
                credited.secondary().ifPresent(id -> stats.get(id)[9]++);
                long team = side == 0 ? input.home().teamId() : input.away().teamId();
                Strength strength = goalStrength(powerPlayGoal, shortHandedGoal, shootingAtEmptyNet);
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

    static String manpowerState(boolean shootingAtEmptyNet, boolean overtime, boolean coincidental,
            boolean ownPulled, int ownPowerPlaySeconds, int opponentPowerPlaySeconds,
            int ownManDownCount, int opponentManDownCount) {
        if (shootingAtEmptyNet) return "empty_net";
        if (overtime) return "3v3";
        if (coincidental) return "4v4";
        if (ownPowerPlaySeconds > 0 && opponentManDownCount >= 2) return "5v3";
        if (opponentPowerPlaySeconds > 0 && ownManDownCount >= 2) return "3v5";
        if (ownPulled || ownPowerPlaySeconds > 0) return "5v4";
        if (opponentPowerPlaySeconds > 0) return "4v5";
        return "5v5";
    }

    private static List<Long> ppPlayers(LineAssignment assignment, Set<Long> unavailable, int defensePairIndex, int forwardLineIndex) {
        return java.util.stream.Stream.concat(assignment.forwardLines().get(forwardLineIndex).stream(), assignment.defensePairs().get(defensePairIndex).stream())
            .filter(id -> !unavailable.contains(id)).sorted().toList();
    }

    private List<Long> pkPlayers(TeamShiftState team) { return pkPlayers(team, team.pkUnitIndex); }

    private List<Long> pkPlayers(TeamShiftState team, int unitIndex) {
        List<Long> forwards = team.assignment.forwardLines().stream().flatMap(Collection::stream)
            .filter(id -> !team.unavailable.contains(id))
            .sorted(Comparator.comparingDouble((Long id) -> ratings.defensiveRating(id)).reversed().thenComparingLong(Long::longValue)).toList();
        List<Long> defense = team.assignment.defensePairs().stream().flatMap(Collection::stream)
            .filter(id -> !team.unavailable.contains(id))
            .sorted(Comparator.comparingDouble((Long id) -> ratings.defensiveRating(id)).reversed().thenComparingLong(Long::longValue)).toList();
        int base = unitIndex * 2;
        List<Long> unit = new ArrayList<>(4);
        unit.addAll(forwards.subList(Math.min(base, forwards.size()), Math.min(base + 2, forwards.size())));
        unit.addAll(defense.subList(Math.min(base, defense.size()), Math.min(base + 2, defense.size())));
        return unit;
    }

    private static void trimSkaters(List<Long> players, int count, LineAssignment assignment) {
        while (players.size() > count) {
            boolean removeDefense = players.size() == 5 && count <= 3 || players.size() == 4 && count == 3;
            int removeAt = -1;
            for (int i = players.size() - 1; i >= 0; i--) {
                long player = players.get(i);
                boolean defense = assignment.defensePairs().stream().anyMatch(pair -> pair.contains(player));
                if (defense == removeDefense) { removeAt = i; break; }
            }
            if (removeAt < 0) removeAt = players.size() - 1;
            players.remove(removeAt);
        }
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
    private static double averageRating(List<Long> players, java.util.function.ToDoubleFunction<Long> rating) {
        return players.stream().mapToDouble(rating).average().orElse(70.0);
    }
    private static long weightedPlayer(List<Long> players, java.util.random.RandomGenerator random,
            java.util.function.ToDoubleFunction<Long> weightFunction) {
        List<Long> ordered = players.stream().sorted().toList();
        double total = 0;
        double[] weights = new double[ordered.size()];
        for (int i = 0; i < ordered.size(); i++) {
            weights[i] = Math.max(0, weightFunction.applyAsDouble(ordered.get(i)));
            total += weights[i];
        }
        if (!(total > 0) || !Double.isFinite(total)) return ordered.get(random.nextInt(ordered.size()));
        double roll = random.nextDouble() * total;
        for (int i = 0; i < ordered.size(); i++) {
            roll -= weights[i];
            if (roll < 0) return ordered.get(i);
        }
        return ordered.get(ordered.size() - 1);
    }
    private void recordFight(List<Long> homePlayers, List<Long> awayPlayers, Map<Long, int[]> stats,
            int[] fights, java.util.random.RandomGenerator random) {
        if (homePlayers.isEmpty() || awayPlayers.isEmpty()) return;
        long homeFighter = fightCandidate(homePlayers, random);
        long awayFighter = fightCandidate(awayPlayers, random);
        for (long fighter : List.of(homeFighter, awayFighter)) {
            stats.get(fighter)[16] += 5;
            stats.get(fighter)[17]++;
        }
        fights[0]++;
    }
    private long fightCandidate(List<Long> players, java.util.random.RandomGenerator random) {
        double physical = averageRating(players, ratings::physicalRating);
        double discipline = averageRating(players, ratings::disciplineRating);
        return weightedPlayer(players, random, id -> Math.exp(
            params.gamePlay().penaltyPhysicalCoefficient() * (ratings.physicalRating(id)-physical)/10.0
            + params.gamePlay().penaltyDisciplineCoefficient() * (ratings.disciplineRating(id)-discipline)/10.0));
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

    static Strength goalStrength(boolean powerPlay, boolean shortHanded, boolean emptyNet) {
        if (powerPlay) return Strength.POWER_PLAY;
        if (shortHanded) return Strength.SHORT_HANDED;
        return emptyNet ? Strength.EMPTY_NET : Strength.EVEN_STRENGTH;
    }
    private void refreshDeployments(GameInput input, TeamShiftState own, TeamShiftState opponent, int[] ownScore,
            int secondsRemaining, boolean refreshForwards, boolean refreshDefense, boolean stoppage) {
        if (!refreshForwards && !refreshDefense) return;
        boolean initial = own.decision == null;
        if (initial) { refreshForwards = true; refreshDefense = true; }
        boolean expiredForward = own.onIce.stream().anyMatch(id -> own.isForward(id)
            && own.shiftClocks.get(id) != null && own.shiftClocks.get(id).secondsRemaining() == 0);
        boolean expiredDefense = own.onIce.stream().anyMatch(id -> !own.isForward(id)
            && own.shiftClocks.get(id) != null && own.shiftClocks.get(id).secondsRemaining() == 0);
        if (own.penaltyKillActive && (expiredForward || expiredDefense)) own.pkUnitIndex = 1 - own.pkUnitIndex;
        if (own.powerPlayActive && (expiredForward || expiredDefense)) {
            int ppLineCount = Math.min(2, own.assignment.forwardLines().size());
            int nextUnit = weightedAvailableIndex(own.assignment.forwardLines().subList(0, ppLineCount),
                new double[]{0.12404, 0.06343}, own.ppForwardRotationCredits, own.unavailable,
                own.powerPlayForwardLineIndex);
            own.powerPlayForwardLineIndex = nextUnit;
            own.powerPlayDefensePairIndex = Math.min(nextUnit, own.assignment.defensePairs().size() - 1);
        }
        int ownDiff = ownScore[0] - ownScore[1];
        var selected = new ScoreDrivenLineDeployment(params.gamePlay().matchupStrength()).deploy(new DeploymentContext(own.view, opponent.view,
            own.assignment, opponent.decision == null ? 0 : opponent.decision.forwardLineIndex(),
            opponent.decision == null ? 0 : opponent.decision.defensePairIndex(), ownDiff,
            Math.max(0, secondsRemaining), 5, 5, own.unavailable, own.home && stoppage));
        int fIndex = refreshForwards ? (initial ? selected.forwardLineIndex()
            : stoppage && !expiredForward && own.assignment.forwardLines().get(own.decision.forwardLineIndex()).stream().noneMatch(own.unavailable::contains)
                ? own.decision.forwardLineIndex()
                : weightedAvailableIndex(own.assignment.forwardLines(), new double[]{0.10726, 0.09075, 0.07743, 0.05886},
                    own.forwardRotationCredits, own.unavailable, own.decision.forwardLineIndex()))
            : own.decision.forwardLineIndex();
        int dIndex = refreshDefense ? (initial ? selected.defensePairIndex()
            : stoppage && !expiredDefense && own.assignment.defensePairs().get(own.decision.defensePairIndex()).stream().noneMatch(own.unavailable::contains)
                ? own.decision.defensePairIndex()
                : weightedAvailableIndex(own.assignment.defensePairs(), new double[]{0.19786, 0.16827, 0.13178},
                    own.defenseRotationCredits, own.unavailable, own.decision.defensePairIndex()))
            : own.decision.defensePairIndex();
        own.decision = new DeploymentDecision(fIndex, dIndex,
            own.assignment.forwardLines().get(fIndex).stream().filter(id -> !own.unavailable.contains(id)).toList(),
            own.assignment.defensePairs().get(dIndex).stream().filter(id -> !own.unavailable.contains(id)).toList());
        if (own.powerPlayActive) updateOnIce(own,
            ppPlayers(own.assignment, own.unavailable, own.powerPlayDefensePairIndex, own.powerPlayForwardLineIndex),
            "PP" + (own.powerPlayForwardLineIndex + 1));
        else if (own.penaltyKillActive) updateOnIce(own, pkPlayers(own), "PK" + (own.pkUnitIndex + 1));
        else updateOnIce(own, own.players(), "EV");
        own.renewExpiredClocksForStayers(this::shiftClockSeconds);
    }

    private int shiftClockSeconds(String group, String shiftKind) {
        if (shiftKind != null && shiftKind.startsWith("PK")) return 48;
        double durationScale = group.equals("F") ? 1.05 : 1.08;
        if ("PP1".equals(shiftKind)) durationScale *= 1.15;
        else if ("PP2".equals(shiftKind)) durationScale *= 0.85;
        return (int) Math.round(shiftSeconds(group) * durationScale);
    }

    private void updateOnIce(TeamShiftState own, Collection<Long> players, String shiftKind) {
        Set<Long> previousPlayers = new TreeSet<>(own.onIce);
        Set<Long> newPlayers = new TreeSet<>(players);
        for (long id : previousPlayers) if (!newPlayers.contains(id)) own.finishShift(id);
        for (long id : newPlayers) if (!previousPlayers.contains(id)) {
            int duration = shiftClockSeconds(own.isForward(id) ? "F" : "D", shiftKind);
            own.shiftClocks.put(id, new ShiftClock(duration)); own.shiftInitialSeconds.put(id, duration);
            own.shiftKinds.put(id, shiftKind);
            own.stats.get(id)[5]++;
        }
        own.onIce = newPlayers;
    }

    private int shiftSeconds(String group) {
        double authored = group.equals("F") ? 49 : 53;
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
    private static int weightedAvailableIndex(List<List<Long>> units, double[] weights, double[] credits,
            Set<Long> unavailable, int current) {
        double total = 0;
        int selected = -1;
        for (int index = 0; index < units.size(); index++) {
            if ((units.size() > 1 && index == current) || units.get(index).stream().anyMatch(unavailable::contains)) continue;
            credits[index] += weights[index]; total += weights[index];
            if (selected < 0 || credits[index] > credits[selected]) selected = index;
        }
        if (selected < 0) return current;
        credits[selected] -= total;
        return selected;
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
        int powerPlayForwardLineIndex;
        final double[] forwardRotationCredits = new double[4];
        final double[] defenseRotationCredits = new double[3];
        final double[] ppForwardRotationCredits = new double[2];
        boolean goaliePulled;
        boolean powerPlayActive;
        boolean penaltyKillActive;
        int pkUnitIndex;
        final Set<Long> unavailable = new HashSet<>();
        final Map<Long,int[]> stats = new TreeMap<>();
        final Map<Long,SkaterExtra> extra;
        int faceoffsWon, faceoffsLost, ppShots, pkShotsAgainst;
        double expectedGoalsFor, expectedGoalsAgainst;
        DeploymentDecision decision;
        final Map<Long, ShiftClock> shiftClocks = new TreeMap<>();
        final Map<Long, Integer> shiftInitialSeconds = new TreeMap<>();
        final Map<Long, String> shiftKinds = new TreeMap<>();
        final Map<String, long[]> shiftLengthTotals;
        Set<Long> onIce = new TreeSet<>();
        TeamShiftState(com.hockeysim.engine.seam.TeamView view, LineAssignment assignment, long goalieId, boolean home,
                Map<Long,int[]> allStats, Map<Long,SkaterExtra> extra, double paceMultiplier, Map<String,long[]> shiftLengthTotals) {
            this.view = view; this.assignment = assignment; this.goalieId = goalieId; this.home = home;
            this.paceMultiplier = paceMultiplier;
            this.extra = extra;
            this.shiftLengthTotals = shiftLengthTotals;
            skaters(assignment).forEach(id -> stats.put(id, allStats.get(id)));
        }
        int secondsToBoundary() { return onIce.stream().map(shiftClocks::get).filter(Objects::nonNull)
            .mapToInt(ShiftClock::secondsRemaining).min().orElse(45); }
        boolean[] advance(int seconds) {
            boolean forwards = false, defense = false;
            for (long id : onIce) {
                ShiftClock clock = shiftClocks.get(id);
                if (clock != null && clock.advance(seconds)) {
                    if (assignment.forwardLines().stream().anyMatch(line -> line.contains(id))) forwards = true;
                    else defense = true;
                }
            }
            return new boolean[]{forwards, defense};
        }
        List<Long> players() {
            return java.util.stream.Stream.concat(decision.forwards().stream(), decision.defensemen().stream()).sorted().toList();
        }
        boolean isForward(long id) { return assignment.forwardLines().stream().anyMatch(line -> line.contains(id)); }
        boolean hasExpiredForwardClock() { return onIce.stream().anyMatch(id -> isForward(id)
            && shiftClocks.get(id) != null && shiftClocks.get(id).secondsRemaining() == 0); }
        boolean hasExpiredDefenseClock() { return onIce.stream().anyMatch(id -> !isForward(id)
            && shiftClocks.get(id) != null && shiftClocks.get(id).secondsRemaining() == 0); }
        void renewExpiredClocksForStayers(java.util.function.BiFunction<String, String, Integer> durationForGroupAndKind) {
            for (long id : onIce) {
                ShiftClock clock = shiftClocks.get(id);
                if (clock != null && clock.secondsRemaining() == 0) {
                    int duration = durationForGroupAndKind.apply(isForward(id) ? "F" : "D", shiftKinds.get(id));
                    shiftClocks.put(id, new ShiftClock(duration));
                    shiftInitialSeconds.compute(id, (ignored, initial) -> (initial == null ? 0 : initial) + duration);
                }
            }
        }
        String clockState() { return "onIce=" + onIce + ", clocks=" + shiftClocks.entrySet().stream()
            .map(entry -> entry.getKey() + ":" + entry.getValue().secondsRemaining()).toList()
            + ", decision=" + decision + ", PPforward=" + powerPlayForwardLineIndex + ", PPdefense=" + powerPlayDefensePairIndex; }
        void finishShift(long id) {
            ShiftClock clock = shiftClocks.remove(id);
            if (clock == null) return;
            String kind = shiftKinds.remove(id);
            int seconds = shiftInitialSeconds.remove(id) - clock.secondsRemaining();
            long[] totals = shiftLengthTotals.computeIfAbsent(kind, ignored -> new long[2]);
            totals[0]++; totals[1] += seconds;
        }
        void finishShifts() { for (long id : new ArrayList<>(shiftClocks.keySet())) finishShift(id); }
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
        int actualGoalsFor = (int) events.stream().filter(e -> e.scoringTeamId() == teamId).count();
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
