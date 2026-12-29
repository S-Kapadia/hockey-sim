package com.hockeysim.cli;

import com.hockeysim.engine.League;
import com.hockeysim.engine.calendar.AdvanceTarget;
import com.hockeysim.engine.ops.RegularSeasonRunner;
import com.hockeysim.engine.ops.DailyRosterOperations;
import com.hockeysim.engine.ops.SeasonStatsService;
import com.hockeysim.engine.ops.PlayoffSeriesService;
import com.hockeysim.engine.ops.RegularSeasonDayAdvanceHandler;
import com.hockeysim.engine.ops.SeasonScheduleGenerator;
import com.hockeysim.engine.ops.SeasonTeam;
import com.hockeysim.engine.ops.RosterRatingProvider;
import com.hockeysim.engine.ops.RosterTeamController;
import com.hockeysim.engine.seam.TeamController;
import com.hockeysim.engine.seam.TeamView;
import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.sim.DefaultGameEngine;
import com.hockeysim.engine.storage.*;
import java.nio.file.Path;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

/** Runs the generated 84-game regular-season schedule already stored in a league save. */
final class SimulateSeasonCommand {
    private record Leader(long id, int goals, int assists, long toi, long ppToi) {
        int points() { return goals + assists; }
        double pointsPer60() { return toi == 0 ? 0 : points() * 3600.0 / toi; }
    }
    private SimulateSeasonCommand() {}
    static void run(Path save, Path paramsDir) { run(save, paramsDir, false, false); }
    static void run(Path save, Path paramsDir, boolean reportOnly) { run(save, paramsDir, reportOnly, false); }
    static void run(Path save, Path paramsDir, boolean reportOnly, boolean forceSequential) {
        run(save, paramsDir, reportOnly, forceSequential, null);
    }
    static void run(Path save, Path paramsDir, boolean reportOnly, boolean forceSequential, LocalDate untilDate) {
        long cliStarted = System.nanoTime();
        Params params = ParamsLoader.load(paramsDir);
        try (var connection = Database.open(save)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            LeagueRecord league = new SqliteLeagueRepository(connection).find()
                .orElseThrow(() -> new IllegalArgumentException("save has no league record"));
            TeamRepository teams = new SqliteTeamRepository(connection);
            ScheduleRepository schedules = new SqliteScheduleRepository(connection);
            List<SeasonTeam> alignedTeams = teams.findAllScheduleData().stream().map(team ->
                new SeasonTeam(team.teamId(), team.conference(), team.division())).toList();
            long scheduleStarted = System.nanoTime();
            schedules.saveSeasonIfAbsent(league.startSeason(), new SeasonScheduleGenerator().generate(alignedTeams,
                league.startSeason(), params.seasonSchedule(), new RngStreams(league.seed())));
            double schedulePrepareSeconds = (System.nanoTime() - scheduleStarted) / 1_000_000_000.0;
            CalibrationRosterRepository rosters = new SqliteCalibrationRosterRepository(connection);
            List<CalibrationRosterPlayer> allPlayerRatings = rosters.findAllPlayerRatings();
            List<CalibrationRosterPlayer> allPlayers = allPlayerRatings.stream()
                .filter(player -> player.teamId() != 0).toList();
            Map<Long, com.hockeysim.engine.seam.TeamController> controllers = new TreeMap<>();
            var engine = new DefaultGameEngine(params, new RngStreams(league.seed()), message -> {},
                new RosterRatingProvider(allPlayerRatings, params.gamePlay()), sample -> {});
            List<com.hockeysim.engine.sim.GameResult> results = new ArrayList<>();
            GameResultWriter resultWriter = new GameResultWriter(connection);
            GameRepository gameRepository = new SqliteGameRepository(connection);
            DailyRosterOperations dailyRosterOperations = new DailyRosterOperations(connection, league.startSeason(),
                teams.findAllIds(), allPlayerRatings);
            long[] dailyOperationNanos = {0L, 0L};
            SqlitePlayoffRepository playoffRepository = new SqlitePlayoffRepository(connection);
            PlayoffSeriesService playoffs = new PlayoffSeriesService(teams, schedules, gameRepository, playoffRepository);
            double[] advanceSeconds = {0};
            try (var runner = new RegularSeasonRunner(schedules, engine, controllers::get,
                    resultWriter, event -> {},
                    Math.max(1, Runtime.getRuntime().availableProcessors()), forceSequential,
                    gameRepository, params.seasonSchedule())) {
                runner.setDateOperations(date -> {
                    long started = System.nanoTime();
                    controllers.putAll(dailyRosterOperations.beforeGames(date));
                    dailyOperationNanos[0] += System.nanoTime() - started;
                }, (date, batch) -> {
                    results.addAll(batch);
                    if (!batch.isEmpty()) {
                        long started = System.nanoTime();
                        dailyRosterOperations.afterGames(date, batch);
                        dailyOperationNanos[0] += System.nanoTime() - started;
                    }
                });
                League activeLeague = League.open(connection, params.version(), new RegularSeasonDayAdvanceHandler(runner, date -> {
                    LocalDate regularEnd = com.hockeysim.engine.ops.SeasonScheduleGenerator
                        .seasonStart(league.startSeason(), params.seasonSchedule())
                        .plusDays(params.seasonSchedule().regularSeasonEndOffsetDays());
                    LocalDate playoffStart = regularEnd.plusDays(params.seasonSchedule().playoffStartDaysAfterEnd());
                    long playoffStarted = System.nanoTime();
                    playoffs.advanceBeforeDay(league.startSeason(), date, playoffStart);
                    dailyOperationNanos[1] += System.nanoTime() - playoffStarted;
                }));
                LocalDate seasonEnd = com.hockeysim.engine.ops.SeasonScheduleGenerator
                    .seasonStart(league.startSeason(), params.seasonSchedule())
                    .plusDays(params.seasonSchedule().regularSeasonEndOffsetDays());
                LocalDate playoffEnd = seasonEnd.plusDays(params.seasonSchedule().playoffStartDaysAfterEnd() + 120L);
                LocalDate target = untilDate == null ? playoffEnd : untilDate;
                if (target.isAfter(playoffEnd)) throw new IllegalArgumentException("until-date is after playoff window");
                long advanceStarted = System.nanoTime();
                activeLeague.advance(new AdvanceTarget.UntilDate(target));
                List<PlayoffSeriesRecord> completedSeries = playoffRepository.findSeason(league.startSeason());
                if (untilDate == null && completedSeries.size() == 15
                        && completedSeries.stream().allMatch(PlayoffSeriesRecord::complete)) {
                    dailyRosterOperations.finishSeason(target);
                }
                advanceSeconds[0] = (System.nanoTime() - advanceStarted) / 1_000_000_000.0;
                double otherAdvance = Math.max(0, advanceSeconds[0] - runner.regularSimulationSeconds()
                    - runner.playoffSimulationSeconds() - runner.persistenceSeconds()
                    - dailyOperationNanos[0] / 1_000_000_000.0 - dailyOperationNanos[1] / 1_000_000_000.0);
                System.out.printf(Locale.ROOT, "E3 timing mode=%s cores=%d schedule=%.3fs game_sim=%.3fs persistence=%.3fs roster_ops=%.3fs playoffs=%.3fs standings=0.000s other=%.3fs league_advance_total=%.3fs%n",
                    runner.parallelEnabled() ? "parallel" : "sequential", runner.parallelism(), schedulePrepareSeconds,
                    runner.regularSimulationSeconds() + runner.playoffSimulationSeconds(), runner.persistenceSeconds(),
                    dailyOperationNanos[0] / 1_000_000_000.0, dailyOperationNanos[1] / 1_000_000_000.0,
                    otherAdvance, advanceSeconds[0]);
                System.out.print(dailyRosterOperations.timingSummary());
            }
            int persistedGames = gameRepository.findSeason(league.startSeason()).size();
            if (untilDate == null && persistedGames != 1_344) {
                throw new IllegalStateException("save contains " + persistedGames
                    + " regular-season games; expected 1,344 after League.advance");
            }
            long reportStarted = System.nanoTime();
            PrintStream reportOutput = System.out;
            ByteArrayOutputStream reportBuffer = new ByteArrayOutputStream();
            try (PrintStream buffered = new PrintStream(reportBuffer, false, StandardCharsets.UTF_8)) {
                System.setOut(buffered);
                try {
                    if (!results.isEmpty()) printReport(results, schedules.findSeason(league.startSeason()), params,
                        teams.findAllIds(), allPlayers, controllers, reportOnly,
                        gameRepository, new SqliteGameRepository(connection).aggregateSeasonReport(league.startSeason()),
                        league.startSeason());
                    printRosterOperationsReport(league.startSeason(), teams.findAllIds(), gameRepository,
                        new SqliteInjuredReserveRepository(connection), new SqliteFreeAgentRepository(connection),
                        new SqliteRosterSlotRepository(connection), dailyRosterOperations);
                } finally {
                    System.setOut(reportOutput);
                    buffered.flush();
                    reportOutput.print(reportBuffer.toString(StandardCharsets.UTF_8));
                    reportOutput.flush();
                }
            }
            double reportSeconds = (System.nanoTime() - reportStarted) / 1_000_000_000.0;
            long reconciliationStarted = System.nanoTime();
            var seasonStats = new SeasonStatsService(new SqliteSeasonStatsRepository(connection)).reconcile(league.startSeason());
            double reconciliationSeconds = (System.nanoTime() - reconciliationStarted) / 1_000_000_000.0;
            System.out.printf("Season stats games=%d goals=%d team_reconciled=%s player_reconciled=%s goalie_decisions_reconciled=%s%n",
                seasonStats.totals().games(), seasonStats.totals().gameGoals(), seasonStats.teamGoalsReconcile(),
                seasonStats.skaterGoalsReconcile(), seasonStats.goalieDecisionsReconcile());
            System.out.printf(Locale.ROOT, "E3 timing stats_reconciliation=%.3fs%n", reconciliationSeconds);
            System.out.printf(Locale.ROOT, "E3 timing report_build_and_output=%.3fs cli_params_and_open=%.3fs%n",
                reportSeconds, (System.nanoTime() - cliStarted) / 1_000_000_000.0 - schedulePrepareSeconds
                    - advanceSeconds[0] - reportSeconds - reconciliationSeconds);
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("season simulation failed", e);
        }
    }

