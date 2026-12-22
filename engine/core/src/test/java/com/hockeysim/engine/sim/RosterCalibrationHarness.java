package com.hockeysim.engine.sim;

import com.hockeysim.engine.model.Position;
import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.rng.RngStreams;
import com.hockeysim.engine.rng.Subsystem;
import com.hockeysim.engine.seam.*;
import com.hockeysim.engine.storage.*;
import com.hockeysim.engine.sim.shots.DangerTier;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.*;

/** Seeded 1,000-game report over seed42 generated teams, rosters, and ratings. */
final class RosterCalibrationHarness {
    private static final int GAMES = 1_000;
    private final Map<Long, CalibrationRosterPlayer> players;
    private final Map<Long, LineAssignment> lines;
    private final List<Long> teams;
    private final GameRatingProvider ratingProvider;

    private RosterCalibrationHarness(Path database, Params params) throws SQLException {
        try (var connection = Database.open(database)) {
            CalibrationRosterRepository rosterRepository = new SqliteCalibrationRosterRepository(connection);
            TeamRepository teamRepository = new SqliteTeamRepository(connection);
            List<CalibrationRosterPlayer> roster = rosterRepository.findAll();
            players = new TreeMap<>();
            roster.forEach(player -> players.put(player.playerId(), player));
            teams = teamRepository.findAllIds();
            Map<Long, LineAssignment> assignments = new TreeMap<>();
            for (long teamId : teams) assignments.put(teamId, buildLines(rosterRepository.findByTeam(teamId)));
            lines = Map.copyOf(assignments);
        }
        ratingProvider = ratings(players.values(), params);
    }

    static String report(Path database, Params params) throws SQLException {
        return new RosterCalibrationHarness(database, params).run(params);
    }

