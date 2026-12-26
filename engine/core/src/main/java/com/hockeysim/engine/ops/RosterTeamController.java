package com.hockeysim.engine.ops;

import com.hockeysim.engine.seam.*;
import com.hockeysim.engine.storage.CalibrationRosterPlayer;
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
        List<CalibrationRosterPlayer> defense = roster.stream().filter(p -> p.position().equals("D"))
            .sorted(Comparator.comparingInt(CalibrationRosterPlayer::ovr).reversed()
                .thenComparing(Comparator.comparingInt(CalibrationRosterPlayer::defensiveRating).reversed())
                .thenComparing(stableId)).toList();
        List<CalibrationRosterPlayer> forwards = roster.stream().filter(p -> !p.position().equals("G") && !p.position().equals("D"))
            .sorted(Comparator.comparingInt(CalibrationRosterPlayer::ovr).reversed()
                .thenComparing(Comparator.comparingInt(CalibrationRosterPlayer::shotGeneration).reversed())
                .thenComparing(Comparator.comparingInt(CalibrationRosterPlayer::wristShotAccuracy).reversed())
                .thenComparing(stableId)).toList();
        if (forwards.size() < 12 || defense.size() < 6 || goalies.size() < 2) {
            throw new IllegalArgumentException("team " + teamId + " needs 12 forwards, 6 defensemen and 2 goalies; found "
                + forwards.size() + " forwards, " + defense.size() + " defensemen and " + goalies.size() + " goalies");
        }
        this.lines = new LineAssignment(group(forwards.stream().limit(12).map(CalibrationRosterPlayer::playerId).toList(), 3),
            group(defense.stream().limit(6).map(CalibrationRosterPlayer::playerId).toList(), 2),
            goalies.get(0).playerId(), goalies.get(1).playerId());
    }

    private static List<List<Long>> group(List<Long> ids, int size) {
        return java.util.stream.IntStream.range(0, ids.size() / size)
            .mapToObj(i -> ids.subList(i * size, (i + 1) * size)).toList();
    }

    @Override public LineAssignment chooseLines(TeamView view) { return lines; }
    @Override public CallupDecision chooseCallups(TeamView view) { return new CallupDecision(); }
    @Override public TradeOutcome respondToTrade(TeamView view, TradeProposal proposal) {
        return new TradeOutcome.Rejected(proposal, "baseline controller");
    }
    @Override public SigningDecision chooseSignings(TeamView view) { return new SigningDecision(); }
    @Override public DraftPickDecision chooseDraftPick(TeamView view) { return new DraftPickDecision(); }
}