    private static void printRosterOperationsReport(int season, List<Long> teamIds, GameRepository games,
            InjuredReserveRepository injuredReserve, FreeAgentRepository freeAgents, RosterSlotRepository roster,
            DailyRosterOperations dailyRosterOperations) {
        Map<Long, Long> injuryCounts = new TreeMap<>();
        games.findInjuries(season).forEach(injury -> injuryCounts.merge(injury.teamId(), 1L, Long::sum));
        Map<Long, Long> irCounts = new TreeMap<>();
        injuredReserve.findAll().forEach(ir -> irCounts.merge(ir.teamId(), 1L, Long::sum));
        Map<Long, Long> irPlacementCounts = new TreeMap<>();
        games.findInjuries(season).stream().filter(injury -> injury.durationDays() >= 7)
            .forEach(injury -> irPlacementCounts.merge(injury.teamId(), 1L, Long::sum));
        Map<Long, Integer> emergencyCounts = freeAgents.countEmergencySigningsByTeam(season);
        Map<Long, Integer> peakRosterSizes = freeAgents.peakRosterSizesByTeam(season);
        System.out.printf("Injuries %d; IR placements %d; active IR %d; emergency signings %d%n",
            injuryCounts.values().stream().mapToLong(Long::longValue).sum(),
            irPlacementCounts.values().stream().mapToLong(Long::longValue).sum(),
            irCounts.values().stream().mapToLong(Long::longValue).sum(),
            emergencyCounts.values().stream().mapToInt(Integer::intValue).sum());
        for (long teamId : teamIds.stream().sorted().toList()) {
            System.out.printf("Roster operations team %d: injuries=%d IR_placements=%d active_IR=%d emergency_signings=%d peak_roster=%d%n", teamId,
                injuryCounts.getOrDefault(teamId, 0L), irPlacementCounts.getOrDefault(teamId, 0L),
                irCounts.getOrDefault(teamId, 0L),
                emergencyCounts.getOrDefault(teamId, 0), peakRosterSizes.getOrDefault(teamId, 0));
        }
        Map<Long, Long> activeCounts = new TreeMap<>();
        roster.findAll().stream().filter(slot -> slot.status() == com.hockeysim.engine.model.RosterStatus.ACTIVE)
            .forEach(slot -> activeCounts.merge(slot.teamId(), 1L, Long::sum));
        System.out.println("End-of-season active roster sizes: " + teamIds.stream().sorted()
            .map(teamId -> teamId + "=" + activeCounts.getOrDefault(teamId, 0L)).toList());
        System.out.println("End-of-season active emergency signings=" + freeAgents.findActiveEmergencySignings(season).size()
            + ", active IR=" + injuredReserve.findAll().size());
        System.out.println("Active jersey conflicts: " + roster.findActiveJerseyConflicts());
        var thinDepth = dailyRosterOperations.minimumHealthyDepthByTeam().stream()
            .filter(depth -> depth.healthyForwards() < 13 || depth.healthyDefense() < 7).toList();
        System.out.println("Teams below 13 healthy forwards or 7 D at some point: " + thinDepth);
        System.out.println("Short lineup warnings (do not fail health): " + games.findShortLineups(season));
    }