    private String run(Params params) {
        List<ShotCenteringSample> center = new ArrayList<>();
        var engine = new DefaultGameEngine(params, new RngStreams(420042), message -> {}, ratingProvider, center::add);
        Map<Long, TeamController> controllers = new TreeMap<>();
        lines.forEach((teamId, assignment) -> controllers.put(teamId, controller(assignment)));
        List<Long> teamIds = teams.stream().sorted().toList();
        List<Integer> shotsByTeamGame = new ArrayList<>(), goalsByTeamGame = new ArrayList<>(), ppByTeamGame = new ArrayList<>();
        long goals = 0, shots = 0, ppGoals = 0, ppOps = 0, saves = 0, shotsAgainst = 0, ot = 0, so = 0, en = 0;
        long overtimeGoals = 0, overtimeSeconds = 0;
        long[] tiers = new long[DangerTier.values().length];
        long fToi = 0, fShifts = 0, fN = 0, dToi = 0, dShifts = 0, dN = 0, topToi = 0, topShifts = 0, topN = 0;
        RngStreams pairingRandom = new RngStreams(42);
        for (int gameId = 1; gameId <= GAMES; gameId++) {
            var pair = pairingRandom.game(2026, gameId).stream(Subsystem.SCHEDULE, "roster-calibration-pairing");
            int h = pair.nextInt(teamIds.size()), a = pair.nextInt(teamIds.size() - 1);
            if (a >= h) a++;
            long home = teamIds.get(h), away = teamIds.get(a);
            var input = new GameInput(gameId, 2026, LocalDate.of(2026, 10, 1).plusDays(gameId % 180),
                new TeamView(home), new TeamView(away), GameMode.REGULAR_SEASON);
            GameResult result = engine.simulate(input, controllers.get(home), controllers.get(away));
            goals += result.goals().size(); shots += result.summary().homeShots() + result.summary().awayShots();
            ppGoals += result.summary().powerPlayGoals(); ppOps += result.summary().powerPlayOpportunities();
            if (result.wentToOvertime()) ot++; if (result.wentToShootout()) so++;
            overtimeGoals += result.goals().stream().filter(GoalEvent::overtime)
                .filter(goal -> goal.strength() == Strength.EVEN_STRENGTH).count();
            overtimeSeconds += result.summary().overtimeSeconds();
            en += result.summary().emptyNetGoals();
            for (var tier : DangerTier.values()) tiers[tier.ordinal()] += result.summary().shotsByDangerTier().getOrDefault(tier, 0);
            for (var team : result.teamStats()) {
                shotsByTeamGame.add(team.shots()); goalsByTeamGame.add(team.goalsFor()); ppByTeamGame.add(team.powerPlayOpportunities());
            }
            for (var goalie : result.goalieStats()) { saves += goalie.saves(); shotsAgainst += goalie.shotsAgainst(); }
            for (var stat : result.skaterStats()) if (stat.shifts() > 0) {
                CalibrationRosterPlayer p = players.get(stat.playerId());
                if (p == null || Position.normalize(p.position()).group() == com.hockeysim.engine.model.PlayerGroup.GOALIE) continue;
                if (Position.normalize(p.position()).group() == com.hockeysim.engine.model.PlayerGroup.FORWARD) {
                    fToi += stat.totalToiSeconds(); fShifts += stat.shifts(); fN++;
                } else {
                    dToi += stat.totalToiSeconds(); dShifts += stat.shifts(); dN++;
                    if (isTopPair(p)) { topToi += stat.totalToiSeconds(); topShifts += stat.shifts(); topN++; }
                }
            }
        }
        StringBuilder out = new StringBuilder("Roster-backed E2 calibration (seed42.sqlite; OVR-ranked 4 forward lines/3 D pairs; random distinct team pairings):\n");
        out.append("Centering means across sampled attempts: shooter rating-ref=").append(mean(center, 0))
            .append(", goalie-zone rating-ref=").append(mean(center, 1)).append(", defence term-ref=").append(mean(center, 2)).append('\n');
        out.append("References used: shooter=").append(ratingProvider.shooterReference()).append(", goalie-zone=")
            .append(ratingProvider.goalieReference()).append(", defence=").append(ratingProvider.defenceReference())
            .append("; goal_logit_bias=").append(params.gamePlay().goalLogitBias()).append('\n');
        out.append(String.format(Locale.ROOT,
            "Centering reference proposals (current ref + observed mean): shooter=%.3f, goalie-zone=%.3f, defence=%.3f%n",
            ratingProvider.shooterReference() + mean(center, 0), ratingProvider.goalieReference() + mean(center, 1),
            ratingProvider.defenceReference() + mean(center, 2)));
        var shootingTarget = params.baseRates().calibrationTargets().get("shooting_percentage");
        double currentShooting = (double) goals / shots;
        double proposedBias = params.gamePlay().goalLogitBias();
        if (shootingTarget != null && shootingTarget.central() > 0 && shootingTarget.central() < 1 && currentShooting > 0 && currentShooting < 1) {
            proposedBias += Math.log(shootingTarget.central() / (1 - shootingTarget.central()))
                - Math.log(currentShooting / (1 - currentShooting));
        }
        out.append(String.format(Locale.ROOT, "Approximate global goal_logit_bias proposal toward D2c shooting%%: %.4f (report only)%n", proposedBias));
        out.append("Calibration means (1,000 games; goals both teams, regulation/OT, shootout winner excluded):\n");
        metric(out, params, "goals_per_game_both_teams_regulation_ot", goals / 1000.0);
        metric(out, params, "shots_on_goal_per_game_both_teams", shots / 1000.0);
        metric(out, params, "shooting_percentage", (double) goals / shots);
        metric(out, params, "save_percentage", (double) saves / shotsAgainst);
        metric(out, params, "pp_conversion_rate", (double) ppGoals / ppOps);
        metric(out, params, "pk_rate", 1 - (double) ppGoals / ppOps);
        metric(out, params, "pp_opportunities_per_team_per_game", (double) ppOps / (2 * GAMES));
        metric(out, params, "ot_rate", ot / (double) GAMES); metric(out, params, "shootout_rate", so / (double) GAMES);
        metric(out, params, "empty_net_goals_per_game/all", en / (double) GAMES);
        metric(out, params, "three_v_three_overtime/goals_per_5_minutes",
            overtimeSeconds == 0 ? 0 : overtimeGoals * 300.0 / overtimeSeconds);
        metric(out, params, "three_v_three_overtime/scoring_rate_per_overtime", ot == 0 ? 0 : (double) overtimeGoals / ot);
        out.append("Danger-tier shares:");
        long dangerTotal = Arrays.stream(tiers).sum();
        for (DangerTier tier : DangerTier.values()) metric(out, params, "danger_tier_shares/" + tier.name().toLowerCase(Locale.ROOT),
            (double) tiers[tier.ordinal()] / dangerTotal);
        metric(out, params, "average_player_toi_seconds/F", (double) fToi / fN);
        metric(out, params, "average_player_toi_seconds/D", (double) dToi / dN);
        metric(out, params, "average_player_toi_seconds/top_pair_D", (double) topToi / topN);
        metric(out, params, "mean_shift_seconds/F", (double) fToi / fShifts);
        metric(out, params, "mean_shift_seconds/D", (double) dToi / dShifts);
        metric(out, params, "mean_shift_seconds/D", (double) topToi / topShifts);
        spread(out, params, "shots", shotsByTeamGame); spread(out, params, "goals", goalsByTeamGame);
        spread(out, params, "pp_opportunities", ppByTeamGame);
        return out.toString();
    }

    private boolean isTopPair(CalibrationRosterPlayer player) {
        LineAssignment assignment = lines.get(player.teamId());
        return assignment.defensePairs().get(0).contains(player.playerId());
    }

    private static double mean(List<ShotCenteringSample> samples, int field) {
        return samples.stream().mapToDouble(sample -> switch (field) {
            case 0 -> sample.shooterDelta(); case 1 -> sample.goalieZoneDelta(); default -> sample.defenceDelta();
        }).average().orElse(Double.NaN);
    }

    private static void metric(StringBuilder out, Params params, String key, double sim) {
        var target = params.baseRates().calibrationTargets().get(key);
        out.append(String.format(Locale.ROOT, "  %s sim=%.5f D2c=%s delta=%s%n", key, sim,
            target == null ? "pending" : String.format(Locale.ROOT, "%.5f", target.central()),
            target == null ? "pending" : String.format(Locale.ROOT, "%+.5f", sim - target.central())));
    }

