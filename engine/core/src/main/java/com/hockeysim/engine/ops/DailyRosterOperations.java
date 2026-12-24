package com.hockeysim.engine.ops;

import com.hockeysim.engine.model.RosterStatus;
import com.hockeysim.engine.seam.TeamController;
import com.hockeysim.engine.storage.*;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.*;

/** Applies a date's persisted roster transitions before games and injuries/signings after games. */
public final class DailyRosterOperations {
    public static final int ACTIVE_ROSTER_LIMIT = 23;
    private final Connection connection;
    private final int season;
    private final List<Long> teamIds;
    private final GameRepository games;
    private final RosterSlotRepository rosterSlots;
    private final CalibrationRosterRepository rosters;
    private final FreeAgentRepository freeAgents;
    private final InjuredReserveRepository injuredReserve;

    public DailyRosterOperations(Connection connection, int season, List<Long> teamIds) {
        this.connection = connection; this.season = season; this.teamIds = teamIds.stream().sorted().toList();
        this.games = new SqliteGameRepository(connection);
        this.rosterSlots = new SqliteRosterSlotRepository(connection);
        this.rosters = new SqliteCalibrationRosterRepository(connection);
        this.freeAgents = new SqliteFreeAgentRepository(connection);
        this.injuredReserve = new SqliteInjuredReserveRepository(connection);
    }

    public Map<Long, TeamController> beforeGames(LocalDate date) {
        returnDatePlayers(date);
        List<InjuryRecord> injuries = games.findInjuries(season).stream().filter(i -> i.date().isBefore(date)).toList();
        Map<Long, Set<Long>> unavailable = unavailableByTeam(date, injuries);
        Map<Long, TeamController> controllers = new TreeMap<>();
        for (long teamId : teamIds) {
            Set<Long> unavailablePlayers = unavailable.getOrDefault(teamId, Set.of());
            promoteReservePlayers(teamId, unavailablePlayers);
            Set<Long> activeIds = rosterSlots.findByTeam(teamId).stream()
                .filter(slot -> slot.status() == RosterStatus.ACTIVE).map(RosterSlotRecord::playerId)
                .collect(java.util.stream.Collectors.toSet());
            List<CalibrationRosterPlayer> dressable = rosters.findByTeam(teamId).stream()
                .filter(player -> activeIds.contains(player.playerId()) && !unavailablePlayers.contains(player.playerId())).toList();
            try { controllers.put(teamId, new RosterTeamController(teamId, dressable)); }
            catch (IllegalArgumentException e) {
                throw new IllegalStateException("saved roster cannot dress team " + teamId + " on " + date, e);
            }
        }
        return Map.copyOf(controllers);
    }

    public void afterGames(LocalDate date) {
        List<InjuryRecord> injuries = games.findInjuries(season).stream().filter(i -> !i.date().isAfter(date)).toList();
        injuries.stream().filter(i -> i.durationDays() >= 7 && i.date().equals(date))
            .sorted(Comparator.comparingLong(InjuryRecord::teamId).thenComparingLong(InjuryRecord::playerId))
            .forEach(i -> injuredReserve.place(i.playerId(), i.teamId(), i.date().plusDays(i.durationDays())));
        Map<Long, Set<Long>> unavailable = unavailableByTeam(date.plusDays(1), injuries);
        for (long teamId : teamIds) ensureMinimumDressableRoster(date, teamId, unavailable.getOrDefault(teamId, Set.of()));
    }

    private void returnDatePlayers(LocalDate date) {
        for (InjuredReserveRecord ir : injuredReserve.findAll()) {
            if (date.isBefore(ir.eligibleReturnDate())) continue;
            rosterSlots.assign(ir.teamId(), ir.playerId(), RosterStatus.ACTIVE, null);
            injuredReserve.remove(ir.playerId());
            List<RosterSlotRecord> slots = rosterSlots.findByTeam(ir.teamId());
            long active = slots.stream().filter(slot -> slot.status() == RosterStatus.ACTIVE).count();
            if (active > ACTIVE_ROSTER_LIMIT) {
                Set<Long> rosterIds = slots.stream().filter(slot -> slot.status() == RosterStatus.ACTIVE)
                    .map(RosterSlotRecord::playerId).collect(java.util.stream.Collectors.toSet());
                CalibrationRosterPlayer demotion = rosters.findByTeam(ir.teamId()).stream()
                    .filter(p -> rosterIds.contains(p.playerId()) && !p.position().equals("G"))
                    .min(Comparator.comparingInt(CalibrationRosterPlayer::ovr).thenComparingLong(CalibrationRosterPlayer::playerId))
                    .orElseThrow(() -> new IllegalStateException("cannot restore IR player without a non-goalie skater to reserve"));
                rosterSlots.assign(ir.teamId(), demotion.playerId(), RosterStatus.RESERVE, null);
            }
        }
    }