    private static void printReport(List<com.hockeysim.engine.sim.GameResult> games,
            List<ScheduleGameRecord> schedule, Params params, List<Long> teamIds,
            List<CalibrationRosterPlayer> players, Map<Long, TeamController> controllers, boolean reportOnly,
            GameRepository gameRepository, SeasonReportTotals totals, int season) {
        printFiveOnFiveUnitRates(games, schedule);
        int goals = Math.toIntExact(totals.goals());
        int shots = Math.toIntExact(totals.shots());
        int ppOps = Math.toIntExact(totals.powerPlayOpportunities());
        int ppGoals = Math.toIntExact(totals.powerPlayGoals());
        int ot = Math.toIntExact(totals.overtimeGames());
        int so = Math.toIntExact(totals.shootoutGames());
        int en = Math.toIntExact(totals.emptyNetGoals());
        long eventPpGoals = games.stream().flatMap(game -> game.goals().stream())
            .filter(goal -> goal.strength() == com.hockeysim.engine.sim.Strength.POWER_PLAY).count();
        long eventShGoals = games.stream().flatMap(game -> game.goals().stream())
            .filter(goal -> goal.strength() == com.hockeysim.engine.sim.Strength.SHORT_HANDED).count();
        long eventEvenGoals = games.stream().flatMap(game -> game.goals().stream())
            .filter(goal -> goal.strength() == com.hockeysim.engine.sim.Strength.EVEN_STRENGTH).count();
        long eventEmptyNetGoals = games.stream().flatMap(game -> game.goals().stream())
            .filter(goal -> goal.strength() == com.hockeysim.engine.sim.Strength.EMPTY_NET).count();
        long teamPpGoals = games.stream().flatMap(game -> game.teamStats().stream())
            .mapToLong(com.hockeysim.engine.sim.TeamGameStats::powerPlayGoals).sum();
        long playerPpGoals = games.stream().flatMap(game -> game.skaterStats().stream())
            .mapToLong(stat -> stat.components().powerPlayGoals()).sum();
        long playerPpAssists = games.stream().flatMap(game -> game.skaterStats().stream())
            .mapToLong(stat -> stat.components().powerPlayAssists()).sum();
        long playerShGoals = games.stream().flatMap(game -> game.skaterStats().stream())
            .mapToLong(stat -> stat.components().shortHandedGoals()).sum();
        long playerShAssists = games.stream().flatMap(game -> game.skaterStats().stream())
            .mapToLong(stat -> stat.components().shortHandedAssists()).sum();
        long eventGoalTotal = games.stream().mapToLong(game -> game.goals().size()).sum();
        long teamGoalTotal = games.stream().flatMap(game -> game.teamStats().stream())
            .mapToLong(com.hockeysim.engine.sim.TeamGameStats::goalsFor).sum();
        long finalScoreGoalTotal = games.stream().mapToLong(game -> game.homeGoals() + game.awayGoals()).sum();
        long shootoutDecisions = games.stream().filter(com.hockeysim.engine.sim.GameResult::wentToShootout).count();
        System.out.printf("Strength goals PP event/team/player=%d/%d/%d; EV=%d; SH event/player=%d/%d; empty-net=%d%n",
            eventPpGoals, teamPpGoals, playerPpGoals, eventEvenGoals, eventShGoals, playerShGoals, eventEmptyNetGoals);
        System.out.printf("All goal lines: event goals=%d; team-stat goals=%d; final-score goals minus SO decisions=%d%n",
            eventGoalTotal, teamGoalTotal, finalScoreGoalTotal - shootoutDecisions);
        System.out.printf("Special-teams assists PP=%d SH=%d%n", playerPpAssists, playerShAssists);
        long plusMinusSum = games.stream().flatMap(game -> game.skaterStats().stream())
            .mapToLong(com.hockeysim.engine.sim.SkaterGameStats::plusMinus).sum();
        Map<Long, Long> plusMinusByPlayer = new TreeMap<>();
        games.stream().flatMap(game -> game.skaterStats().stream()).forEach(stat ->
            plusMinusByPlayer.merge(stat.playerId(), (long) stat.plusMinus(), Long::sum));
        Map<Long, CalibrationRosterPlayer> playerById = new HashMap<>();
        players.forEach(player -> playerById.put(player.playerId(), player));
        System.out.println("Plus/minus sum=" + plusMinusSum + "; leaders=" + plusMinusByPlayer.entrySet().stream()
            .sorted(Map.Entry.<Long, Long>comparingByValue().reversed().thenComparing(Map.Entry::getKey))
            .limit(10).map(entry -> {
                CalibrationRosterPlayer player = playerById.get(entry.getKey());
                String name = player == null ? Long.toString(entry.getKey()) : player.firstName() + " " + player.lastName();
                return name + " (" + entry.getKey() + ")=" + entry.getValue();
            }).toList());
        long shootoutMismatches = games.stream().filter(game -> game.homeGoals() + game.awayGoals()
            != game.goals().size() + (game.wentToShootout() ? 1 : 0)).count();
        long tiedShootoutTallies = games.stream().filter(game -> game.wentToShootout()
            && game.summary().shootoutHomeGoals() == game.summary().shootoutAwayGoals()).count();
        System.out.printf("Shootout reconciliation: games=%d final-score mismatches=%d tied tallies=%d%n",
            games.stream().filter(com.hockeysim.engine.sim.GameResult::wentToShootout).count(),
            shootoutMismatches, tiedShootoutTallies);
        Map<Long, Integer> ovrByPlayer = new HashMap<>(); players.forEach(player -> ovrByPlayer.put(player.playerId(), player.ovr()));
        long lowOvrSkaterGames = games.stream().flatMap(game -> game.skaterStats().stream())
            .filter(stat -> stat.totalToiSeconds() > 0 && ovrByPlayer.getOrDefault(stat.playerId(), 100) < 45).count();
        System.out.println("Skater-games played by OVR < 45: " + lowOvrSkaterGames);
        LocalDate regularEnd = SeasonScheduleGenerator.seasonStart(season, params.seasonSchedule())
            .plusDays(params.seasonSchedule().regularSeasonEndOffsetDays());
        printProductionTargets(games.stream().filter(game -> !game.date().isAfter(regularEnd)).toList(), players, params);
        int rebounds = Math.toIntExact(totals.rebounds());
        System.out.printf(Locale.ROOT, "Rebound events %d (%.3f per game)%n", rebounds, (double) rebounds / games.size());
        int goalieShots = Math.toIntExact(totals.goalieShots());
        int goalieSaves = Math.toIntExact(totals.goalieSaves());
        double pp = ppOps == 0 ? 0 : (double) ppGoals / ppOps;
        double pk = ppOps == 0 ? 0 : 1 - pp;
        metric(params, "goals/game (both teams, shootout winners excluded)", (double) goals / games.size(), "goals_per_game_both_teams_regulation_ot");
        metric(params, "shots/game (both teams)", (double) shots / games.size(), "shots_on_goal_per_game_both_teams");
        metric(params, "shooting %", (double) goals / shots, "shooting_percentage");
        metric(params, "save %", goalieShots == 0 ? 0 : (double) goalieSaves / goalieShots, "save_percentage");
        metric(params, "PP %", pp, "pp_conversion_rate"); metric(params, "PK %", pk, "pk_rate");
        metric(params, "PP opportunities/team/game", (double) ppOps / (2 * games.size()), "pp_opportunities_per_team_per_game");
        metric(params, "OT rate", (double) ot / games.size(), "ot_rate");
        metric(params, "shootout rate", (double) so / games.size(), "shootout_rate");
        long sectionStarted = System.nanoTime();
        printRegulationScoreDistribution(games);
        printReportSectionTime("regulation_distribution", sectionStarted);
        metric(params, "empty-net goals/game", (double) en / games.size(), "empty_net_goals_per_game/all");
        Map<Long, String> positions = new HashMap<>(); players.forEach(p -> positions.put(p.playerId(), p.position()));
        Set<Long> topPair = new HashSet<>();
        for (long teamId : teamIds) topPair.addAll(controllers.get(teamId).chooseLines(new TeamView(teamId)).defensePairs().get(0));
        sectionStarted = System.nanoTime();
        printIceTime(games, positions, topPair, params, players);
        printReportSectionTime("ice_time", sectionStarted);
        sectionStarted = System.nanoTime();
        printEvenStrengthRankShares(games, positions);
        printFiveOnFiveUnitShotRates(games);
        printFiveOnFiveForwardMatchups(games);
        printReportSectionTime("ev_rank_shares", sectionStarted);
        sectionStarted = System.nanoTime();
        printDangerShares(games, params);
        printReportSectionTime("danger_shares", sectionStarted);
        long otEvGoals = games.stream().flatMap(g -> g.goals().stream()).filter(com.hockeysim.engine.sim.GoalEvent::overtime)
            .filter(g -> g.strength() == com.hockeysim.engine.sim.Strength.EVEN_STRENGTH).count();
        long otDecisions = games.stream().filter(g -> g.goals().stream().anyMatch(com.hockeysim.engine.sim.GoalEvent::overtime)).count();
        int otSeconds = games.stream().mapToInt(g -> g.summary().overtimeSeconds()).sum();
        System.out.printf(Locale.ROOT, "3v3 OT goals/5 min %.4f (D2c %.5f); per-OT scoring rate %.4f (D2c %.5f)%n",
            otSeconds == 0 ? 0 : otEvGoals * 300.0 / otSeconds,
            target(params, "three_v_three_overtime/goals_per_5_minutes"),
            ot == 0 ? 0 : (double) otDecisions / ot,
            target(params, "three_v_three_overtime/scoring_rate_per_overtime"));
        System.out.println("Season result SHA-256: " + ((SqliteGameRepository) gameRepository).seasonResultDigest(season));
        long standingsStarted = System.nanoTime();
        Map<Long, long[]> standings = new TreeMap<>();
        teamIds.forEach(id -> standings.put(id, new long[3]));
        for (var game : games) {
            long[] home = standings.get(game.homeTeamId()), away = standings.get(game.awayTeamId());
            if (game.homeGoals() > game.awayGoals()) { home[0] += 2; home[1]++; away[2]++; }
            else { away[0] += 2; away[1]++; if (game.wentToOvertime()) home[0]++; else home[2]++; }
        }
        var sorted = standings.entrySet().stream().sorted(Comparator.<Map.Entry<Long,long[]>>comparingLong(e -> e.getValue()[0]).reversed().thenComparingLong(Map.Entry::getKey)).toList();
        System.out.printf("Standings points range %d-%d%n", sorted.get(sorted.size()-1).getValue()[0], sorted.get(0).getValue()[0]);
        System.out.println("Standings (teamId points W L): " + sorted.stream().map(e -> e.getKey()+" "+e.getValue()[0]+" "+e.getValue()[1]+"/"+e.getValue()[2]).toList());
        System.out.printf(Locale.ROOT, "E3 timing standings=%.3fs%n", (System.nanoTime() - standingsStarted) / 1_000_000_000.0);
        sectionStarted = System.nanoTime();
        printLeaders(games, players, params);
        printReportSectionTime("leaders", sectionStarted);
        System.out.println("Top 32 goalie starts (player, team, starts, back-to-back starts, SV%):");
        for (var goalie : gameRepository.findTopGoalieSeasonLeaders(season, 32)) {
            System.out.printf(Locale.ROOT, "%d | %d | %d | %d | %.4f%n", goalie.playerId(), goalie.teamId(),
                goalie.starts(), goalie.backToBackStarts(), goalie.savePercentage());
        }
        List<String> failures = new ArrayList<>();
        checkGate(failures, "goals/game", (double) goals / games.size(), target(params, "goals_per_game_both_teams_regulation_ot"),
            relativeTolerance(target(params, "goals_per_game_both_teams_regulation_ot"), 0.10));
        checkGate(failures, "shots/game", (double) shots / games.size(), target(params, "shots_on_goal_per_game_both_teams"),
            relativeTolerance(target(params, "shots_on_goal_per_game_both_teams"), 0.10));
        checkGate(failures, "save %", goalieShots == 0 ? 0 : (double) goalieSaves / goalieShots,
            target(params, "save_percentage"), relativeTolerance(target(params, "save_percentage"), 0.10));
        checkGate(failures, "PP %", pp, target(params, "pp_conversion_rate"), 0.05);
        checkGate(failures, "OT rate", (double) ot / games.size(), target(params, "ot_rate"), 0.02);
        checkGate(failures, "shootout rate", (double) so / games.size(), target(params, "shootout_rate"), 0.02);
        if (reportOnly) System.out.println("Calibration smoke gate: SKIPPED (report-only)");
        else if (failures.isEmpty()) System.out.println("Calibration smoke gate: PASS");
        else {
            System.out.println("Calibration smoke gate: FAIL " + String.join("; ", failures));
            throw new IllegalStateException("calibration smoke gate failed");
        }
    }

