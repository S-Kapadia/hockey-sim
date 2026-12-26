package com.hockeysim.engine.ops;

import com.hockeysim.engine.model.RosterStatus;
import com.hockeysim.engine.storage.*;
import java.time.LocalDate;
import java.util.*;

/** Checks persisted season structure without writing or repairing save state. */
public final class SeasonHealthService {
    public SeasonHealthReport inspect(int season, TeamRepository teams, ScheduleRepository schedules,
            GameRepository games, SeasonStatsService statsService, RosterSlotRepository roster,
            InjuredReserveRepository ir, FreeAgentRepository freeAgents, PlayoffRepository playoffs,
            DailyRosterHistoryRepository rosterHistory, LocalDate seasonStart, LocalDate regularEnd) {
        List<Long> teamIds = teams.findAllIds().stream().sorted().toList();
        List<ScheduleGameRecord> regularSchedule = schedules.findSeasonByPhase(season, "REGULAR_SEASON");
        List<ScheduleGameRecord> playoffSchedule = schedules.findSeasonByPhase(season, "PLAYOFF");
        List<GameRecord> regularGames = games.findSeasonByPhase(season, "REGULAR_SEASON");
        List<GameRecord> playoffGames = games.findSeasonByPhase(season, "PLAYOFF");
        List<PlayoffSeriesRecord> series = playoffs.findSeason(season);
        SeasonStatsReport stats = statsService.reconcile(season);
        List<GoalieStartRecord> starts = games.findGoalieStarts(season, seasonStart, regularEnd.plusDays(1));
        List<InjuryRecord> injuries = games.findInjuries(season);
        List<String> warnings = games.findShortLineups(season).stream()
            .map(lineup -> "short lineup: team " + lineup.teamId() + " on " + lineup.date() + " dressed "
                + lineup.skaters() + " skaters and " + lineup.goalies() + " goalies")
            .toList();
        List<InjuredReserveRecord> activeIr = ir.findAll();
        Map<Long, Integer> emergency = freeAgents.countEmergencySigningsByTeam(season);
        Map<Long, Integer> irPlacementsByTeam = new TreeMap<>();
        Map<Long, Integer> activeIrByTeam = new TreeMap<>();
        injuries.stream().filter(injury -> injury.durationDays() >= 7)
            .forEach(injury -> irPlacementsByTeam.merge(injury.teamId(), 1, Integer::sum));
        activeIr.forEach(record -> activeIrByTeam.merge(record.teamId(), 1, Integer::sum));
        teamIds.forEach(teamId -> irPlacementsByTeam.putIfAbsent(teamId, 0));
        teamIds.forEach(teamId -> activeIrByTeam.putIfAbsent(teamId, 0));
        List<TeamStanding> standings = new StandingsService().compute(teamIds, regularGames);
        List<SeasonHealthReport.Check> checks = new ArrayList<>();
        checks.add(check("regular_schedule_count", regularSchedule.size() == 1344, regularSchedule.size() + "/1344 games"));
        Map<Long, int[]> appearances = new TreeMap<>();
        for (long id : teamIds) appearances.put(id, new int[2]);
        regularSchedule.forEach(g -> { appearances.get(g.homeTeamId())[0]++; appearances.get(g.awayTeamId())[0]++; appearances.get(g.homeTeamId())[1]++; });
        boolean scheduleBalanced = teamIds.size() == 32 && appearances.values().stream().allMatch(a -> a[0] == 84);
        checks.add(check("team_schedule_balance", scheduleBalanced, "teams=" + teamIds.size() + ", games per team=84"));
        checks.add(check("regular_results_complete", regularGames.size() == regularSchedule.size(), regularGames.size() + "/" + regularSchedule.size() + " results"));
        Map<String, Integer> occupancy = new HashMap<>();
        boolean datesValid = regularSchedule.stream().allMatch(g -> !g.date().isBefore(seasonStart) && !g.date().isAfter(regularEnd))
            && playoffSchedule.stream().allMatch(g -> g.date().isAfter(regularEnd));
        boolean noDoubleheaders = regularSchedule.stream().allMatch(g -> occupancy.merge(g.date() + "/" + g.homeTeamId(), 1, Integer::sum) == 1
            && occupancy.merge(g.date() + "/" + g.awayTeamId(), 1, Integer::sum) == 1);
        checks.add(check("schedule_timing", datesValid && noDoubleheaders, "window=" + datesValid + ", no_doubleheaders=" + noDoubleheaders));
        SeasonStatsTotals totals = stats.totals();
        checks.add(check("scoring_stat_reconciliation", stats.reconciled(), "game_goals=" + totals.gameGoals()
            + ", shootout_games=" + totals.shootoutGames() + ", normal_goal_lines=" + totals.teamGoalsFor()
            + ", team_ga=" + totals.teamGoalsAgainst() + ", skater_goals=" + totals.skaterGoals()
            + ", goal_events=" + totals.goalEvents() + ", team=" + stats.teamGoalsReconcile()
            + ", skater=" + stats.skaterGoalsReconcile() + ", goalie=" + stats.goalieDecisionsReconcile()));
        ScoringAuditTotals scoringAudit = statsService.scoringAudit(season);
        boolean specialTeamsReconcile = scoringAudit.teamPowerPlayGoals() == scoringAudit.eventPowerPlayGoals()
            && scoringAudit.eventPowerPlayGoals() == scoringAudit.playerPowerPlayGoals()
            && scoringAudit.eventPowerPlayAssists() == scoringAudit.playerPowerPlayAssists()
            && scoringAudit.eventShortHandedGoals() == scoringAudit.playerShortHandedGoals()
            && scoringAudit.eventShortHandedAssists() == scoringAudit.playerShortHandedAssists();
        checks.add(check("special_teams_goal_reconciliation", specialTeamsReconcile,
            "PP team/event/player=" + scoringAudit.teamPowerPlayGoals() + "/" + scoringAudit.eventPowerPlayGoals()
                + "/" + scoringAudit.playerPowerPlayGoals() + ", PP assists event/player="
                + scoringAudit.eventPowerPlayAssists() + "/" + scoringAudit.playerPowerPlayAssists()
                + ", SH goals event/player=" + scoringAudit.eventShortHandedGoals() + "/"
                + scoringAudit.playerShortHandedGoals() + ", SH assists event/player="
                + scoringAudit.eventShortHandedAssists() + "/" + scoringAudit.playerShortHandedAssists()));
        long shootoutScoreMismatches = 0;
        long tiedShootoutTallies = 0;
        for (GameRecord game : java.util.stream.Stream.concat(regularGames.stream(), playoffGames.stream()).toList()) {
            long eventGoals = games.findGoalEvents(game.id()).size();
            if (game.homeGoals() + game.awayGoals() != eventGoals + (game.wentToShootout() ? 1 : 0)) {
                shootoutScoreMismatches++;
            }
            if (game.wentToShootout() && game.shootoutHomeGoals() == game.shootoutAwayGoals()) tiedShootoutTallies++;
        }
        checks.add(check("shootout_final_score_reconciliation", shootoutScoreMismatches == 0 && tiedShootoutTallies == 0,
            "final_score_mismatches=" + shootoutScoreMismatches + ", tied_tallies=" + tiedShootoutTallies));
        boolean rosterHealthy = true;
        int activeRoster = 0;
        Map<Long, RosterSlotRecord> slotsByPlayer = new HashMap<>();
        Map<Long, Integer> activeByTeam = new TreeMap<>();
        Map<Long, Set<Long>> activeTeamsByPlayer = new TreeMap<>();
        for (RosterSlotRecord slot : roster.findAll()) {
            slotsByPlayer.put(slot.playerId(), slot);
            if (slot.status() == RosterStatus.ACTIVE) {
                activeByTeam.merge(slot.teamId(), 1, Integer::sum);
                activeTeamsByPlayer.computeIfAbsent(slot.playerId(), ignored -> new TreeSet<>()).add(slot.teamId());
            }
        }
        activeRoster = activeByTeam.values().stream().mapToInt(Integer::intValue).sum();
        if (teamIds.stream().anyMatch(teamId -> activeByTeam.getOrDefault(teamId, 0) > 23)) rosterHealthy = false;
        for (InjuredReserveRecord record : activeIr) {
            RosterSlotRecord slot = slotsByPlayer.get(record.playerId());
            if (slot == null || slot.teamId() != record.teamId() || slot.status() != RosterStatus.RESERVE) rosterHealthy = false;
        }
        checks.add(check("roster_and_ir", rosterHealthy, "active_slots=" + activeRoster + ", active_ir=" + activeIr.size()));
        Map<Long, Set<Long>> duplicateActivePlayers = new TreeMap<>();
        activeTeamsByPlayer.forEach((playerId, playerTeams) -> {
            if (playerTeams.size() > 1) duplicateActivePlayers.put(playerId, playerTeams);
        });
        checks.add(check("active_players_have_one_team", duplicateActivePlayers.isEmpty(),
            duplicateActivePlayers.isEmpty() ? "no duplicate active players" : duplicateActivePlayers.toString()));
        List<RosterCountPeak> dailyRosterPeaks = rosterHistory.findPeaks(season);
        List<RosterCountPeak> dailyRosterSnapshots = rosterHistory.findAll(season);
        int maxActiveRoster = dailyRosterPeaks.stream().mapToInt(RosterCountPeak::activeCount).max().orElse(0);
        RosterCountPeak maxPeak = dailyRosterPeaks.stream().max(Comparator.comparingInt(RosterCountPeak::activeCount)
            .thenComparingLong(peak -> -peak.teamId())).orElse(null);
        Map<LocalDate, Set<Long>> preGameTeamsByDate = new TreeMap<>();
        dailyRosterSnapshots.stream().filter(snapshot -> snapshot.operationPoint().equals("PRE_GAME")
                && !snapshot.date().isBefore(seasonStart))
            .forEach(snapshot -> preGameTeamsByDate.computeIfAbsent(snapshot.date(), ignored -> new TreeSet<>()).add(snapshot.teamId()));
        LocalDate lastDailyDate = preGameTeamsByDate.keySet().stream().max(Comparator.naturalOrder()).orElse(null);
        long expectedDailyDates = lastDailyDate == null || lastDailyDate.isBefore(seasonStart) ? 0
            : java.time.temporal.ChronoUnit.DAYS.between(seasonStart, lastDailyDate) + 1;
        boolean allDailyDatesRecorded = expectedDailyDates > 0 && preGameTeamsByDate.size() == expectedDailyDates
            && preGameTeamsByDate.values().stream().allMatch(ids -> ids.equals(new TreeSet<>(teamIds)));
        boolean dailyRosterHealthy = dailyRosterPeaks.size() == teamIds.size() && allDailyDatesRecorded
            && dailyRosterSnapshots.stream().allMatch(snapshot ->
                snapshot.activeCount() <= DailyRosterOperations.ACTIVE_ROSTER_LIMIT);
        String dailyRosterDetails = dailyRosterPeaks.size() + "/" + teamIds.size() + " teams, max_active=" + maxActiveRoster
            + (maxPeak == null ? "" : " team=" + maxPeak.teamId() + " date=" + maxPeak.date() + " at=" + maxPeak.operationPoint())
            + ", daily_pre_game_dates=" + preGameTeamsByDate.size() + "/" + expectedDailyDates
            + ", limit=" + DailyRosterOperations.ACTIVE_ROSTER_LIMIT;
        checks.add(check("active_roster_daily_limit", dailyRosterHealthy, dailyRosterDetails));
        List<RosterCountPeak> seasonEndSnapshots = dailyRosterSnapshots.stream()
            .filter(snapshot -> snapshot.operationPoint().equals("SEASON_END")).toList();
        boolean seasonEndRosterHealthy = seasonEndSnapshots.size() == teamIds.size()
            && seasonEndSnapshots.stream().map(RosterCountPeak::teamId).collect(java.util.stream.Collectors.toSet())
                .equals(new java.util.HashSet<>(teamIds))
            && seasonEndSnapshots.stream().allMatch(snapshot -> snapshot.activeCount() <= DailyRosterOperations.ACTIVE_ROSTER_LIMIT);
        checks.add(check("active_roster_season_end", seasonEndRosterHealthy,
            seasonEndSnapshots.size() + "/" + teamIds.size() + " teams, max_active="
                + seasonEndSnapshots.stream().mapToInt(RosterCountPeak::activeCount).max().orElse(0)));
        checks.add(check("emergency_and_ir_season_end_cleanup",
            freeAgents.findActiveEmergencySignings(season).isEmpty() && activeIr.isEmpty(),
            "active_emergency=" + freeAgents.findActiveEmergencySignings(season).size() + ", active_ir=" + activeIr.size()));
        List<JerseyConflict> jerseyConflicts = roster.findActiveJerseyConflicts();
        checks.add(check("active_jersey_numbers_unique", jerseyConflicts.isEmpty(),
            jerseyConflicts.isEmpty() ? "no conflicts" : jerseyConflicts.toString()));
        checks.add(check("goalie_workload_rows", starts.size() == regularGames.size() * 2, starts.size() + " starts for " + regularGames.size() + " regular games"));
        checks.add(check("playoff_completion", series.size() == 15 && series.stream().allMatch(PlayoffSeriesRecord::complete)
            && playoffGames.size() == playoffSchedule.size(), "series=" + series.stream().filter(PlayoffSeriesRecord::complete).count() + "/" + series.size()
            + ", games=" + playoffGames.size() + "/" + playoffSchedule.size()));
        int emergencyCount = emergency.values().stream().mapToInt(Integer::intValue).sum();
        List<GoalieSeasonLeaderRecord> topGoalies = games.findTopGoalieSeasonLeaders(season, 32);
        int goalieStarts = starts.size();
        Map<Long, Integer> startsByPlayer = new TreeMap<>();
        Map<Long, Integer> startsByTeam = new TreeMap<>();
        starts.forEach(start -> {
            startsByPlayer.merge(start.playerId(), 1, Integer::sum);
            startsByTeam.merge(start.teamId(), 1, Integer::sum);
        });
        checks.add(check("goalie_starts_per_team", teamIds.stream().allMatch(id -> startsByTeam.getOrDefault(id, 0) == 84),
            "teams=" + startsByTeam.size() + ", starts per team=84"));
        List<Integer> topGoalieStarts = startsByPlayer.values().stream().sorted(Comparator.reverseOrder()).limit(10)
            .sorted().toList();
        int minTopStarts = topGoalieStarts.stream().mapToInt(Integer::intValue).min().orElse(0);
        int maxTopStarts = topGoalieStarts.stream().mapToInt(Integer::intValue).max().orElse(0);
        checks.add(check("goalie_top_starter_target", topGoalieStarts.size() == 10
            && minTopStarts >= 55 && maxTopStarts <= 65,
            "top-10 goalie starts range=" + minTopStarts + "-" + maxTopStarts + ", target=55-65"));
        return new SeasonHealthReport(season, checks, standings, series, startsByPlayer, startsByTeam,
            regularGames.size(), playoffGames.size(),
            (int) series.stream().filter(PlayoffSeriesRecord::complete).count(), series.size(), injuries.size(),
            injuries.stream().filter(injury -> injury.durationDays() >= 7).toList().size(), activeIr.size(),
            emergencyCount, goalieStarts, irPlacementsByTeam, activeIrByTeam, topGoalies, warnings);
    }
    private static SeasonHealthReport.Check check(String name, boolean passed, String details) {
        return new SeasonHealthReport.Check(name, passed, details);
    }
}