    private Map<Long, Set<Long>> unavailableByTeam(LocalDate date, List<InjuryRecord> injuries) {
        Map<Long, Set<Long>> unavailable = new TreeMap<>();
        for (InjuryRecord injury : injuries) {
            if (date.isBefore(injury.date().plusDays(injury.durationDays()))) {
                unavailable.computeIfAbsent(injury.teamId(), ignored -> new TreeSet<>()).add(injury.playerId());
            }
        }
        return unavailable;
    }

    private void promoteReservePlayers(long teamId, Set<Long> unavailable) {
        while (true) {
            List<RosterSlotRecord> slots = rosterSlots.findByTeam(teamId);
            Set<Long> active = slots.stream().filter(slot -> slot.status() == RosterStatus.ACTIVE)
                .map(RosterSlotRecord::playerId).collect(java.util.stream.Collectors.toSet());
            Set<Long> reserve = slots.stream().filter(slot -> slot.status() == RosterStatus.RESERVE)
                .map(RosterSlotRecord::playerId).collect(java.util.stream.Collectors.toSet());
            List<CalibrationRosterPlayer> players = rosters.findByTeam(teamId);
            List<CalibrationRosterPlayer> dressable = players.stream()
                .filter(player -> active.contains(player.playerId()) && !unavailable.contains(player.playerId())).toList();
            long goalies = dressable.stream().filter(player -> player.position().equals("G")).count();
            long defense = dressable.stream().filter(player -> player.position().equals("D")).count();
            long forwards = dressable.stream().filter(player -> !player.position().equals("G") && !player.position().equals("D")).count();
            String needed = goalies < 2 ? "G" : defense < 6 ? "D" : forwards < 12 ? "F" : null;
            if (needed == null) return;
            Optional<CalibrationRosterPlayer> candidate = players.stream()
                .filter(player -> reserve.contains(player.playerId()) && !unavailable.contains(player.playerId()))
                .filter(player -> needed.equals("G") ? player.position().equals("G") : needed.equals("D")
                    ? player.position().equals("D") : !player.position().equals("G") && !player.position().equals("D"))
                .sorted(Comparator.comparingInt(CalibrationRosterPlayer::ovr).reversed()
                    .thenComparingLong(CalibrationRosterPlayer::playerId)).findFirst();
            if (candidate.isEmpty()) return;
            rosterSlots.assign(teamId, candidate.get().playerId(), RosterStatus.ACTIVE, null);
        }
    }

    private void ensureMinimumDressableRoster(LocalDate date, long teamId, Set<Long> unavailable) {
        while (true) {
            Set<Long> activeIds = rosterSlots.findByTeam(teamId).stream()
                .filter(slot -> slot.status() == RosterStatus.ACTIVE).map(RosterSlotRecord::playerId)
                .collect(java.util.stream.Collectors.toSet());
            List<CalibrationRosterPlayer> available = rosters.findByTeam(teamId).stream()
                .filter(player -> activeIds.contains(player.playerId()) && !unavailable.contains(player.playerId())).toList();
            long goalies = available.stream().filter(p -> p.position().equals("G")).count();
            long defense = available.stream().filter(p -> p.position().equals("D")).count();
            long forwards = available.stream().filter(p -> !p.position().equals("G") && !p.position().equals("D")).count();
            String need = goalies < 2 ? "G" : defense < 6 ? "D" : forwards < 12 ? "F" : null;
            if (need == null) return;
            String required = need;
            FreeAgentRecord candidate = freeAgents.findEligible().stream().filter(p -> required.equals("G")
                ? p.position().equals("G") : required.equals("D") ? p.position().equals("D")
                : !p.position().equals("G") && !p.position().equals("D")).findFirst()
                .orElseThrow(() -> new IllegalStateException("no eligible free agent available for team " + teamId + " position " + need));
            freeAgents.signEmergency(season, teamId, candidate.playerId(), date);
        }
    }
}