    private static void printFiveOnFiveUnitRates(List<com.hockeysim.engine.sim.GameResult> games,
            List<ScheduleGameRecord> schedule) {
        Set<Long> regularSeasonIds = schedule.stream().filter(game -> game.phase().equals("REGULAR_SEASON"))
            .map(ScheduleGameRecord::id).collect(java.util.stream.Collectors.toSet());
        Map<String, long[]> totals = new TreeMap<>();
        for (var game : games) {
            if (!regularSeasonIds.contains(game.gameId())) continue;
            game.summary().fiveOnFiveUnitStats().forEach((unit, stat) -> {
                long[] values = totals.computeIfAbsent(unit, ignored -> new long[3]);
                values[0] += stat.seconds(); values[1] += stat.shotsFor(); values[2] += stat.shotsAgainst();
            });
        }
        for (String unit : List.of("F1", "F2", "F3", "F4", "D1", "D2", "D3")) {
            long[] values = totals.getOrDefault(unit, new long[3]);
            double sf = values[0] == 0 ? 0 : 3600.0 * values[1] / values[0];
            double sa = values[0] == 0 ? 0 : 3600.0 * values[2] / values[0];
            System.out.printf(Locale.ROOT, "D3_LINE|%s|%d|%d|%d|%.6f|%.6f%n",
                unit, values[0], values[1], values[2], sf, sa);
        }
    }

    private static void printReportSectionTime(String stage, long started) {
        System.out.printf(Locale.ROOT, "E3 timing report_%s=%.3fs%n", stage,
            (System.nanoTime() - started) / 1_000_000_000.0);
    }

    private static void printRegulationScoreDistribution(List<com.hockeysim.engine.sim.GameResult> games) {
        int ties = 0;
        int[] differences = new int[11];
        for (var game : games) {
            int home = 0, away = 0;
            for (var goal : game.goals()) if (goal.period() <= 3) {
                if (goal.scoringTeamId() == game.homeTeamId()) home++;
                else if (goal.scoringTeamId() == game.awayTeamId()) away++;
            }
            int diff = home - away;
            if (diff == 0) ties++;
            differences[Math.max(-5, Math.min(5, diff)) + 5]++;
        }
        System.out.printf(Locale.ROOT, "Regulation tie rate %.5f%n", (double) ties / games.size());
        System.out.println("Regulation goal differential distribution (home-away, tails capped at ±5): "
            + java.util.stream.IntStream.range(-5, 6).mapToObj(diff -> (diff == -5 ? "<=-5" : diff == 5 ? ">=5" : Integer.toString(diff))
                + "=" + String.format(Locale.ROOT, "%.5f", (double) differences[diff + 5] / games.size())).toList());
    }

    static boolean withinTolerance(double actual, double target, double tolerance) {
        return Double.isFinite(actual) && Double.isFinite(target)
            && Math.abs(actual - target) <= tolerance + 1e-12;
    }

    private static double relativeTolerance(double target, double relative) {
        return Math.abs(target) * relative;
    }

    private static void checkGate(List<String> failures, String metric, double actual, double target,
            double tolerance) {
        if (!withinTolerance(actual, target, tolerance)) {
            failures.add(metric + " sim=" + String.format(Locale.ROOT, "%.5f", actual)
                + " target=" + String.format(Locale.ROOT, "%.5f", target)
                + " tolerance=±" + String.format(Locale.ROOT, "%.5f", tolerance));
        }
    }

