package com.hockeysim.engine.sim;

import static org.junit.jupiter.api.Assertions.*;

import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.seam.*;
import com.hockeysim.engine.sim.shots.DangerTier;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;

class DefaultGameEngineTest {
    @Test void manpowerStateDeploysBothSidesOfFiveOnThreeCorrectly() {
        assertEquals("5v3", DefaultGameEngine.manpowerState(false, false, false, false, 120, 0, 0, 2));
        assertEquals("3v5", DefaultGameEngine.manpowerState(false, false, false, false, 0, 120, 2, 0));
        assertEquals("4v5", DefaultGameEngine.manpowerState(false, false, false, false, 0, 120, 1, 0));
    }

    @Test void fiftyGameSmokeCoversPenaltyAndScoringLoop() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        var engine = new DefaultGameEngine(params, new RngStreams(45050));
        long totalShots = 0, totalGoals = 0;
        for (int id = 1; id <= 50; id++) {
            var game = engine.simulate(new GameInput(id, 2026, LocalDate.of(2026, 10, 1).plusDays(id),
                new TeamView(1), new TeamView(2), GameMode.REGULAR_SEASON), controller(10), controller(100));
            totalShots += game.summary().homeShots() + game.summary().awayShots();
            totalGoals += game.goals().size();
        }
        assertTrue(totalShots > 1_500 && totalShots < 4_500, "50-game shot smoke should remain plausible");
        assertTrue(totalGoals > 100 && totalGoals < 500, "50-game scoring smoke should remain plausible");
    }

    @Test void pkUnitsRotateOnFortySecondClocksAndLimitPerPlayerPkTime() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        var engine = new DefaultGameEngine(params, new RngStreams(45051));
        Map<Long, Long> pkSeconds = new java.util.TreeMap<>();
        long pkShifts = 0, pkShiftSeconds = 0;
        int games = 100;
        for (int id = 1; id <= games; id++) {
            var game = engine.simulate(new GameInput(id, 2026, LocalDate.of(2026, 10, 1).plusDays(id),
                new TeamView(1), new TeamView(2), GameMode.REGULAR_SEASON), controller(10), controller(100));
            game.skaterStats().forEach(stat -> pkSeconds.merge(stat.playerId(), (long) stat.shToiSeconds(), Long::sum));
            for (String unit : List.of("PK1", "PK2")) {
                var shifts = game.summary().shiftLengths().get(unit);
                if (shifts != null) { pkShifts += shifts.shifts(); pkShiftSeconds += shifts.seconds(); }
            }
        }
        assertTrue(pkShifts > 0, "PK rotations should produce measured PK shifts");
        double meanPkShift = (double) pkShiftSeconds / pkShifts;
        assertTrue(meanPkShift >= 35 && meanPkShift <= 45, "PK shift length should be about 40s: " + meanPkShift);
        double maxPlayerPkMinutesPerGame = pkSeconds.values().stream().mapToLong(Long::longValue).max().orElse(0)
            / 60.0 / games;
        assertTrue(maxPlayerPkMinutesPerGame < 3.5,
            "PK units should rotate before one player's workload exceeds 3.5 min/game: " + maxPlayerPkMinutesPerGame);
    }

    @Test void differentSeedsProduceDifferentValuesForEveryReportedSeasonTableRow() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        double[] first = aggregateReportRows(params, 2026, 41001);
        double[] second = aggregateReportRows(params, 2026, 41004);
        String[] rows = {"goals/game", "shots/game", "shooting %", "save %", "PP %", "PK %",
            "PP opportunities/team/game", "OT rate", "shootout rate", "empty-net goals/game"};
        for (int index = 0; index < rows.length; index++) {
            assertNotEquals(first[index], second[index], 1e-12,
                rows[index] + " should be computed from each seed's own results");
        }
    }

    private static double[] aggregateReportRows(com.hockeysim.engine.params.Params params, int season, long seed) {
        var engine = new DefaultGameEngine(params, new RngStreams(seed));
        long goals = 0, shots = 0, goalieShots = 0, saves = 0, ppOps = 0, ppGoals = 0, ot = 0, so = 0, emptyNet = 0;
        int games = 500;
        for (int id = 1; id <= games; id++) {
            var game = engine.simulate(new GameInput(id, season, LocalDate.of(season, 10, 1).plusDays(id),
                new TeamView(1), new TeamView(2), GameMode.REGULAR_SEASON), controller(10), controller(100));
            goals += game.goals().size();
            shots += game.summary().homeShots() + game.summary().awayShots();
            ppOps += game.summary().powerPlayOpportunities(); ppGoals += game.summary().powerPlayGoals();
            ot += game.wentToOvertime() ? 1 : 0; so += game.wentToShootout() ? 1 : 0;
            emptyNet += game.summary().emptyNetGoals();
            goalieShots += game.goalieStats().stream().mapToLong(GoalieGameStats::shotsAgainst).sum();
            saves += game.goalieStats().stream().mapToLong(GoalieGameStats::saves).sum();
        }
        double pp = (double) ppGoals / ppOps;
        return new double[]{(double) goals / games, (double) shots / games, (double) goals / shots,
            (double) saves / goalieShots, pp, 1 - pp, (double) ppOps / (2 * games),
            (double) ot / games, (double) so / games, (double) emptyNet / games};
    }

    @Test void simulatesACompleteDeterministicGameWithValidSummary() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        var engine = new DefaultGameEngine(params, new RngStreams(12345));
        var input = new GameInput(1, 2026, LocalDate.of(2026, 10, 1), new TeamView(1), new TeamView(2), GameMode.REGULAR_SEASON);
        GameResult first = engine.simulate(input, controller(10), controller(100));
        GameResult second = engine.simulate(input, controller(10), controller(100));
        assertEquals(first, second);
        assertTrue(first.homeGoals() != first.awayGoals());
        assertEquals(first.goals().size(), first.goals().stream().filter(g -> g.gameId() == input.gameId()).count());
        assertEquals(2, first.teamStats().size());
        assertTrue(first.skaterStats().stream().mapToInt(SkaterGameStats::shToiSeconds).sum() > 0,
            "penalty kill deployment must record shorthanded ice time");
        assertEquals(first.summary().homeShots(), first.teamStats().get(0).shots());
        assertEquals(first.summary().awayShots(), first.teamStats().get(1).shots());
        assertEquals(5, first.summary().shotsByDangerTier().size());
        var homeF = first.skaterStats().stream().filter(s -> s.teamId() == 1 && s.playerId() >= 10 && s.playerId() < 22).toList();
        var homeD = first.skaterStats().stream().filter(s -> s.teamId() == 1 && s.playerId() >= 22 && s.playerId() < 28).toList();
        double fShift = homeF.stream().mapToDouble(s -> (double)s.totalToiSeconds()/Math.max(1,s.shifts())).average().orElseThrow();
        double dShift = homeD.stream().mapToDouble(s -> (double)s.totalToiSeconds()/Math.max(1,s.shifts())).average().orElseThrow();
        double topPairDShift = homeD.stream().filter(s -> s.playerId() == 22 || s.playerId() == 23)
            .mapToDouble(s -> (double)s.totalToiSeconds()/Math.max(1,s.shifts())).average().orElseThrow();
        assertTrue(fShift >= 38 && fShift <= 55, "forward TOI must come from F shift clocks: " + fShift);
        assertTrue(dShift >= 40 && dShift <= 60, "defence TOI must come from D shift clocks: " + dShift);
        assertTrue(topPairDShift >= 40 && topPairDShift <= 60);
        System.out.printf("E2 sample game: %d-%d, SOG %d-%d, attempts %d-%d, PP %d/%d; scoring=%s; danger=%s%n",
            first.homeGoals(), first.awayGoals(), first.summary().homeShots(), first.summary().awayShots(),
            first.summary().homeAttempts(), first.summary().awayAttempts(), first.summary().powerPlayGoals(),
            first.summary().powerPlayOpportunities(), first.summary().scoringPlays(), first.summary().shotsByDangerTier());
    }

    @Test void playoffOvertimeUsesFiveSkatersAndNeverUsesShootout() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        boolean overtimeSeen = false;
        for (int id=1; id<=40 && !overtimeSeen; id++) {
            var input = new GameInput(id, 2026, LocalDate.of(2026, 10, 1), new TeamView(1), new TeamView(2), GameMode.PLAYOFF);
            var result = new DefaultGameEngine(params, new RngStreams(7)).simulate(input, controller(10), controller(100));
            if (result.wentToOvertime()) {
                overtimeSeen = true;
                assertFalse(result.wentToShootout());
                assertEquals(5, result.summary().overtimeSkatersPerSide());
                assertTrue(result.summary().overtimeSeconds() > 0);
                assertEquals(0, result.goalieStats().stream()
                    .mapToInt(goalie -> goalie.components().overtimeLosses()).sum(),
                    "playoff overtime loser is recorded as a loss");
                assertEquals(1, result.goalieStats().stream()
                    .mapToInt(goalie -> goalie.components().losses()).sum());
            }
        }
        assertTrue(overtimeSeen, "fixed seed sample should exercise a playoff OT");
    }

    @Test void recordsShotTypesZoneStartsFaceoffsAndFiveOnFiveOnIceStats() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        long fiveOnFiveAttempts = 0, faceoffs = 0, zoneStarts = 0;
        double individualXg = 0, teamXg = 0;
        for (int id = 1; id <= 12; id++) {
            var input = new GameInput(id, 2026, LocalDate.of(2026, 10, 1).plusDays(id),
                new TeamView(1), new TeamView(2), GameMode.REGULAR_SEASON);
            var result = new DefaultGameEngine(params, new RngStreams(8172)).simulate(input, controller(10), controller(100));
            fiveOnFiveAttempts += result.skaterStats().stream().mapToLong(s -> s.components().fiveOnFiveAttemptsFor()).sum();
            faceoffs += result.skaterStats().stream().mapToLong(s -> s.components().offensiveFaceoffsWon()
                + s.components().offensiveFaceoffsLost() + s.components().defensiveFaceoffsWon()
                + s.components().defensiveFaceoffsLost() + s.components().neutralFaceoffsWon()
                + s.components().neutralFaceoffsLost()).sum();
            zoneStarts += result.skaterStats().stream().mapToLong(s -> s.components().offensiveZoneStarts()
                + s.components().defensiveZoneStarts() + s.components().neutralZoneStarts()).sum();
            individualXg += result.skaterStats().stream().mapToDouble(s -> s.components().individualXg()).sum();
            teamXg += result.teamStats().stream().mapToDouble(TeamGameStats::expectedGoalsFor).sum();
            for (GoalieGameStats goalie : result.goalieStats()) {
                assertEquals(goalie.shotsAgainst(), goalie.components().shotsByDangerTier().values().stream().mapToInt(Integer::intValue).sum());
                assertEquals(goalie.saves(), goalie.components().savesByDangerTier().values().stream().mapToInt(Integer::intValue).sum());
                assertEquals(1, goalie.components().wins() + goalie.components().losses() + goalie.components().overtimeLosses());
            }
        }
        assertTrue(fiveOnFiveAttempts > 0);
        assertTrue(faceoffs > 0);
        assertTrue(zoneStarts > 0);
        assertTrue(individualXg > 0);
        assertTrue(teamXg > 0);
    }

    @Test void suddenDeathStopsAtTheFirstOvertimeGoal() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        for (int id = 1; id <= 100; id++) {
            var input = new GameInput(id, 2026, LocalDate.of(2026, 10, 1).plusDays(id),
                new TeamView(1), new TeamView(2), GameMode.REGULAR_SEASON);
            var result = new DefaultGameEngine(params, new RngStreams(7741)).simulate(input, controller(10), controller(100));
            long overtimeGoals = result.goals().stream().filter(GoalEvent::overtime).count();
            if (result.wentToShootout()) assertEquals(0, overtimeGoals);
            else if (result.wentToOvertime()) assertEquals(1, overtimeGoals);
        }
    }

    @Test void specialTeamsGoalStrengthAndShootoutScoresReconcile() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        var engine = new DefaultGameEngine(params, new RngStreams(912340));
        long powerPlayGoals = 0;
        long teamPowerPlayGoals = 0;
        long playerPowerPlayGoals = 0;
        long playerPowerPlayAssists = 0;
        long eventPowerPlayAssists = 0;
        long shortHandedGoals = 0;
        long playerShortHandedGoals = 0;
        long playerShortHandedAssists = 0;
        long eventShortHandedAssists = 0;
        long shootouts = 0;
        for (int id = 1; id <= 400; id++) {
            var result = engine.simulate(new GameInput(id, 2026, LocalDate.of(2026, 10, 1).plusDays(id),
                new TeamView(1), new TeamView(2), GameMode.REGULAR_SEASON), controller(10), controller(100));
            powerPlayGoals += result.goals().stream().filter(g -> g.strength() == Strength.POWER_PLAY).count();
            shortHandedGoals += result.goals().stream().filter(g -> g.strength() == Strength.SHORT_HANDED).count();
            eventPowerPlayAssists += result.goals().stream().filter(g -> g.strength() == Strength.POWER_PLAY)
                .mapToLong(g -> (g.primaryAssistId().isPresent() ? 1 : 0) + (g.secondaryAssistId().isPresent() ? 1 : 0)).sum();
            eventShortHandedAssists += result.goals().stream().filter(g -> g.strength() == Strength.SHORT_HANDED)
                .mapToLong(g -> (g.primaryAssistId().isPresent() ? 1 : 0) + (g.secondaryAssistId().isPresent() ? 1 : 0)).sum();
            teamPowerPlayGoals += result.teamStats().stream().mapToLong(TeamGameStats::powerPlayGoals).sum();
            assertEquals(result.goals().size(), result.teamStats().stream().mapToLong(TeamGameStats::goalsFor).sum(),
                "team goals reconcile to goal events, excluding the shootout decision goal");
            playerPowerPlayGoals += result.skaterStats().stream().mapToLong(s -> s.components().powerPlayGoals()).sum();
            playerPowerPlayAssists += result.skaterStats().stream().mapToLong(s -> s.components().powerPlayAssists()).sum();
            playerShortHandedGoals += result.skaterStats().stream().mapToLong(s -> s.components().shortHandedGoals()).sum();
            playerShortHandedAssists += result.skaterStats().stream().mapToLong(s -> s.components().shortHandedAssists()).sum();
            if (result.wentToShootout()) {
                shootouts++;
                assertNotEquals(result.summary().shootoutHomeGoals(), result.summary().shootoutAwayGoals(),
                    "shootout tally includes all sudden-death rounds and has a winner");
                assertEquals(result.goals().size() + 1, result.homeGoals() + result.awayGoals(),
                    "shootout final score adds exactly one deciding goal to goal events");
                assertEquals(result.homeGoals() > result.awayGoals(),
                    result.summary().shootoutHomeGoals() > result.summary().shootoutAwayGoals());
            } else {
                assertEquals(result.goals().size(), result.homeGoals() + result.awayGoals());
            }
        }
        assertTrue(powerPlayGoals > 0 && shortHandedGoals > 0 && shootouts > 0);
        assertEquals(teamPowerPlayGoals, powerPlayGoals);
        assertEquals(teamPowerPlayGoals, playerPowerPlayGoals);
        assertEquals(eventPowerPlayAssists, playerPowerPlayAssists);
        assertEquals(shortHandedGoals, playerShortHandedGoals);
        assertEquals(eventShortHandedAssists, playerShortHandedAssists);
    }

    @Test void goalStrengthUsesManpowerBeforePowerPlayExpires() {
        assertEquals(Strength.POWER_PLAY, DefaultGameEngine.goalStrength(true, false, false));
        assertEquals(Strength.SHORT_HANDED, DefaultGameEngine.goalStrength(false, true, false));
        assertEquals(Strength.EMPTY_NET, DefaultGameEngine.goalStrength(false, false, true));
        assertEquals(Strength.EVEN_STRENGTH, DefaultGameEngine.goalStrength(false, false, false));
    }

    @Test void plusMinusExcludesPowerPlayGoals() {
        Map<Long, int[]> stats = new java.util.TreeMap<>();
        for (long playerId = 1; playerId <= 10; playerId++) stats.put(playerId, new int[17]);
        List<Long> scoring = List.of(1L, 2L, 3L, 4L, 5L);
        List<Long> defending = List.of(6L, 7L, 8L, 9L, 10L);
        DefaultGameEngine.applyPlusMinus(scoring, defending, Strength.POWER_PLAY, stats);
        assertEquals(0, stats.values().stream().mapToInt(row -> row[6]).sum());
        assertTrue(stats.values().stream().allMatch(row -> row[6] == 0));

        DefaultGameEngine.applyPlusMinus(scoring, defending, Strength.EVEN_STRENGTH, stats);
        assertEquals(0, stats.values().stream().mapToInt(row -> row[6]).sum());
        assertTrue(scoring.stream().allMatch(id -> stats.get(id)[6] == 1));
        assertTrue(defending.stream().allMatch(id -> stats.get(id)[6] == -1));
    }

    @Test void completedGameWiringRecordsPullsEmptyNetPlusMinusInjuriesAndAssists() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        boolean sawPull = false, sawEmptyNetGoal = false, sawInjury = false, sawAssist = false;
        for (int id = 1; id <= 250 && !(sawPull && sawEmptyNetGoal && sawInjury && sawAssist); id++) {
            var input = new GameInput(id, 2026, LocalDate.of(2026, 10, 1).plusDays(id),
                new TeamView(1), new TeamView(2), GameMode.REGULAR_SEASON);
            var result = new DefaultGameEngine(params, new RngStreams(8172)).simulate(input, controller(10), controller(100));
            sawPull |= result.summary().goaliePulls() > 0;
            sawInjury |= !result.summary().injuries().isEmpty();
            for (GoalEvent event : result.goals()) {
                if (event.primaryAssistId().isPresent()) {
                    long idWithAssist = event.primaryAssistId().getAsLong();
                    sawAssist |= result.skaterStats().stream().anyMatch(s -> s.playerId() == idWithAssist && s.primaryAssists() > 0);
                }
                if (event.emptyNet()) {
                    sawEmptyNetGoal = true;
                    assertTrue(result.summary().goaliePulls() > 0);
                }
            }
        }
        assertTrue(sawPull, "late trailing teams pull their goalie");
        assertTrue(sawEmptyNetGoal, "a real goalie pull can produce an empty-net goal");
        assertTrue(sawInjury, "in-game injuries are reported");
        assertTrue(sawAssist, "assist attribution is reflected in player game stats");
    }

    @Test void emptyNetGoalAppliesPlusMinusToBothActiveUnits() {
        Map<Long, int[]> stats = new java.util.TreeMap<>();
        stats.put(1L, new int[13]); stats.put(2L, new int[13]); stats.put(3L, new int[13]);
        DefaultGameEngine.applyPlusMinus(List.of(1L, 2L), List.of(3L), Strength.EMPTY_NET, stats);
        assertEquals(1, stats.get(1L)[6]);
        assertEquals(1, stats.get(2L)[6]);
        assertEquals(-1, stats.get(3L)[6]);
    }

    @Test void goalieReturnsAfterTheTrailingTeamTiesTheScore() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        var policy = new GoaliePullPolicy(params.gamePlay());
        assertTrue(policy.shouldPull(1, params.gamePlay().emptyNetPullSeconds(), false));
        assertFalse(policy.shouldPull(0, params.gamePlay().emptyNetPullSeconds(), false));
    }

    @Test @Tag("calibration") void reportsOneThousandGameLeagueMeansAgainstLoadedD2cRates() {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        var engine = new DefaultGameEngine(params, new RngStreams(92317));
        long goals = 0, shots = 0, ppGoals = 0, ppOps = 0, saves = 0, shotsAgainst = 0, otGames = 0, shootouts = 0, enGoals = 0;
        long dangerLow = 0, dangerVeryLow = 0, dangerMedium = 0, dangerHigh = 0, dangerVeryHigh = 0;
        long fToi = 0, fShifts = 0, dToi = 0, dShifts = 0, topDToi = 0, topDShifts = 0;
        long fPlayersSeen = 0, dPlayersSeen = 0, topDPlayersSeen = 0;
        List<Integer> teamShots = new java.util.ArrayList<>(), teamGoals = new java.util.ArrayList<>(), teamPpOps = new java.util.ArrayList<>();
        for (int id=1; id<=1000; id++) {
            var input = new GameInput(id, 2026, LocalDate.of(2026, 10, 1).plusDays(id % 180),
                new TeamView(1), new TeamView(2), GameMode.REGULAR_SEASON);
            var result = engine.simulate(input, controller(10), controller(100));
            goals += result.goals().size(); // regulation/OT scoring; shootout decision goal is excluded
            shots += result.summary().homeShots() + result.summary().awayShots();
            ppGoals += result.summary().powerPlayGoals(); ppOps += result.summary().powerPlayOpportunities();
            if (result.wentToOvertime()) otGames++; if (result.wentToShootout()) shootouts++;
            enGoals += result.summary().emptyNetGoals();
            for (var team : result.teamStats()) {
                teamShots.add(team.shots()); teamGoals.add(team.goalsFor()); teamPpOps.add(team.powerPlayOpportunities());
            }
            dangerVeryLow += result.summary().shotsByDangerTier().getOrDefault(DangerTier.VERY_LOW, 0);
            dangerLow += result.summary().shotsByDangerTier().getOrDefault(DangerTier.LOW, 0);
            dangerMedium += result.summary().shotsByDangerTier().getOrDefault(DangerTier.MEDIUM, 0);
            dangerHigh += result.summary().shotsByDangerTier().getOrDefault(DangerTier.HIGH, 0);
            dangerVeryHigh += result.summary().shotsByDangerTier().getOrDefault(DangerTier.VERY_HIGH, 0);
            for (var goalie : result.goalieStats()) { saves += goalie.saves(); shotsAgainst += goalie.shotsAgainst(); }
            for (var player : result.skaterStats()) if (player.shifts() > 0) {
                if ((player.playerId() >= 10 && player.playerId() < 22) || (player.playerId() >= 100 && player.playerId() < 112)) {
                    fToi += player.totalToiSeconds(); fShifts += player.shifts(); fPlayersSeen++; }
                if ((player.playerId() >= 22 && player.playerId() < 28) || (player.playerId() >= 112 && player.playerId() < 118)) {
                    dToi += player.totalToiSeconds(); dShifts += player.shifts(); dPlayersSeen++; }
                if (player.playerId() == 22 || player.playerId() == 23 || player.playerId() == 112 || player.playerId() == 113) {
                    topDToi += player.totalToiSeconds(); topDShifts += player.shifts(); topDPlayersSeen++; }
            }
        }
        double goalRate = goals / 1000.0, shotRate = shots / 1000.0, shooting = (double)goals/shots;
        double savePct = (double)saves/shotsAgainst, ppPct = (double)ppGoals/ppOps, pkPct = 1-ppPct;
        double dangerDenominator = dangerVeryLow + dangerLow + dangerMedium + dangerHigh + dangerVeryHigh;
        double[] sim = {goalRate, shotRate, shooting, savePct, ppPct, pkPct, (double)ppOps/2000,
            dangerVeryLow/dangerDenominator,dangerLow/dangerDenominator,dangerMedium/dangerDenominator,
            dangerHigh/dangerDenominator,dangerVeryHigh/dangerDenominator,
            otGames/1000.0,shootouts/1000.0,enGoals/1000.0,fToi/(double)fPlayersSeen,dToi/(double)dPlayersSeen,
            topDToi/(double)topDPlayersSeen,fToi/(double)fShifts,dToi/(double)dShifts,topDToi/(double)topDShifts};
        String[] keys = {"goals_per_game_both_teams_regulation_ot","shots_on_goal_per_game_both_teams","shooting_percentage","save_percentage",
            "pp_conversion_rate","pk_rate","pp_opportunities_per_team_per_game","danger_tier_shares/very_low","danger_tier_shares/low",
            "danger_tier_shares/medium","danger_tier_shares/high","danger_tier_shares/very_high","ot_rate","shootout_rate",
            "empty_net_goals_per_game/all","average_player_toi_seconds/F","average_player_toi_seconds/D",
            "average_player_toi_seconds/top_pair_D","mean_shift_seconds/F","mean_shift_seconds/D","mean_shift_seconds/D"};
        System.out.println("E2 1000 games (both teams; regulation/OT goals exclude the shootout decision goal):");
        for (int i=0; i<keys.length; i++) {
            var target = params.baseRates().calibrationTargets().get(keys[i]);
            System.out.printf("  %s sim=%.5f D2c=%s delta=%s%n", keys[i], sim[i],
                target == null ? "pending" : String.format("%.5f", target.central()),
                target == null ? "pending" : String.format("%+.5f", sim[i]-target.central()));
        }
        System.out.printf("  top_pair_D_mean_shift_seconds sim=%.3f D2c=%.3f%n", topDToi/(double)topDShifts,
            params.baseRates().meanShiftSeconds().get("D").central());
        printSpread("shots", teamShots, params.baseRates().calibrationTargets());
        printSpread("goals", teamGoals, params.baseRates().calibrationTargets());
        printSpread("pp_opportunities", teamPpOps, params.baseRates().calibrationTargets());
        assertTrue(goals > 0 && shots > 0);
    }

    @Test @Tag("calibration") void reportsOneThousandGameCalibrationUsingSeed42RostersAndRatings() throws Exception {
        var params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));
        Path database = Path.of(System.getProperty("repoRoot"), "data", "reports", "saves", "seed42.sqlite");
        String report = RosterCalibrationHarness.report(database, params);
        System.out.print(report);
        assertTrue(report.contains("Centering means across sampled attempts"));
        assertTrue(report.contains("spread/shots"));
        assertTrue(report.contains("goal_logit_bias"));
    }

    private static void printSpread(String metric, List<Integer> values,
            Map<String, com.hockeysim.engine.params.BaseRatesParams.RateEntry> targets) {
        List<Integer> sorted = values.stream().sorted().toList();
        double mean = values.stream().mapToDouble(Integer::doubleValue).average().orElseThrow();
        double variance = values.stream().mapToDouble(v -> (v - mean) * (v - mean)).sum() / (values.size() - 1);
        System.out.printf("  team_game_spread/%s sim_mean=%.5f D2c_mean=%.5f sim_sd=%.5f D2c_sd=%.5f sim_p05=%.5f D2c_p05=%.5f sim_p95=%.5f D2c_p95=%.5f%n",
            metric, mean, central(targets, metric, "mean"), Math.sqrt(variance), central(targets, metric, "standard_deviation"),
            quantile(sorted, .05), central(targets, metric, "p05"), quantile(sorted, .95), central(targets, metric, "p95"));
    }

    private static double central(Map<String, com.hockeysim.engine.params.BaseRatesParams.RateEntry> targets,
            String metric, String field) {
        var entry = targets.get("team_game_spread/" + metric + "/" + field);
        return entry == null ? Double.NaN : entry.central();
    }

    private static double quantile(List<Integer> sorted, double probability) {
        double position = probability * (sorted.size() - 1);
        int low = (int) Math.floor(position), high = (int) Math.ceil(position);
        return sorted.get(low) + (sorted.get(high) - sorted.get(low)) * (position - low);
    }

    private static TeamController controller(long base) {
        LineAssignment lines = new LineAssignment(List.of(List.of(base,base+1,base+2), List.of(base+3,base+4,base+5),
            List.of(base+6,base+7,base+8), List.of(base+9,base+10,base+11)),
            List.of(List.of(base+12,base+13),List.of(base+14,base+15),List.of(base+16,base+17)),base+18,base+19);
        return new TeamController() {
            public LineAssignment chooseLines(TeamView view) { return lines; }
            public CallupDecision chooseCallups(TeamView view) { return new CallupDecision(); }
            public TradeOutcome respondToTrade(TeamView view, TradeProposal p) { throw new UnsupportedOperationException(); }
            public SigningDecision chooseSignings(TeamView view) { return new SigningDecision(); }
            public DraftPickDecision chooseDraftPick(TeamView view) { return new DraftPickDecision(); }
        };
    }
}
