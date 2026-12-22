package com.hockeysim.cli;

import com.hockeysim.engine.ops.RegularSeasonRunner;
import com.hockeysim.engine.ops.PlaceholderSchedule;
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
import java.time.LocalDate;
import java.util.*;

/** Runs the temporary 84-game schedule already stored in a league save. */
final class SimulateSeasonCommand {
    private SimulateSeasonCommand() {}
    static void run(Path save, Path paramsDir) {
        Params params = ParamsLoader.load(paramsDir);
        try (var connection = Database.open(save)) {
            new MigrationRunner().migrate(connection, Migrations.ALL);
            LeagueRecord league = new SqliteLeagueRepository(connection).find()
                .orElseThrow(() -> new IllegalArgumentException("save has no league record"));
            TeamRepository teams = new SqliteTeamRepository(connection);
            ScheduleRepository schedules = new SqliteScheduleRepository(connection);
            if (schedules.findSeason(league.startSeason()).isEmpty()) {
                schedules.saveAll(PlaceholderSchedule.create(teams.findAllIds(), league.startSeason(),
                    LocalDate.of(league.startSeason(), 10, 1)));
            }
            CalibrationRosterRepository rosters = new SqliteCalibrationRosterRepository(connection);
            List<CalibrationRosterPlayer> allPlayers = rosters.findAll();
            Map<Long, com.hockeysim.engine.seam.TeamController> controllers = new TreeMap<>();
            for (long teamId : teams.findAllIds()) {
                controllers.put(teamId, new RosterTeamController(teamId, rosters.findByTeam(teamId)));
            }
            var engine = new DefaultGameEngine(params, new RngStreams(league.seed()), message -> {},
                new RosterRatingProvider(allPlayers, params.gamePlay()), sample -> {});
            var runner = new RegularSeasonRunner(schedules, engine, controllers::get,
                result -> new GameResultWriter(connection).write(result), event -> {});
            List<com.hockeysim.engine.sim.GameResult> results = runner.runSeason(league.startSeason());
            printReport(results, params, teams.findAllIds(), allPlayers, controllers);
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("season simulation failed", e);
        }
    }

    private static void printReport(List<com.hockeysim.engine.sim.GameResult> games, Params params, List<Long> teamIds,
            List<CalibrationRosterPlayer> players, Map<Long, TeamController> controllers) {
        int goals = games.stream().mapToInt(g -> g.goals().size()).sum();
        int shots = games.stream().mapToInt(g -> g.summary().homeShots() + g.summary().awayShots()).sum();
        int ppOps = games.stream().mapToInt(g -> g.summary().powerPlayOpportunities()).sum();
        int ppGoals = games.stream().mapToInt(g -> g.summary().powerPlayGoals()).sum();
        int ot = (int) games.stream().filter(com.hockeysim.engine.sim.GameResult::wentToOvertime).count();
        int so = (int) games.stream().filter(com.hockeysim.engine.sim.GameResult::wentToShootout).count();
        int en = games.stream().mapToInt(g -> g.summary().emptyNetGoals()).sum();
        int goalieShots = games.stream().flatMap(g -> g.goalieStats().stream()).mapToInt(com.hockeysim.engine.sim.GoalieGameStats::shotsAgainst).sum();
        int goalieSaves = games.stream().flatMap(g -> g.goalieStats().stream()).mapToInt(com.hockeysim.engine.sim.GoalieGameStats::saves).sum();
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
        metric(params, "empty-net goals/game", (double) en / games.size(), "empty_net_goals_per_game/all");
        Map<Long, String> positions = new HashMap<>(); players.forEach(p -> positions.put(p.playerId(), p.position()));
        Set<Long> topPair = new HashSet<>();
        for (long teamId : teamIds) topPair.addAll(controllers.get(teamId).chooseLines(new TeamView(teamId)).defensePairs().get(0));
        printIceTime(games, positions, topPair, params);
        printDangerShares(games, params);
        long otEvGoals = games.stream().flatMap(g -> g.goals().stream()).filter(com.hockeysim.engine.sim.GoalEvent::overtime)
            .filter(g -> g.strength() == com.hockeysim.engine.sim.Strength.EVEN_STRENGTH).count();
        int otSeconds = games.stream().mapToInt(g -> g.summary().overtimeSeconds()).sum();
        System.out.printf(Locale.ROOT, "3v3 OT goals/5 min %.4f; per-OT scoring rate %.4f (D2c %.5f / %.5f)%n",
            otSeconds == 0 ? 0 : otEvGoals * 300.0 / otSeconds,
            ot == 0 ? 0 : (double) games.stream().filter(g -> g.goals().stream().anyMatch(e -> e.overtime()
                && e.strength() == com.hockeysim.engine.sim.Strength.EVEN_STRENGTH)).count() / ot,
            target(params, "three_v_three_overtime/goals_per_5_minutes"), target(params, "three_v_three_overtime/scoring_rate_per_overtime"));
        System.out.println("Season result SHA-256: " + digest(games));
        Map<Long, long[]> standings = new TreeMap<>();
        teamIds.forEach(id -> standings.put(id, new long[3]));
        for (var game : games) {
            long[] home = standings.get(game.homeTeamId()), away = standings.get(game.awayTeamId());
            if (game.homeGoals() > game.awayGoals()) { home[0] += 2; home[1]++; away[2]++; }
            else { away[0] += 2; away[1]++; if (game.wentToOvertime()) home[0]++; else home[2]++; }
        }
        var sorted = standings.entrySet().stream().sorted(Comparator.<Map.Entry<Long,long[]>>comparingLong(e -> e.getValue()[0]).reversed().thenComparingLong(Map.Entry::getKey)).toList();
        System.out.printf("Standings points range %d-%d%n", sorted.get(sorted.size()-1).getValue()[0], sorted.get(0).getValue()[0]);
        System.out.println("Standings (teamId points W L/OTL): " + sorted.stream().map(e -> e.getKey()+" "+e.getValue()[0]+" "+e.getValue()[1]+"/"+e.getValue()[2]).toList());
        printLeaders(games);
    }