    private static void printIceTime(List<com.hockeysim.engine.sim.GameResult> games, Map<Long, String> positions,
            Set<Long> topPair, Params params, List<CalibrationRosterPlayer> players) {
        for (String label : List.of("F", "D", "top-pair D")) {
            long toi = 0, shifts = 0, appearances = 0;
            for (var game : games) for (var s : game.skaterStats()) {
                boolean d = "D".equals(positions.get(s.playerId()));
                if ((label.equals("F") && !d && !"G".equals(positions.get(s.playerId())))
                        || (label.equals("D") && d) || (label.equals("top-pair D") && d && topPair.contains(s.playerId()))) {
                    toi += s.totalToiSeconds(); shifts += s.shifts(); appearances++;
                }
            }
            double averageToi = appearances == 0 ? 0 : (double) toi / appearances;
            double shiftLength = shifts == 0 ? 0 : (double) toi / shifts;
            String targetKey = label.equals("top-pair D") ? "top_pair_D" : label;
            String shiftTargetKey = label.equals("top-pair D") ? "D" : targetKey;
            System.out.printf(Locale.ROOT, "%s average player TOI %.1f sec (D2c %.3f); mean shift %.2f sec (D2c %.5f); shifts/game %.2f%n",
                label, averageToi, target(params, "average_player_toi_seconds/" + targetKey),
                shiftLength, target(params, "mean_shift_seconds/" + shiftTargetKey), (double) shifts / games.size());
        }
        Map<String, long[]> strength = new TreeMap<>();
        for (var game : games) game.summary().shiftLengths().forEach((key, value) -> {
            long[] total = strength.computeIfAbsent(key, ignored -> new long[2]);
            total[0] += value.shifts(); total[1] += value.seconds();
        });
        System.out.println("Mean shift by strength (all skaters; not a gate): " + List.of("EV", "PP", "PK").stream()
            .map(key -> { long[] total = key.equals("PP")
                    ? new long[]{strength.getOrDefault("PP1", new long[2])[0] + strength.getOrDefault("PP2", new long[2])[0],
                        strength.getOrDefault("PP1", new long[2])[1] + strength.getOrDefault("PP2", new long[2])[1]}
                    : key.equals("PK")
                        ? new long[]{strength.getOrDefault("PK1", new long[2])[0] + strength.getOrDefault("PK2", new long[2])[0],
                            strength.getOrDefault("PK1", new long[2])[1] + strength.getOrDefault("PK2", new long[2])[1]}
                    : strength.getOrDefault(key, new long[2]);
                return key + " shifts/game=" + String.format(Locale.ROOT, "%.2f", (double) total[0] / games.size())
                    + " mean=" + String.format(Locale.ROOT, "%.2f", total[0] == 0 ? 0 : (double) total[1] / total[0]) + "s"; }).toList());
        long[] pkShifts = strength.getOrDefault("PK1", new long[2]);
        long[] pk2Shifts = strength.getOrDefault("PK2", new long[2]);
        long pkShiftCount = pkShifts[0] + pk2Shifts[0], pkShiftSeconds = pkShifts[1] + pk2Shifts[1];
        System.out.printf(Locale.ROOT, "PK shift length %.2fs target 40s (gate 35-45s)%n",
            pkShiftCount == 0 ? 0 : (double) pkShiftSeconds / pkShiftCount);
        long ppToi = games.stream().flatMap(game -> game.skaterStats().stream())
            .mapToLong(com.hockeysim.engine.sim.SkaterGameStats::ppToiSeconds).sum();
        System.out.printf(Locale.ROOT, "Team PP minutes/game %.3f%n", (double) ppToi / (10.0 * games.size() * 60.0));
        Map<Long, Long> pkToiByPlayer = new TreeMap<>();
        Map<Long, Integer> playerGames = new TreeMap<>();
        games.stream().flatMap(game -> game.skaterStats().stream()).forEach(stat ->
            { pkToiByPlayer.merge(stat.playerId(), (long) stat.shToiSeconds(), Long::sum);
                if (stat.totalToiSeconds() > 0) playerGames.merge(stat.playerId(), 1, Integer::sum); });
        for (String position : List.of("F", "D")) {
            List<String> leaders = pkToiByPlayer.entrySet().stream()
                .filter(entry -> position.equals("D") ? "D".equals(positions.get(entry.getKey()))
                    : positions.containsKey(entry.getKey()) && !"D".equals(positions.get(entry.getKey())) && !"G".equals(positions.get(entry.getKey())))
                .sorted(Map.Entry.<Long, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(5).map(entry -> entry.getKey() + "=" + String.format(Locale.ROOT, "%.2f",
                    entry.getValue() / 60.0 / Math.max(1, playerGames.getOrDefault(entry.getKey(), 0))))
                .toList();
            System.out.println("Top PK " + position + " players (ID=PK minutes/player-game): " + leaders);
        }
        long pp1RankToi = 0, pp2RankToi = 0, pp1RankDenominator = 0, pp2RankDenominator = 0;
        for (var game : games) for (long teamId : List.of(game.homeTeamId(), game.awayTeamId())) {
            var teamPlayers = game.skaterStats().stream().filter(stat -> stat.teamId() == teamId && stat.ppToiSeconds() > 0)
                .sorted(Comparator.comparingInt(com.hockeysim.engine.sim.SkaterGameStats::ppToiSeconds).reversed()
                    .thenComparingLong(com.hockeysim.engine.sim.SkaterGameStats::playerId)).toList();
            long teamTotal = teamPlayers.stream().mapToLong(com.hockeysim.engine.sim.SkaterGameStats::ppToiSeconds).sum();
            pp1RankToi += teamPlayers.stream().limit(5).mapToLong(com.hockeysim.engine.sim.SkaterGameStats::ppToiSeconds).sum();
            pp2RankToi += teamPlayers.stream().skip(5).limit(5).mapToLong(com.hockeysim.engine.sim.SkaterGameStats::ppToiSeconds).sum();
            pp1RankDenominator += teamTotal * Math.min(5, teamPlayers.size());
            pp2RankDenominator += teamTotal * Math.min(5, Math.max(0, teamPlayers.size() - 5));
        }
        System.out.printf(Locale.ROOT, "PP1/PP2 per-game ranked shares of team PP TOI %.4f / %.4f (fitted targets 0.1240 / 0.0634)%n",
            pp1RankDenominator == 0 ? 0 : (double) pp1RankToi / pp1RankDenominator,
            pp2RankDenominator == 0 ? 0 : (double) pp2RankToi / pp2RankDenominator);
        long pp1Seconds = strength.getOrDefault("PP1", new long[2])[1];
        long pp2Seconds = strength.getOrDefault("PP2", new long[2])[1];
        long ppSeconds = pp1Seconds + pp2Seconds;
        System.out.printf(Locale.ROOT, "Selected PP unit shift shares %.3f / %.3f%n",
            ppSeconds == 0 ? 0 : (double) pp1Seconds / ppSeconds,
            ppSeconds == 0 ? 0 : (double) pp2Seconds / ppSeconds);
        Map<Long, Long> ppToiByPlayer = new TreeMap<>();
        games.stream().flatMap(game -> game.skaterStats().stream()).forEach(stat ->
            ppToiByPlayer.merge(stat.playerId(), (long) stat.ppToiSeconds(), Long::sum));
        Map<Long, CalibrationRosterPlayer> byId = new HashMap<>(); players.forEach(player -> byId.put(player.playerId(), player));
        System.out.println("Top PP players (name, team, PP TOI minutes): " + ppToiByPlayer.entrySet().stream()
            .sorted(Map.Entry.<Long, Long>comparingByValue().reversed().thenComparing(Map.Entry::getKey))
            .limit(10).map(entry -> { var player = byId.get(entry.getKey());
                return player.firstName() + " " + player.lastName() + " " + player.teamAbbrev() + " "
                    + String.format(Locale.ROOT, "%.1f", entry.getValue() / 60.0); }).toList());
    }

    private static void printEvenStrengthRankShares(List<com.hockeysim.engine.sim.GameResult> games,
            Map<Long, String> positions) {
        double[] f = new double[12], d = new double[6];
        int teamGames = 0;
        for (var game : games) for (long teamId : List.of(game.homeTeamId(), game.awayTeamId())) {
            teamGames++;
            var team = game.skaterStats().stream().filter(s -> s.teamId() == teamId && s.evToiSeconds() > 0).toList();
            for (boolean defense : List.of(false, true)) {
                var ranked = team.stream().filter(s -> defense == "D".equals(positions.get(s.playerId())))
                    .sorted(Comparator.comparingInt(com.hockeysim.engine.sim.SkaterGameStats::evToiSeconds).reversed()
                        .thenComparingLong(com.hockeysim.engine.sim.SkaterGameStats::playerId)).toList();
                long total = ranked.stream().mapToLong(com.hockeysim.engine.sim.SkaterGameStats::evToiSeconds).sum();
                if (total == 0) continue;
                double[] out = defense ? d : f;
                for (int rank = 0; rank < Math.min(out.length, ranked.size()); rank++) out[rank] += (double) ranked.get(rank).evToiSeconds() / total;
            }
        }
        for (int rank = 0; rank < f.length; rank++) {
            double target = rank < 3 ? .10726 : rank < 6 ? .09075 : rank < 9 ? .07743 : .05886;
            System.out.printf(Locale.ROOT, "EV F rank %d share %.4f (D2c target %.4f)%n", rank + 1, f[rank] / teamGames, target);
        }
        for (int rank = 0; rank < d.length; rank++) {
            double target = rank < 2 ? .19786 : rank < 4 ? .16827 : .13178;
            System.out.printf(Locale.ROOT, "EV D rank %d share %.4f (D2c target %.4f)%n", rank + 1, d[rank] / teamGames, target);
        }
    }

    private static void printFiveOnFiveUnitShotRates(List<com.hockeysim.engine.sim.GameResult> games) {
        Map<String,long[]> totals = new TreeMap<>();
        for (var game : games) game.summary().fiveOnFiveUnitStats().forEach((unit, stats) -> {
            long[] values = totals.computeIfAbsent(unit, ignored -> new long[3]);
            values[0] += stats.seconds(); values[1] += stats.shotsFor(); values[2] += stats.shotsAgainst();
        });
        for (String prefix : List.of("F", "D")) {
            int ranks = prefix.equals("F") ? 4 : 3;
            for (int rank = 1; rank <= ranks; rank++) {
                String unit = prefix + rank;
                long[] values = totals.getOrDefault(unit, new long[3]);
                double shotsFor = values[0] == 0 ? 0 : 3600.0 * values[1] / values[0];
                double shotsAgainst = values[0] == 0 ? 0 : 3600.0 * values[2] / values[0];
                System.out.printf(Locale.ROOT,
                    "5v5 %s%d shots/60 for=%.2f against=%.2f (TOI=%.1fh SF=%d SA=%d)%n",
                    prefix.equals("F") ? "forward-line-" : "D-pair-", rank, shotsFor, shotsAgainst,
                    values[0] / 3600.0, values[1], values[2]);
            }
        }
    }

    private static void printFiveOnFiveForwardMatchups(List<com.hockeysim.engine.sim.GameResult> games) {
        Map<String,Long> seconds = new TreeMap<>();
        for (var game : games) game.summary().fiveOnFiveForwardMatchupSeconds()
            .forEach((matchup, value) -> seconds.merge(matchup, value, Long::sum));
        for (int own = 1; own <= 4; own++) {
            long total = 0, topTwo = 0, bottomTwo = 0;
            for (int opponent = 1; opponent <= 4; opponent++) {
                long value = seconds.getOrDefault("F" + own + "_vs_F" + opponent, 0L);
                System.out.printf(Locale.ROOT, "5v5 matchup F%d vs F%d: %.2f%% (%.1fh)%n", own, opponent,
                    100.0 * value / Math.max(1L, seconds.values().stream().mapToLong(Long::longValue).sum()), value / 3600.0);
                total += value;
                if (opponent <= 2) topTwo += value; else bottomTwo += value;
            }
            System.out.printf(Locale.ROOT, "5v5 matchup F%d vs opponent F1/F2 %.2f%%; F3/F4 %.2f%%%n", own,
                100.0 * topTwo / Math.max(1L, total), 100.0 * bottomTwo / Math.max(1L, total));
        }
    }
    private static void printDangerShares(List<com.hockeysim.engine.sim.GameResult> games, Params params) {
        Map<String, Long> totals = new TreeMap<>(), byPosition = new TreeMap<>(); long count = 0;
        for (var game : games) {
            for (var tier : game.summary().shotsByDangerTier().entrySet()) {
                totals.merge(tier.getKey().name().toLowerCase(Locale.ROOT), (long) tier.getValue(), Long::sum);
                count += tier.getValue();
            }
            game.summary().shotsByPositionAndDangerTier().forEach((key, value) ->
                byPosition.merge(key, (long) value, Long::sum));
        }
        final long totalCount = count;
        System.out.println("Danger-tier shares (sim / D2c): " + totals.entrySet().stream().map(e -> e.getKey()+" "+
            String.format(Locale.ROOT, "%.4f / %.5f", totalCount == 0 ? 0 : (double)e.getValue()/totalCount,
                target(params, "danger_tier_shares/"+e.getKey()))).toList());
        for (String position : List.of("D", "F")) {
            long positionTotal = byPosition.entrySet().stream().filter(e -> e.getKey().startsWith(position + "/"))
                .mapToLong(Map.Entry::getValue).sum();
            System.out.println(position + " danger mix sim: " + List.of("very_low", "low", "medium", "high", "very_high")
                .stream().map(tier -> tier + " " + String.format(Locale.ROOT, "%.4f", positionTotal == 0 ? 0
                    : (double) byPosition.getOrDefault(position + "/" + tier, 0L) / positionTotal)).toList());
        }
    }

    private static void metric(Params params, String name, double value, String targetKey) {
        double target = target(params, targetKey);
        System.out.printf(Locale.ROOT, "%-46s sim %.5f target %.5f delta %+.5f%n", name, value, target, value-target);
    }
    private static double target(Params params, String key) {
        var entry = params.baseRates().calibrationTargets().get(key);
        return entry == null ? Double.NaN : entry.central();
    }
    private static void printLeaders(List<com.hockeysim.engine.sim.GameResult> games,
            List<CalibrationRosterPlayer> roster, Params params) {
        Map<Long, long[]> skaters = new TreeMap<>();
        Map<Long, int[]> goalies = new TreeMap<>();
        Map<String,Long> shotTypes = new TreeMap<>(), zonesAgainst = new TreeMap<>(), savesByZone = new TreeMap<>();
        for (var game : games) {
            for (var s : game.skaterStats()) {
                long[] a = skaters.computeIfAbsent(s.playerId(), ignored -> new long[8]);
                a[0] += s.goals(); a[1] += s.primaryAssists() + s.secondaryAssists();
                a[2] += s.totalToiSeconds(); a[3] += s.ppToiSeconds(); a[4]++; a[5] += s.shots();
                a[6] += s.hits(); a[7] += s.penaltyMinutes();
                String rawPosition = roster.stream().filter(p -> p.playerId() == s.playerId()).map(CalibrationRosterPlayer::position).findFirst().orElse("F");
                String position = rawPosition.equals("D") ? "D" : "F";
                s.components().shotsByShotType().forEach((type,count) -> shotTypes.merge(position + "/" + type, (long)count, Long::sum));
            }
            for (var g : game.goalieStats()) {
                int[] a = goalies.computeIfAbsent(g.playerId(), ignored -> new int[4]); a[0]++; a[1] += g.saves(); a[2] += g.shotsAgainst();
                g.components().shotsByZone().forEach((zone,count) -> zonesAgainst.merge(zone, (long)count, Long::sum));
                g.components().savesByZone().forEach((zone,count) -> savesByZone.merge(zone, (long)count, Long::sum));
            }
        }
        Map<Long, CalibrationRosterPlayer> bio = new TreeMap<>(); roster.forEach(p -> bio.put(p.playerId(), p));
        var leaders = skaters.entrySet().stream().map(e -> new Leader(e.getKey(),
            (int)Math.round(e.getValue()[0] * 84.0 / Math.max(1, e.getValue()[4])),
            (int)Math.round(e.getValue()[1] * 84.0 / Math.max(1, e.getValue()[4])), e.getValue()[2], e.getValue()[3])).toList();
        Comparator<Leader> byPoints = Comparator.comparingInt(Leader::points).reversed().thenComparingLong(Leader::id);
        Comparator<Leader> byGoals = Comparator.comparingInt(Leader::goals).reversed().thenComparingLong(Leader::id);
        Comparator<Leader> byAssists = Comparator.comparingInt(Leader::assists).reversed().thenComparingLong(Leader::id);
        printSkaterLeaders("points", leaders.stream().sorted(byPoints).limit(20).toList(), bio);
        printSkaterLeaders("goals", leaders.stream().sorted(byGoals).limit(20).toList(), bio);
        printSkaterLeaders("assists", leaders.stream().sorted(byAssists).limit(20).toList(), bio);
        var byPointsPer60 = leaders.stream().filter(l -> l.toi() >= 800L * 60)
            .sorted(Comparator.comparingDouble(Leader::pointsPer60).reversed()
            .thenComparingLong(Leader::id)).toList();
        var topFiveP60 = byPointsPer60.stream().limit(5).toList();
        double topFiveMeanP60 = topFiveP60.stream().mapToDouble(Leader::pointsPer60).average().orElse(0);
        System.out.printf(Locale.ROOT, "P/60 top-1 sim %.3f target %.3f; top-5 mean sim %.3f target %.3f%n",
            byPointsPer60.isEmpty() ? 0 : byPointsPer60.get(0).pointsPer60(),
            target(params, "position_and_star_targets/points_per_60_all_situations/top1"), topFiveMeanP60,
            target(params, "position_and_star_targets/points_per_60_all_situations/top5_mean"));
        System.out.println("Top 5 points/60 leaders: " + topFiveP60.stream()
            .map(l -> l.id()+" P/60="+String.format(Locale.ROOT,"%.3f",l.pointsPer60())).toList());
        var defensemen = leaders.stream().filter(l -> bio.containsKey(l.id()) && bio.get(l.id()).position().equals("D"))
            .sorted(byGoals).limit(20).toList();
        long allGoals = leaders.stream().mapToLong(Leader::goals).sum();
        long dGoals = leaders.stream().filter(l -> bio.containsKey(l.id()) && bio.get(l.id()).position().equals("D"))
            .mapToLong(Leader::goals).sum();
        long dAttempts = shotTypes.entrySet().stream().filter(e -> e.getKey().startsWith("D/")).mapToLong(Map.Entry::getValue).sum();
        long allAttempts = shotTypes.values().stream().mapToLong(Long::longValue).sum();
        long dSog = skaters.entrySet().stream().filter(e -> bio.containsKey(e.getKey()) && bio.get(e.getKey()).position().equals("D"))
            .mapToLong(e -> e.getValue()[5]).sum();
        System.out.printf(Locale.ROOT, "D attempt share sim %.4f target %.4f; D shooting%% sim %.4f target %.4f; D goal share sim %.4f target %.4f; top D goals=%d target mean %.2f%n",
            allAttempts == 0 ? 0 : (double)dAttempts/allAttempts,
            target(params, "position_and_star_targets/d_share_of_attempts/all"), dSog == 0 ? 0 : (double)dGoals/dSog,
            target(params, "position_and_star_targets/d_shooting_percentage"),
            allGoals == 0 ? 0 : (double)dGoals/allGoals,
            target(params, "position_and_star_targets/d_share_of_goals"), defensemen.isEmpty() ? 0 : defensemen.get(0).goals(),
            target(params, "position_and_star_targets/top_defenseman_goals"));
        System.out.printf(Locale.ROOT, "Top D points sim %d target mean %.2f%n",
            defensemen.stream().max(Comparator.comparingInt(Leader::points).thenComparingLong(l -> -l.id())).map(Leader::points).orElse(0),
            target(params, "position_and_star_targets/top_defenseman_points"));
        System.out.println("Top defensemen by goals (target D goals/season " + target(params, "position_and_star_targets/top_defenseman_goals") + "): ");
        printSkaterLeaders("defenseman goals", defensemen, bio);
        var generational = leaders.stream().filter(l -> bio.containsKey(l.id()) && bio.get(l.id()).tier().equalsIgnoreCase("GENERATIONAL"))
            .sorted(byPoints).toList();
        if (!generational.isEmpty()) System.out.println("Generational point rank=" + (leaders.stream().sorted(byPoints).toList().indexOf(generational.get(0)) + 1));
        long totalAssists = leaders.stream().mapToLong(Leader::assists).sum();
        long totalGoals = leaders.stream().mapToLong(Leader::goals).sum();
        System.out.printf(Locale.ROOT, "League assists/goal %.4f%n", totalGoals == 0 ? 0 : (double)totalAssists / totalGoals);
        printProductionConcentration(leaders, params);
        List<Leader> pointOrder = leaders.stream().sorted(byPoints).toList();
        CalibrationRosterPlayer highestOvrForward = roster.stream().filter(p -> !p.position().equals("D") && !p.position().equals("G"))
            .max(Comparator.comparingInt(CalibrationRosterPlayer::ovr).thenComparingLong(p -> -p.playerId())).orElse(null);
        if (highestOvrForward != null) {
            int rank = 1;
            for (Leader leader : pointOrder) { if (leader.id() == highestOvrForward.playerId()) break; rank++; }
            int points = pointOrder.stream().filter(l -> l.id() == highestOvrForward.playerId()).mapToInt(Leader::points).findFirst().orElse(0);
            System.out.printf(Locale.ROOT, "Highest-OVR forward: %s OVR=%d points=%d rank=%d%n",
                highestOvrForward.firstName()+" "+highestOvrForward.lastName(), highestOvrForward.ovr(), points, rank);
        }
        for (String position : List.of("D", "F")) {
            long total = shotTypes.entrySet().stream().filter(e -> e.getKey().startsWith(position + "/")).mapToLong(Map.Entry::getValue).sum();
            for (String type : List.of("wrist", "snap", "slap", "back", "tip")) {
                double sim = total == 0 ? 0 : shotTypes.getOrDefault(position + "/" + type, 0L) / (double)total;
                String fitType = type.equals("back") ? "backhand" : type;
                double fit = params.baseRates().shotTypeMix().getOrDefault(position + "/" + fitType,
                    new com.hockeysim.engine.params.BaseRatesParams.RateEntry(0.2, java.util.Optional.empty(), 1)).central();
                System.out.printf(Locale.ROOT, "Shot type %s/%s sim %.4f D2c %.4f delta %+.4f%n", position, type, sim, fit, sim-fit);
            }
        }
        long zoneShots = zonesAgainst.values().stream().mapToLong(Long::longValue).sum();
        long zoneSaves = savesByZone.values().stream().mapToLong(Long::longValue).sum();
        double overallSave = zoneShots == 0 ? 0 : (double)zoneSaves / zoneShots;
        System.out.println("Save-zone mix (authored; Reality DB has no net location):");
        for (String zone : List.of("glove_high", "glove_low", "blocker_high", "blocker_low", "five_hole")) {
            long faced = zonesAgainst.getOrDefault(zone, 0L), saved = savesByZone.getOrDefault(zone, 0L);
            double share = zoneShots == 0 ? 0 : (double)faced / zoneShots;
            double save = faced == 0 ? 0 : (double)saved / faced;
            System.out.printf(Locale.ROOT, "%s share %.4f SV%% %.4f delta vs overall %+.2f points%n", zone, share, save, 100*(save-overallSave));
        }
        System.out.println("Top 5 goalies by SV% (min 25 GP): " + goalies.entrySet().stream().filter(e -> e.getValue()[0] >= 25 && e.getValue()[2] > 0)
            .sorted(Comparator.<Map.Entry<Long,int[]>>comparingDouble(e -> (double)e.getValue()[1]/e.getValue()[2]).reversed().thenComparingLong(Map.Entry::getKey))
            .limit(5).map(e -> e.getKey()+" GP="+e.getValue()[0]+" SV%="+String.format(Locale.ROOT,"%.4f",(double)e.getValue()[1]/e.getValue()[2])).toList());
    }

    private static void printProductionTargets(List<com.hockeysim.engine.sim.GameResult> regularGames,
            List<CalibrationRosterPlayer> roster, Params params) {
        Map<Long, long[]> production = new HashMap<>();
        for (var game : regularGames) {
            for (var stat : game.skaterStats()) {
                long[] totals = production.computeIfAbsent(stat.playerId(), ignored -> new long[6]);
                totals[0] += stat.goals();
                totals[1] += stat.primaryAssists() + stat.secondaryAssists();
                totals[2] += stat.shots();
                totals[3] += stat.hits();
                totals[4] += stat.penaltyMinutes();
                totals[5]++;
            }
        }
        Map<Long, CalibrationRosterPlayer> bio = new HashMap<>();
        roster.forEach(player -> bio.put(player.playerId(), player));
        List<Long> forwards = production.keySet().stream()
            .filter(id -> bio.containsKey(id) && !bio.get(id).position().equals("D")).toList();
        Comparator<Long> byGoals = Comparator.<Long>comparingDouble(id -> normalized(production, id, 0)).reversed()
            .thenComparingLong(Long::longValue);
        Comparator<Long> byAssists = Comparator.<Long>comparingDouble(id -> normalized(production, id, 1)).reversed()
            .thenComparingLong(Long::longValue);
        System.out.println("Full-season targets: metric | Reality target | sim");
        printRankedTarget("Forward goals ranks 1/5/10/25/50", params, "forward_goals_by_rank", "rank_targets", forwards, byGoals, production, 0, List.of(1, 5, 10, 25, 50));
        printRankedTarget("Forward assists ranks 1/5/10/25/50", params, "forward_assists_by_rank", "rank_targets", forwards, byAssists, production, 1, List.of(1, 5, 10, 25, 50));
        Comparator<Long> byShots = Comparator.<Long>comparingDouble(id -> normalized(production, id, 2)).reversed().thenComparingLong(Long::longValue);
        printRankedTarget("Forward shots ranks 1/10/50", params, "forward_shots_by_rank", "rank_targets", forwards, byShots, production, 2, List.of(1, 10, 50));
        Comparator<Long> byHits = Comparator.<Long>comparingDouble(id -> normalized(production, id, 3)).reversed().thenComparingLong(Long::longValue);
        Comparator<Long> byPim = Comparator.<Long>comparingDouble(id -> normalized(production, id, 4)).reversed().thenComparingLong(Long::longValue);
        List<Long> skaters = production.keySet().stream().filter(id -> bio.containsKey(id) && !bio.get(id).position().equals("G")).toList();
        printRankedTarget("Hits ranks 1/10/50", params, "hits_by_rank", "rank_targets", skaters, byHits, production, 3, List.of(1, 10, 50));
        printRankedTarget("PIM ranks 1/10/50", params, "penalty_minutes_by_rank", "rank_targets", skaters, byPim, production, 4, List.of(1, 10, 50));
        List<Double> shooting = forwards.stream().filter(id -> production.get(id)[2] >= 150)
            .map(id -> (double) production.get(id)[0] / production.get(id)[2]).sorted().toList();
        double medianShooting = shooting.isEmpty() ? 0 : percentile(shooting, .5);
        double p90Shooting = shooting.isEmpty() ? 0 : percentile(shooting, .9);
        double maxShooting = shooting.isEmpty() ? 0 : shooting.get(shooting.size() - 1);
        System.out.printf(Locale.ROOT, "Shooting%% 150+ shots max/p90/median | %.4f/%.4f/%.4f | %.4f/%.4f/%.4f%n",
            target(params, "full_season_check/forward_shooting_percentage_150_plus_shots/maximum"),
            target(params, "full_season_check/forward_shooting_percentage_150_plus_shots/p90"),
            target(params, "full_season_check/forward_shooting_percentage_150_plus_shots/median"), maxShooting, p90Shooting, medianShooting);
        long fiftyGoalForwards = forwards.stream().filter(id -> normalized(production, id, 0) >= 50).count();
        long forwardGoals = forwards.stream().mapToLong(id -> production.get(id)[0]).sum();
        long forwardAssists = forwards.stream().mapToLong(id -> production.get(id)[1]).sum();
        List<Long> defensemen = production.keySet().stream()
            .filter(id -> bio.containsKey(id) && bio.get(id).position().equals("D")).toList();
        long defenseGoals = defensemen.stream().mapToLong(id -> production.get(id)[0]).sum();
        long defenseAssists = defensemen.stream().mapToLong(id -> production.get(id)[1]).sum();
        System.out.printf(Locale.ROOT, "50-goal forwards | %.2f | %d%n", target(params, "full_season_check/fifty_goal_forwards_per_season"), fiftyGoalForwards);
        System.out.printf(Locale.ROOT, "Assists/goal F | %.4f | %.4f%n", target(params, "full_season_check/assists_per_goal_by_position/F"), forwardGoals == 0 ? 0 : (double) forwardAssists / forwardGoals);
        System.out.printf(Locale.ROOT, "Assists/goal D | %.4f | %.4f%n", target(params, "full_season_check/assists_per_goal_by_position/D"), defenseGoals == 0 ? 0 : (double) defenseAssists / defenseGoals);
        double homeWins = regularGames.stream().filter(g -> g.homeGoals() > g.awayGoals()).count() / (double) Math.max(1, regularGames.size());
        long homeShots = regularGames.stream().mapToLong(g -> g.summary().homeShots()).sum();
        long awayShots = regularGames.stream().mapToLong(g -> g.summary().awayShots()).sum();
        long homeGoals = regularGames.stream().mapToLong(com.hockeysim.engine.sim.GameResult::homeGoals).sum();
        long awayGoals = regularGames.stream().mapToLong(com.hockeysim.engine.sim.GameResult::awayGoals).sum();
        System.out.printf(Locale.ROOT, "Home win%% | %.4f | %.4f%n", target(params, "full_season_check/home_ice/home_win_percentage"), homeWins);
        System.out.printf(Locale.ROOT, "Home shot share | %.4f | %.4f%n", target(params, "full_season_check/home_ice/home_shot_share"), (double) homeShots / Math.max(1, homeShots + awayShots));
        System.out.printf(Locale.ROOT, "Home goal share | %.4f | %.4f%n", target(params, "full_season_check/home_ice/home_goal_share"), (double) homeGoals / Math.max(1, homeGoals + awayGoals));
        double fightsPerGame = regularGames.stream().mapToInt(g -> g.summary().fights()).sum() / (double) Math.max(1, regularGames.size());
        System.out.printf(Locale.ROOT, "Fights/game | %.4f | %.4f%n", target(params, "full_season_check/fights_per_game"), fightsPerGame);
    }

    private static void printRankedTarget(String label, Params params, String section, String subsection,
            List<Long> ids, Comparator<Long> comparator, Map<Long, long[]> production, int statIndex, List<Integer> ranks) {
        List<Long> ordered = ids.stream().sorted(comparator).toList();
        List<String> targets = new ArrayList<>(), simulated = new ArrayList<>();
        for (int rank : ranks) {
            targets.add(String.format(Locale.ROOT, "%.2f", target(params, "full_season_check/" + section + "/" + subsection + "/" + rank)));
            if (ordered.size() >= rank) {
                long[] stats = production.get(ordered.get(rank - 1));
                simulated.add(String.format(Locale.ROOT, "%.2f", normalized(production, ordered.get(rank - 1), statIndex)));
            } else simulated.add("0.00");
        }
        System.out.printf("%s | %s | %s%n", label, targets, simulated);
    }

    private static double normalized(Map<Long, long[]> production, long id, int index) {
        long[] values = production.get(id);
        return values[index] * 84.0 / Math.max(1, values[5]);
    }

    private static double percentile(List<Double> sorted, double p) {
        int index = (int) Math.ceil(p * sorted.size()) - 1;
        return sorted.get(Math.max(0, Math.min(sorted.size() - 1, index)));
    }

    private static List<Long> rankedProduction(List<Long> playerIds, Comparator<Long> comparator,
            Map<Long, long[]> production, int statIndex) {
        List<Long> sorted = playerIds.stream().sorted(comparator).toList();
        return List.of(1, 5, 10, 25, 50).stream()
            .map(rank -> sorted.size() >= rank ? production.get(sorted.get(rank - 1))[statIndex] : 0L).toList();
    }

    private static void printSkaterLeaders(String category, List<Leader> leaders, Map<Long, CalibrationRosterPlayer> bio) {
        System.out.println("Top 20 " + category + " (name, team, tier, archetype, G, A, P, TOI, PP TOI, P/60):");
        for (Leader l : leaders) {
            CalibrationRosterPlayer p = bio.get(l.id());
            if (p == null) continue;
            String name = p.firstName() + " " + p.lastName();
            System.out.printf(Locale.ROOT, "%s | %s | %s | %s | %d | %d | %d | %.1f | %.1f | %.3f%n",
                name, p.teamAbbrev(), p.tier(), p.archetype(), l.goals(), l.assists(), l.points(),
                l.toi() / 60.0, l.ppToi() / 60.0, l.pointsPer60());
        }
    }

    private static void printProductionConcentration(List<Leader> leaders, Params params) {
        var sorted = leaders.stream().sorted(Comparator.comparingInt(Leader::points).reversed().thenComparingLong(Leader::id)).toList();
        System.out.println("84-game points distribution: rank1=" + (sorted.size() >= 1 ? sorted.get(0).points() : 0)
            + " rank5=" + (sorted.size() >= 5 ? sorted.get(4).points() : 0)
            + " rank10=" + (sorted.size() >= 10 ? sorted.get(9).points() : 0)
            + " rank25=" + (sorted.size() >= 25 ? sorted.get(24).points() : 0)
            + " rank50=" + (sorted.size() >= 50 ? sorted.get(49).points() : 0)
            + " players_100+=" + sorted.stream().filter(l -> l.points() >= 100).count());
        for (String rank : List.of("1st", "5th", "10th", "25th", "50th")) {
            double target = target(params, "production_concentration/league_mean_points_per_84_games/" + rank);
            int index = switch (rank) { case "1st" -> 0; case "5th" -> 4; case "10th" -> 9; case "25th" -> 24; default -> 49; };
            double simulated = sorted.size() > index ? sorted.get(index).points() : 0;
            System.out.printf(Locale.ROOT, "Production %s points/84: sim %.2f target %.2f delta %+.2f%n",
                rank, simulated, target, simulated - target);
        }
        System.out.printf(Locale.ROOT, "Production players 100+: sim %d target %.2f%n",
            sorted.stream().filter(l -> l.points() >= 100).count(),
            target(params, "production_concentration/league_mean_players_100_plus_per_84_games"));
    }
}
