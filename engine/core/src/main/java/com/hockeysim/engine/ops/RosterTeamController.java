package com.hockeysim.engine.ops;

import com.hockeysim.engine.seam.*;
import com.hockeysim.engine.storage.CalibrationRosterPlayer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** Deterministic baseline controller: selects roles and units from roster skills, never OVR. */
public final class RosterTeamController implements TeamController {
    private final LineAssignment lines;

    public RosterTeamController(long teamId, List<CalibrationRosterPlayer> roster) {
        this(teamId, roster, Set.of());
    }

    public RosterTeamController(long teamId, List<CalibrationRosterPlayer> roster, Set<Long> unavailablePlayerIds) {
        roster = roster.stream().filter(player -> !unavailablePlayerIds.contains(player.playerId())).toList();
        Comparator<CalibrationRosterPlayer> stableId = Comparator.comparingLong(CalibrationRosterPlayer::playerId);
        List<CalibrationRosterPlayer> goalies = roster.stream().filter(p -> p.position().equals("G"))
            .sorted(Comparator.comparingDouble(CalibrationRosterPlayer::goalieZoneAverage).reversed().thenComparing(stableId)).toList();
        List<CalibrationRosterPlayer> defense = new ArrayList<>(roster.stream().filter(p -> p.position().equals("D"))
            .sorted(defenseOrder()).toList());
        List<CalibrationRosterPlayer> forwards = new ArrayList<>(roster.stream().filter(p -> isForward(p.position()))
            .sorted(forwardOrder()).toList());
        assignSecondaryPositions(forwards, defense);
        if (goalies.size() < 2) {
            throw new IllegalArgumentException("team " + teamId + " cannot dress two goalies; found " + goalies.size());
        }
        List<Long> selectedForwards = forwards.stream().limit(12).map(CalibrationRosterPlayer::playerId)
            .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        List<Long> selectedDefense = defense.stream().limit(6).map(CalibrationRosterPlayer::playerId)
            .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        int dressedSkaters = Math.min(18, forwards.size() + defense.size());
        List<CalibrationRosterPlayer> remaining = roster.stream()
            .filter(player -> !player.position().equals("G"))
            .filter(player -> !selectedForwards.contains(player.playerId()) && !selectedDefense.contains(player.playerId()))
            .sorted(Comparator.comparingInt(CalibrationRosterPlayer::ovr).reversed()
                .thenComparingLong(CalibrationRosterPlayer::playerId)).toList();
        for (CalibrationRosterPlayer player : remaining) {
            if (selectedForwards.size() + selectedDefense.size() >= dressedSkaters) break;
            if (isForward(player.position())) selectedForwards.add(player.playerId());
            else selectedDefense.add(player.playerId());
        }
        this.lines = new LineAssignment(group(selectedForwards, 3),
            group(selectedDefense, 2),
            goalies.get(0).playerId(), goalies.get(1).playerId());
    }

    private static void assignSecondaryPositions(List<CalibrationRosterPlayer> forwards,
            List<CalibrationRosterPlayer> defense) {
        if (forwards.size() < 12 && defense.size() > 6) {
            int count = Math.min(12 - forwards.size(), defense.size() - 6);
            List<CalibrationRosterPlayer> candidates = defense.stream()
                .filter(player -> isForward(player.secondaryPosition())).sorted(secondaryOrder()).limit(count).toList();
            defense.removeAll(candidates);
            forwards.addAll(candidates);
            forwards.sort(forwardOrder());
        }
        if (defense.size() < 6 && forwards.size() > 12) {
            int count = Math.min(6 - defense.size(), forwards.size() - 12);
            List<CalibrationRosterPlayer> candidates = forwards.stream()
                .filter(player -> "D".equals(player.secondaryPosition())).sorted(secondaryOrder()).limit(count).toList();
            forwards.removeAll(candidates);
            defense.addAll(candidates);
            defense.sort(defenseOrder());
        }
    }

    private static Comparator<CalibrationRosterPlayer> secondaryOrder() {
        return Comparator.comparingDouble(CalibrationRosterPlayer::secondaryPositionFamiliarity).reversed()
            .thenComparing(Comparator.comparingInt(CalibrationRosterPlayer::ovr).reversed())
            .thenComparingLong(CalibrationRosterPlayer::playerId);
    }

    private static Comparator<CalibrationRosterPlayer> forwardOrder() {
        return Comparator.comparingInt(CalibrationRosterPlayer::ovr).reversed()
            .thenComparing(Comparator.comparingInt(CalibrationRosterPlayer::shotGeneration).reversed())
            .thenComparing(Comparator.comparingInt(CalibrationRosterPlayer::wristShotAccuracy).reversed())
            .thenComparingLong(CalibrationRosterPlayer::playerId);
    }

    private static Comparator<CalibrationRosterPlayer> defenseOrder() {
        return Comparator.comparingInt(CalibrationRosterPlayer::ovr).reversed()
            .thenComparing(Comparator.comparingInt(CalibrationRosterPlayer::defensiveRating).reversed())
            .thenComparingLong(CalibrationRosterPlayer::playerId);
    }

    private static boolean isForward(String position) {
        return position != null && !position.equals("D") && !position.equals("G");
    }

    private static List<List<Long>> group(List<Long> ids, int size) {
        List<List<Long>> result = new ArrayList<>();
        for (int start = 0; start < ids.size(); start += size) {
            result.add(List.copyOf(ids.subList(start, Math.min(start + size, ids.size()))));
        }
        return List.copyOf(result);
    }

    @Override public LineAssignment chooseLines(TeamView view) { return lines; }
    @Override public CallupDecision chooseCallups(TeamView view) { return new CallupDecision(); }
    @Override public TradeOutcome respondToTrade(TeamView view, TradeProposal proposal) {
        return new TradeOutcome.Rejected(proposal, "baseline controller");
    }
    @Override public SigningDecision chooseSignings(TeamView view) { return new SigningDecision(); }
    @Override public DraftPickDecision chooseDraftPick(TeamView view) { return new DraftPickDecision(); }
}