    private static void spread(StringBuilder out, Params params, String metric, List<Integer> values) {
        List<Integer> sorted = values.stream().sorted().toList();
        double mean = values.stream().mapToDouble(Integer::doubleValue).average().orElseThrow();
        double sd = Math.sqrt(values.stream().mapToDouble(value -> (value - mean) * (value - mean)).sum() / (values.size() - 1));
        out.append(String.format(Locale.ROOT, "  spread/%s sim(mean %.3f, sd %.3f, p05 %.3f, p95 %.3f) D2c(mean %.3f, sd %.3f, p05 %.3f, p95 %.3f)%n",
            metric, mean, sd, quantile(sorted, .05), quantile(sorted, .95), central(params, metric, "mean"),
            central(params, metric, "standard_deviation"), central(params, metric, "p05"), central(params, metric, "p95")));
    }

    private static double central(Params params, String metric, String field) {
        var value = params.baseRates().calibrationTargets().get("team_game_spread/" + metric + "/" + field);
        return value == null ? Double.NaN : value.central();
    }

    private static double quantile(List<Integer> sorted, double p) {
        double index = p * (sorted.size() - 1); int low = (int) index, high = (int) Math.ceil(index);
        return sorted.get(low) + (sorted.get(high) - sorted.get(low)) * (index - low);
    }

    private static LineAssignment buildLines(List<CalibrationRosterPlayer> roster) {
        Comparator<CalibrationRosterPlayer> bestFirst = Comparator.comparingInt(CalibrationRosterPlayer::ovr).reversed()
            .thenComparingLong(CalibrationRosterPlayer::playerId);
        List<Long> forwards = roster.stream().filter(p -> Position.normalize(p.position()).group() == com.hockeysim.engine.model.PlayerGroup.FORWARD)
            .sorted(bestFirst).limit(12).map(CalibrationRosterPlayer::playerId).toList();
        List<Long> defense = roster.stream().filter(p -> Position.normalize(p.position()) == Position.D)
            .sorted(bestFirst).limit(6).map(CalibrationRosterPlayer::playerId).toList();
        List<Long> goalies = roster.stream().filter(p -> Position.normalize(p.position()) == Position.G)
            .sorted(bestFirst).limit(2).map(CalibrationRosterPlayer::playerId).toList();
        if (forwards.size() != 12 || defense.size() != 6 || goalies.size() != 2)
            throw new IllegalStateException("roster does not contain 12 forwards, six defencemen, and two goalies");
        List<List<Long>> fLines = new ArrayList<>(), dPairs = new ArrayList<>();
        for (int i = 0; i < 12; i += 3) fLines.add(forwards.subList(i, i + 3));
        for (int i = 0; i < 6; i += 2) dPairs.add(defense.subList(i, i + 2));
        return new LineAssignment(fLines, dPairs, goalies.get(0), goalies.get(1));
    }

    private static GameRatingProvider ratings(Collection<CalibrationRosterPlayer> players, Params params) {
        List<CalibrationRosterPlayer> all = players.stream().toList();
        double shotGenRef = avg(all, p -> Position.normalize(p.position()).group() != com.hockeysim.engine.model.PlayerGroup.GOALIE, CalibrationRosterPlayer::shotGeneration);
        double shooterRef = params.gamePlay().shooterRatingReference();
        double defenceRef = params.gamePlay().defenceRatingReference();
        double goalieRef = params.gamePlay().goalieZoneRatingReference();
        Map<Long, CalibrationRosterPlayer> byId = new TreeMap<>(); all.forEach(p -> byId.put(p.playerId(), p));
        return new GameRatingProvider() {
            public double shotGeneration(long id) { return byId.get(id).shotGeneration(); }
            public double shooterRating(long id) { return byId.get(id).wristShotAccuracy(); }
            public double goalieZoneRating(long id, DangerTier tier) { return byId.get(id).goalieZoneAverage(); }
            public double defensiveRating(long id) { return byId.get(id).defensiveRating(); }
            public double shotGenerationReference() { return shotGenRef; }
            public double shooterReference() { return shooterRef; }
            public double goalieReference() { return goalieRef; }
            public double defenceReference() { return defenceRef; }
        };
    }

    private static double avg(List<CalibrationRosterPlayer> players,
            java.util.function.Predicate<CalibrationRosterPlayer> filter,
            java.util.function.ToDoubleFunction<CalibrationRosterPlayer> value) {
        return players.stream().filter(filter).mapToDouble(value).average().orElse(70);
    }

    private static TeamController controller(LineAssignment assignment) {
        return new TeamController() {
            public LineAssignment chooseLines(TeamView view) { return assignment; }
            public CallupDecision chooseCallups(TeamView view) { return new CallupDecision(); }
            public TradeOutcome respondToTrade(TeamView view, TradeProposal proposal) { throw new UnsupportedOperationException(); }
            public SigningDecision chooseSignings(TeamView view) { return new SigningDecision(); }
            public DraftPickDecision chooseDraftPick(TeamView view) { return new DraftPickDecision(); }
        };
    }
}
