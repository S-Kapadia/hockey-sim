package com.hockeysim.engine.ops;

import com.hockeysim.engine.model.RosterStatus;
import com.hockeysim.engine.seam.TeamController;
import com.hockeysim.engine.sim.GameResult;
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
    private final DailyRosterHistoryRepository rosterHistory;
    private final List<InjuryRecord> seasonInjuries;
    private final Map<Long, List<RosterSlotRecord>> slotsByTeam;
    private final Map<Long, List<CalibrationRosterPlayer>> playersByTeam;
    private final Map<Long, RosterDepthMinimum> minimumHealthyDepthByTeam = new TreeMap<>();
    private final Map<Long, CalibrationRosterPlayer> playerRatingsById;
    private final List<FreeAgentRecord> eligibleFreeAgents;
    private final Map<Long, InjuredReserveRecord> injuredByPlayer = new TreeMap<>();
    private final Set<Long> activeEmergencySignings = new HashSet<>();
    private long irLookupNanos;
    private long injuryDateQueryNanos;
    private long injuryHistoryScanNanos;
    private long emergencyReleaseNanos;
    private long rosterSnapshotNanos;
    private long rosterAdjustmentNanos;

    public DailyRosterOperations(Connection connection, int season, List<Long> teamIds) {
        this(connection, season, teamIds, new SqliteCalibrationRosterRepository(connection).findAllPlayerRatings());
    }

    public DailyRosterOperations(Connection connection, int season, List<Long> teamIds,
            List<CalibrationRosterPlayer> allPlayers) {
        this.connection = connection; this.season = season; this.teamIds = teamIds.stream().sorted().toList();
        this.games = new SqliteGameRepository(connection);
        this.rosterSlots = new SqliteRosterSlotRepository(connection);
        this.rosters = new SqliteCalibrationRosterRepository(connection);
        this.freeAgents = new SqliteFreeAgentRepository(connection);
        this.injuredReserve = new SqliteInjuredReserveRepository(connection);
        this.rosterHistory = new SqliteDailyRosterHistoryRepository(connection);
        long irQueryStarted = System.nanoTime();
        injuredReserve.findAll().forEach(record -> injuredByPlayer.put(record.playerId(), record));
        irLookupNanos += System.nanoTime() - irQueryStarted;
        this.seasonInjuries = new ArrayList<>(games.findInjuries(season));
        this.slotsByTeam = slotsByTeam(rosterSlots.findAll());
        this.playerRatingsById = new HashMap<>();
        allPlayers.forEach(player -> playerRatingsById.put(player.playerId(), player));
        this.playersByTeam = new TreeMap<>();
        this.slotsByTeam.forEach((teamId, slots) -> {
            List<CalibrationRosterPlayer> roster = new ArrayList<>();
            for (RosterSlotRecord slot : slots) {
                CalibrationRosterPlayer player = playerRatingsById.get(slot.playerId());
                if (player != null) roster.add(withTeamId(player, teamId));
            }
            this.playersByTeam.put(teamId, roster);
        });
        this.eligibleFreeAgents = new ArrayList<>(freeAgents.findEligible());
        this.activeEmergencySignings.addAll(freeAgents.findActiveEmergencySignings(season));
    }

    public Map<Long, TeamController> beforeGames(LocalDate date) {
        long started = System.nanoTime();
        returnDatePlayers(date);
        rosterAdjustmentNanos += System.nanoTime() - started;
        started = System.nanoTime();
        List<InjuryRecord> injuries = seasonInjuries.stream().filter(i -> i.date().isBefore(date)).toList();
        Map<Long, Set<Long>> unavailable = unavailableByTeam(date, injuries);
        injuryHistoryScanNanos += System.nanoTime() - started;
        started = System.nanoTime();
        returnShortTermPlayers(date, injuries, unavailable, slotsByTeam);
        Map<Long, TeamController> controllers = new TreeMap<>();
        for (long teamId : teamIds) {
            Set<Long> unavailablePlayers = unavailable.getOrDefault(teamId, Set.of());
            List<RosterSlotRecord> slots = slotsByTeam.getOrDefault(teamId, new ArrayList<>());
            List<CalibrationRosterPlayer> players = playersByTeam.getOrDefault(teamId, List.of());
            enforceActiveRosterLimit(teamId, slots, players);
            promoteReservePlayers(teamId, slots, players, unavailablePlayers);
            ensureMinimumDressableRoster(date, teamId, unavailablePlayers, slotsByTeam, playersByTeam, eligibleFreeAgents);
            Set<Long> activeIds = slots.stream()
                .filter(slot -> slot.status() == RosterStatus.ACTIVE).map(RosterSlotRecord::playerId)
                .collect(java.util.stream.Collectors.toSet());
            List<CalibrationRosterPlayer> dressable = players.stream()
                .filter(player -> activeIds.contains(player.playerId()) && !unavailablePlayers.contains(player.playerId())).toList();
            int healthyForwards = (int) dressable.stream()
                .filter(player -> !player.position().equals("G") && !player.position().equals("D")).count();
            int healthyDefense = (int) dressable.stream().filter(player -> player.position().equals("D")).count();
            RosterDepthMinimum priorMinimum = minimumHealthyDepthByTeam.get(teamId);
            minimumHealthyDepthByTeam.put(teamId, new RosterDepthMinimum(teamId,
                priorMinimum == null ? healthyForwards : Math.min(priorMinimum.healthyForwards(), healthyForwards),
                priorMinimum == null ? healthyDefense : Math.min(priorMinimum.healthyDefense(), healthyDefense)));
            controllers.put(teamId, new RosterTeamController(teamId, dressable));
        }
        rosterAdjustmentNanos += System.nanoTime() - started;
        started = System.nanoTime();
        recordActiveCounts(date, "PRE_GAME");
        rosterSnapshotNanos += System.nanoTime() - started;
        return Map.copyOf(controllers);
    }

    public List<RosterDepthMinimum> minimumHealthyDepthByTeam() {
        return teamIds.stream().map(teamId -> minimumHealthyDepthByTeam.getOrDefault(teamId,
            new RosterDepthMinimum(teamId, 0, 0))).toList();
    }

    public void afterGames(LocalDate date) {
        long started = System.nanoTime();
        List<InjuryRecord> today = games.findInjuriesForDate(season, date);
        injuryDateQueryNanos += System.nanoTime() - started;
        applyAfterGames(date, today);
    }

    public void afterGames(LocalDate date, List<GameResult> results) {
        List<InjuryRecord> today = results.stream().flatMap(result -> result.summary().injuries().stream()
            .map(injury -> new InjuryRecord(result.gameId(), date, injury.teamId(), injury.playerId(), injury.durationDays())))
            .sorted(Comparator.comparingLong(InjuryRecord::gameId).thenComparingLong(InjuryRecord::playerId)).toList();
        applyAfterGames(date, today);
    }

    /** Finalizes emergency contracts, returns IR players, and records the final active rosters. */
    public void finishSeason(LocalDate date) {
        for (InjuredReserveRecord ir : injuredByPlayer.values().stream()
                .sorted(Comparator.comparingLong(InjuredReserveRecord::teamId)
                    .thenComparingLong(InjuredReserveRecord::playerId)).toList()) {
            List<RosterSlotRecord> slots = slotsByTeam.computeIfAbsent(ir.teamId(), ignored -> new ArrayList<>());
            CalibrationRosterPlayer returning = playerRatingsById.get(ir.playerId());
            if (returning != null) releaseOneEmergencySigning(ir.teamId(), date, slots, returning.position());
            rosterSlots.assign(ir.teamId(), ir.playerId(), RosterStatus.ACTIVE, null);
            replaceSlot(slots, ir.teamId(), ir.playerId(), RosterStatus.ACTIVE);
            injuredReserve.remove(ir.playerId());
            injuredByPlayer.remove(ir.playerId());
        }
        for (long playerId : freeAgents.findActiveEmergencySignings(season).stream().sorted().toList()) {
            long teamId = teamIds.stream().filter(id -> freeAgents.isEmergencySigning(season, id, playerId))
                .findFirst().orElseThrow(() -> new IllegalStateException("active emergency signing has no team: " + playerId));
            releaseEmergencySigning(teamId, date, slotsByTeam.computeIfAbsent(teamId, ignored -> new ArrayList<>()), playerId);
        }
        slotsByTeam.clear();
        slotsByTeam.putAll(slotsByTeam(rosterSlots.findAll()));
        for (long teamId : teamIds) enforceActiveRosterLimit(teamId,
            slotsByTeam.getOrDefault(teamId, new ArrayList<>()), playersByTeam.getOrDefault(teamId, List.of()));
        recordActiveCounts(date, "SEASON_END");
    }

    private void applyAfterGames(LocalDate date, List<InjuryRecord> today) {
        long started = System.nanoTime();
        seasonInjuries.addAll(today);
        today.stream().filter(i -> i.durationDays() >= 7)
            .sorted(Comparator.comparingLong(InjuryRecord::teamId).thenComparingLong(InjuryRecord::playerId))
            .forEach(i -> {
                LocalDate eligibleReturnDate = i.date().plusDays(i.durationDays());
                injuredReserve.place(i.playerId(), i.teamId(), eligibleReturnDate);
                injuredByPlayer.put(i.playerId(), new InjuredReserveRecord(i.playerId(), i.teamId(), eligibleReturnDate));
                replaceSlot(slotsByTeam.computeIfAbsent(i.teamId(), ignored -> new ArrayList<>()),
                    i.teamId(), i.playerId(), RosterStatus.RESERVE);
            });
        today.stream().filter(i -> i.durationDays() < 7)
            .sorted(Comparator.comparingLong(InjuryRecord::teamId).thenComparingLong(InjuryRecord::playerId))
            .forEach(i -> {
                rosterSlots.assign(i.teamId(), i.playerId(), RosterStatus.RESERVE, null);
                replaceSlot(slotsByTeam.computeIfAbsent(i.teamId(), ignored -> new ArrayList<>()),
                    i.teamId(), i.playerId(), RosterStatus.RESERVE);
            });
        Map<Long, Set<Long>> unavailable = unavailableByTeam(date.plusDays(1), seasonInjuries);
        for (long teamId : teamIds) ensureMinimumDressableRoster(date, teamId,
            unavailable.getOrDefault(teamId, Set.of()), slotsByTeam, playersByTeam, eligibleFreeAgents);
        rosterAdjustmentNanos += System.nanoTime() - started;
        started = System.nanoTime();
        recordActiveCounts(date, "POST_GAME");
        rosterSnapshotNanos += System.nanoTime() - started;
    }

    public String timingSummary() {
        return String.format(java.util.Locale.ROOT,
            "E3 timing roster_profile ir_lookup=%.3fs injury_date_query=%.3fs injury_history_scan=%.3fs emergency_release=%.3fs roster_snapshot=%.3fs roster_adjustment=%.3fs%n",
            irLookupNanos / 1e9, injuryDateQueryNanos / 1e9, injuryHistoryScanNanos / 1e9,
            emergencyReleaseNanos / 1e9, rosterSnapshotNanos / 1e9, rosterAdjustmentNanos / 1e9);
    }

    private void recordActiveCounts(LocalDate date, String operationPoint) {
        List<RosterCountPeak> counts = teamIds.stream().map(teamId -> new RosterCountPeak(teamId,
            (int) slotsByTeam.getOrDefault(teamId, List.of()).stream()
                .filter(slot -> slot.status() == RosterStatus.ACTIVE).count(), date, operationPoint)).toList();
        rosterHistory.save(season, date, operationPoint, counts);
    }

    private void returnDatePlayers(LocalDate date) {
        for (InjuredReserveRecord ir : injuredByPlayer.values().stream()
                .sorted(Comparator.comparingLong(InjuredReserveRecord::teamId)
                    .thenComparingLong(InjuredReserveRecord::playerId)).toList()) {
            if (date.isBefore(ir.eligibleReturnDate())) continue;
            List<RosterSlotRecord> existingSlots = slotsByTeam.getOrDefault(ir.teamId(), List.of());
            CalibrationRosterPlayer returning = playerRatingsById.get(ir.playerId());
            for (long otherTeamId : teamIds) {
                if (otherTeamId == ir.teamId()) continue;
                List<RosterSlotRecord> otherSlots = slotsByTeam.getOrDefault(otherTeamId, List.of());
                if (otherSlots.stream().anyMatch(slot -> slot.playerId() == ir.playerId()
                        && slot.status() == RosterStatus.ACTIVE)
                        && activeEmergencySignings.contains(ir.playerId())) {
                    releaseEmergencySigning(otherTeamId, date, otherSlots, ir.playerId());
                }
            }
            if (returning != null) {
                List<CalibrationRosterPlayer> teamPlayers = playersByTeam.computeIfAbsent(ir.teamId(), ignored -> new ArrayList<>());
                if (teamPlayers.stream().noneMatch(player -> player.playerId() == ir.playerId())) {
                    teamPlayers.add(withTeamId(returning, ir.teamId()));
                    teamPlayers.sort(Comparator.comparingLong(CalibrationRosterPlayer::playerId));
                }
            }
            if (returning != null) releaseOneEmergencySigning(ir.teamId(), date, existingSlots, returning.position());
            rosterSlots.assign(ir.teamId(), ir.playerId(), RosterStatus.ACTIVE, null);
            injuredReserve.remove(ir.playerId());
            injuredByPlayer.remove(ir.playerId());
            List<RosterSlotRecord> slots = slotsByTeam.computeIfAbsent(ir.teamId(), ignored -> new ArrayList<>());
            replaceSlot(slots, ir.teamId(), ir.playerId(), RosterStatus.ACTIVE);
            long active = slots.stream().filter(slot -> slot.status() == RosterStatus.ACTIVE).count();
            if (active > ACTIVE_ROSTER_LIMIT) {
                Set<Long> rosterIds = slots.stream().filter(slot -> slot.status() == RosterStatus.ACTIVE)
                    .map(RosterSlotRecord::playerId).collect(java.util.stream.Collectors.toSet());
                CalibrationRosterPlayer demotion = playersByTeam.getOrDefault(ir.teamId(), List.of()).stream()
                    .filter(p -> rosterIds.contains(p.playerId()) && !p.position().equals("G"))
                    .min(Comparator.comparingInt(CalibrationRosterPlayer::ovr).thenComparingLong(CalibrationRosterPlayer::playerId))
                    .orElseThrow(() -> new IllegalStateException("cannot restore IR player without a non-goalie skater to reserve"));
                rosterSlots.assign(ir.teamId(), demotion.playerId(), RosterStatus.RESERVE, null);
                replaceSlot(slots, ir.teamId(), demotion.playerId(), RosterStatus.RESERVE);
            }
        }
    }

    private void returnShortTermPlayers(LocalDate date, List<InjuryRecord> injuries,
            Map<Long, Set<Long>> unavailable, Map<Long, List<RosterSlotRecord>> slotsByTeam) {
        injuries.stream().filter(injury -> injury.durationDays() < 7
            && date.equals(injury.date().plusDays(injury.durationDays()))
            && !unavailable.getOrDefault(injury.teamId(), Set.of()).contains(injury.playerId()))
            .sorted(Comparator.comparingLong(InjuryRecord::teamId).thenComparingLong(InjuryRecord::playerId))
            .forEach(injury -> {
                List<RosterSlotRecord> slots = slotsByTeam.getOrDefault(injury.teamId(), List.of());
                if (slots.stream().anyMatch(slot -> slot.playerId() == injury.playerId()
                        && slot.status() == RosterStatus.RESERVE)) {
                    rosterSlots.assign(injury.teamId(), injury.playerId(), RosterStatus.ACTIVE, null);
                    replaceSlot(slots, injury.teamId(), injury.playerId(), RosterStatus.ACTIVE);
                    CalibrationRosterPlayer returning = playerRatingsById.get(injury.playerId());
                    if (returning != null) releaseOneEmergencySigning(injury.teamId(), date, slots, returning.position());
                }
            });
    }

    private void releaseOneEmergencySigning(long teamId, LocalDate date, List<RosterSlotRecord> slots,
            String returningPosition) {
        long started = System.nanoTime();
        Optional<Long> emergencyId = slots.stream().map(RosterSlotRecord::playerId)
            .filter(activeEmergencySignings::contains)
            .filter(id -> playerRatingsById.containsKey(id)
                && sameCoverageGroup(returningPosition, playerRatingsById.get(id).position()))
            .sorted().findFirst();
        if (emergencyId.isEmpty()) {
            emergencyReleaseNanos += System.nanoTime() - started;
            return;
        }
        releaseEmergencySigning(teamId, date, slots, emergencyId.get());
        emergencyReleaseNanos += System.nanoTime() - started;
    }

    private void releaseEmergencySigning(long teamId, LocalDate date, List<RosterSlotRecord> slots, long playerId) {
        if (!freeAgents.isEmergencySigning(season, teamId, playerId)) return;
        freeAgents.releaseEmergency(season, teamId, playerId, date);
        activeEmergencySignings.remove(playerId);
        slots.removeIf(slot -> slot.playerId() == playerId);
        playersByTeam.getOrDefault(teamId, List.of()).removeIf(player -> player.playerId() == playerId);
        CalibrationRosterPlayer player = playerRatingsById.get(playerId);
        boolean stillRostered = rosterSlots.findAll().stream().anyMatch(slot -> slot.playerId() == playerId);
        if (player != null && !stillRostered) {
            eligibleFreeAgents.add(new FreeAgentRecord(playerId, player.position(), player.ovr()));
            eligibleFreeAgents.sort(Comparator.comparingInt(FreeAgentRecord::ovr).reversed()
                .thenComparingLong(FreeAgentRecord::playerId));
        }
    }

    private static boolean sameCoverageGroup(String first, String second) {
        if (first.equals("G") || second.equals("G")) return first.equals(second);
        if (first.equals("D") || second.equals("D")) return first.equals(second);
        return true;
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

    private void promoteReservePlayers(long teamId, List<RosterSlotRecord> slots,
            List<CalibrationRosterPlayer> players, Set<Long> unavailable) {
        while (true) {
            Set<Long> active = slots.stream().filter(slot -> slot.status() == RosterStatus.ACTIVE)
                .map(RosterSlotRecord::playerId).collect(java.util.stream.Collectors.toSet());
            Set<Long> reserve = slots.stream().filter(slot -> slot.status() == RosterStatus.RESERVE)
                .map(RosterSlotRecord::playerId).collect(java.util.stream.Collectors.toSet());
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
            long activeCount = slots.stream().filter(slot -> slot.status() == RosterStatus.ACTIVE).count();
            if (activeCount >= ACTIVE_ROSTER_LIMIT
                    && !demoteSurplusForNeed(teamId, slots, players, needed, unavailable)) return;
            rosterSlots.assign(teamId, candidate.get().playerId(), RosterStatus.ACTIVE, null);
            replaceSlot(slots, teamId, candidate.get().playerId(), RosterStatus.ACTIVE);
        }
    }

    private void enforceActiveRosterLimit(long teamId, List<RosterSlotRecord> slots,
            List<CalibrationRosterPlayer> players) {
        while (slots.stream().filter(slot -> slot.status() == RosterStatus.ACTIVE).count() > ACTIVE_ROSTER_LIMIT) {
            Set<Long> active = slots.stream().filter(slot -> slot.status() == RosterStatus.ACTIVE)
                .map(RosterSlotRecord::playerId).collect(java.util.stream.Collectors.toSet());
            CalibrationRosterPlayer demotion = players.stream()
                .filter(player -> active.contains(player.playerId()) && !player.position().equals("G"))
                .min(Comparator.comparingInt(CalibrationRosterPlayer::ovr)
                    .thenComparingLong(CalibrationRosterPlayer::playerId))
                .orElseThrow(() -> new IllegalStateException("cannot enforce active roster limit without a non-goalie skater"));
            rosterSlots.assign(teamId, demotion.playerId(), RosterStatus.RESERVE, null);
            replaceSlot(slots, teamId, demotion.playerId(), RosterStatus.RESERVE);
        }
    }

    private void ensureMinimumDressableRoster(LocalDate date, long teamId, Set<Long> unavailable,
            Map<Long, List<RosterSlotRecord>> slotsByTeam,
            Map<Long, List<CalibrationRosterPlayer>> playersByTeam, List<FreeAgentRecord> eligibleFreeAgents) {
        List<RosterSlotRecord> slots = slotsByTeam.computeIfAbsent(teamId, ignored -> new ArrayList<>());
        List<CalibrationRosterPlayer> players = playersByTeam.getOrDefault(teamId, List.of());
        while (true) {
            Set<Long> activeIds = slots.stream()
                .filter(slot -> slot.status() == RosterStatus.ACTIVE).map(RosterSlotRecord::playerId)
                .collect(java.util.stream.Collectors.toSet());
            List<CalibrationRosterPlayer> available = players.stream()
                .filter(player -> activeIds.contains(player.playerId()) && !unavailable.contains(player.playerId())).toList();
            long goalies = available.stream().filter(p -> p.position().equals("G")).count();
            long defense = available.stream().filter(p -> p.position().equals("D")).count();
            long forwards = available.stream().filter(p -> !p.position().equals("G") && !p.position().equals("D")).count();
            String need = goalies < 2 ? "G" : defense < 6 ? "D" : forwards < 12 ? "F" : null;
            if (need == null) return;
            String required = need;
            FreeAgentRecord candidate;
            while (true) {
                Optional<FreeAgentRecord> maybeOption = eligibleFreeAgents.stream().filter(p -> required.equals("G")
                    ? p.position().equals("G") : required.equals("D") ? p.position().equals("D")
                    : !p.position().equals("G") && !p.position().equals("D")).findFirst();
                if (maybeOption.isEmpty()) return;
                FreeAgentRecord option = maybeOption.get();
                boolean alreadyRostered = rosterSlots.findAll().stream()
                    .anyMatch(slot -> slot.playerId() == option.playerId());
                if (!alreadyRostered) {
                    candidate = option;
                    break;
                }
                eligibleFreeAgents.remove(option);
            }
            if (slots.stream().filter(slot -> slot.status() == RosterStatus.ACTIVE).count() >= ACTIVE_ROSTER_LIMIT
                    && !demoteSurplusForNeed(teamId, slots, players, need, unavailable)) {
                return;
            }
            freeAgents.signEmergency(season, teamId, candidate.playerId(), date);
            activeEmergencySignings.add(candidate.playerId());
            eligibleFreeAgents.remove(candidate);
            playersByTeam.computeIfAbsent(teamId, ignored -> new ArrayList<>())
                .add(freeAgentPlayer(candidate, teamId));
            replaceSlot(slots, teamId, candidate.playerId(), RosterStatus.ACTIVE);
        }
    }

    private boolean demoteSurplusForNeed(long teamId, List<RosterSlotRecord> slots,
            List<CalibrationRosterPlayer> players, String needed, Set<Long> unavailable) {
        Set<Long> activeIds = slots.stream().filter(slot -> slot.status() == RosterStatus.ACTIVE)
            .map(RosterSlotRecord::playerId).collect(java.util.stream.Collectors.toSet());
        List<CalibrationRosterPlayer> active = players.stream()
            .filter(player -> activeIds.contains(player.playerId())).toList();
        long goalies = active.stream().filter(player -> player.position().equals("G")
            && !unavailable.contains(player.playerId())).count();
        long defense = active.stream().filter(player -> player.position().equals("D")
            && !unavailable.contains(player.playerId())).count();
        long forwards = active.stream().filter(player -> isForward(player.position())
            && !unavailable.contains(player.playerId())).count();
        List<CalibrationRosterPlayer> surplus = active.stream()
            .filter(player -> unavailable.contains(player.playerId()) || switch (player.position()) {
                case "G" -> goalies > 2;
                case "D" -> needed.equals("F") ? defense > 6 : needed.equals("D") ? false : defense > 6;
                default -> needed.equals("D") ? forwards > 12 : needed.equals("F") ? false : forwards > 12;
            })
            .filter(player -> !player.position().equals("G") || unavailable.contains(player.playerId()) || goalies > 2)
            .sorted(Comparator.comparing((CalibrationRosterPlayer player) -> !unavailable.contains(player.playerId()))
                .thenComparingInt(CalibrationRosterPlayer::ovr)
                .thenComparingLong(CalibrationRosterPlayer::playerId))
            .toList();
        if (surplus.isEmpty()) return false;
        CalibrationRosterPlayer demotion = surplus.get(0);
        rosterSlots.assign(teamId, demotion.playerId(), RosterStatus.RESERVE, null);
        replaceSlot(slots, teamId, demotion.playerId(), RosterStatus.RESERVE);
        return true;
    }

    private static boolean isForward(String position) {
        return !position.equals("G") && !position.equals("D");
    }

    private CalibrationRosterPlayer freeAgentPlayer(FreeAgentRecord player, long teamId) {
        CalibrationRosterPlayer source = Optional.ofNullable(playerRatingsById.get(player.playerId()))
            .orElseThrow(() -> new IllegalStateException("signed free agent has no persisted ratings: " + player.playerId()));
        return withTeamId(source, teamId);
    }

    private static CalibrationRosterPlayer withTeamId(CalibrationRosterPlayer source, long teamId) {
        return new CalibrationRosterPlayer(source.playerId(), teamId, source.position(), source.ovr(),
            source.shotGeneration(), source.wristShotAccuracy(), source.defensiveRating(), source.goalieZoneAverage(),
            source.playmakingRating(), source.faceoffRating(), source.firstName(), source.lastName(),
            source.teamAbbrev(), source.tier(), source.archetype(), source.gloveHigh(), source.gloveLow(),
            source.blockerHigh(), source.blockerLow(), source.fiveHole(), source.secondaryPosition(),
            source.secondaryPositionFamiliarity());
    }

    private static Map<Long, List<RosterSlotRecord>> slotsByTeam(List<RosterSlotRecord> slots) {
        Map<Long, List<RosterSlotRecord>> grouped = new TreeMap<>();
        slots.forEach(slot -> grouped.computeIfAbsent(slot.teamId(), ignored -> new ArrayList<>()).add(slot));
        return grouped;
    }

    private static Map<Long, List<CalibrationRosterPlayer>> playersByTeam(List<CalibrationRosterPlayer> players) {
        Map<Long, List<CalibrationRosterPlayer>> grouped = new TreeMap<>();
        players.forEach(player -> grouped.computeIfAbsent(player.teamId(), ignored -> new ArrayList<>()).add(player));
        return grouped;
    }

    private static void replaceSlot(List<RosterSlotRecord> slots, long teamId, long playerId, RosterStatus status) {
        for (int index = 0; index < slots.size(); index++) {
            if (slots.get(index).playerId() == playerId) {
                slots.set(index, new RosterSlotRecord(teamId, playerId, status, slots.get(index).capHitProxy()));
                return;
            }
        }
        slots.add(new RosterSlotRecord(teamId, playerId, status, null));
    }
}