    private static void printIceTime(List<com.hockeysim.engine.sim.GameResult> games, Map<Long, String> positions,
            Set<Long> topPair, Params params) {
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
            System.out.printf(Locale.ROOT, "%s average player TOI %.1f sec (D2c %.3f); mean shift %.2f sec (D2c %.5f)%n",
                label, averageToi, target(params, "average_player_toi_seconds/" + targetKey),
                shiftLength, target(params, "mean_shift_seconds/" + shiftTargetKey));
        }
    }
    private static void printDangerShares(List<com.hockeysim.engine.sim.GameResult> games, Params params) {
        Map<String, Long> totals = new TreeMap<>(); long count = 0;
        for (var game : games) for (var tier : game.summary().shotsByDangerTier().entrySet()) {
            totals.merge(tier.getKey().name().toLowerCase(Locale.ROOT), (long) tier.getValue(), Long::sum); count += tier.getValue();
        }
        final long totalCount = count;
        System.out.println("Danger-tier shares (sim / D2c): " + totals.entrySet().stream().map(e -> e.getKey()+" "+
            String.format(Locale.ROOT, "%.4f / %.5f", totalCount == 0 ? 0 : (double)e.getValue()/totalCount,
                target(params, "danger_tier_shares/"+e.getKey()))).toList());
    }

    private static void metric(Params params, String name, double value, String targetKey) {
        double target = target(params, targetKey);
        System.out.printf(Locale.ROOT, "%-46s sim %.5f target %.5f delta %+.5f%n", name, value, target, value-target);
    }
    private static double target(Params params, String key) {
        var entry = params.baseRates().calibrationTargets().get(key);
        return entry == null ? Double.NaN : entry.central();
    }
    private static String digest(List<com.hockeysim.engine.sim.GameResult> games) {
        try {
            var md = java.security.MessageDigest.getInstance("SHA-256");
            for (var g : games.stream().sorted(Comparator.comparingLong(com.hockeysim.engine.sim.GameResult::gameId)).toList()) {
                String line = g.gameId()+"|"+g.homeGoals()+"|"+g.awayGoals()+"|"+g.wentToOvertime()+"|"+g.wentToShootout()+"|"+
                    g.goals().stream().map(e -> e.period()+":"+e.secondsRemaining()+":"+e.scoringTeamId()+":"+e.scorerId()+":"+e.strength()).toList()+"|"+
                    g.skaterStats().stream().sorted(Comparator.comparingLong(com.hockeysim.engine.sim.SkaterGameStats::playerId))
                        .map(s -> s.playerId()+":"+s.goals()+":"+s.primaryAssists()+":"+s.secondaryAssists()+":"+s.shots()+":"+s.plusMinus()).toList()+"\n";
                md.update(line.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            return java.util.HexFormat.of().formatHex(md.digest());
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    private static void printLeaders(List<com.hockeysim.engine.sim.GameResult> games) {
        record Leader(long id, int goals, int assists) { int points() { return goals + assists; } }
        Map<Long, int[]> skaters = new TreeMap<>();
        Map<Long, int[]> goalies = new TreeMap<>();
        for (var game : games) {
            for (var s : game.skaterStats()) { int[] a = skaters.computeIfAbsent(s.playerId(), ignored -> new int[3]); a[0] += s.goals(); a[1] += s.primaryAssists(); a[1] += s.secondaryAssists(); }
            for (var g : game.goalieStats()) { int[] a = goalies.computeIfAbsent(g.playerId(), ignored -> new int[4]); a[0]++; a[1] += g.saves(); a[2] += g.shotsAgainst(); }
        }
        var leaders = skaters.entrySet().stream().map(e -> new Leader(e.getKey(), e.getValue()[0], e.getValue()[1])).toList();
        System.out.println("Top 10 goals: " + leaders.stream().sorted(Comparator.comparingInt(Leader::goals).reversed().thenComparingLong(Leader::id)).limit(10).toList());
        System.out.println("Top 10 points: " + leaders.stream().sorted(Comparator.comparingInt(Leader::points).reversed().thenComparingLong(Leader::id)).limit(10).toList());
        System.out.println("Top 5 goalies by SV% (min 25 GP): " + goalies.entrySet().stream().filter(e -> e.getValue()[0] >= 25 && e.getValue()[2] > 0)
            .sorted(Comparator.<Map.Entry<Long,int[]>>comparingDouble(e -> (double)e.getValue()[1]/e.getValue()[2]).reversed().thenComparingLong(Map.Entry::getKey))
            .limit(5).map(e -> e.getKey()+" GP="+e.getValue()[0]+" SV%="+String.format(Locale.ROOT,"%.4f",(double)e.getValue()[1]/e.getValue()[2])).toList());
    }
}
