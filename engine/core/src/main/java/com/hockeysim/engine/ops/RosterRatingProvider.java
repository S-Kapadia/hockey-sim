package com.hockeysim.engine.ops;

import com.hockeysim.engine.params.GamePlayParams;
import com.hockeysim.engine.sim.GameRatingProvider;
import com.hockeysim.engine.sim.shots.DangerTier;
import com.hockeysim.engine.storage.CalibrationRosterPlayer;
import java.util.Map;
import java.util.TreeMap;

/** Immutable game rating lookup built from the roster snapshot used by the runner. */
public final class RosterRatingProvider implements GameRatingProvider {
    private final Map<Long, CalibrationRosterPlayer> players;
    private final GamePlayParams params;
    public RosterRatingProvider(Iterable<CalibrationRosterPlayer> values, GamePlayParams params) {
        Map<Long, CalibrationRosterPlayer> ordered = new TreeMap<>();
        for (CalibrationRosterPlayer p : values) ordered.put(p.playerId(), p);
        this.players = Map.copyOf(ordered);
        this.params = params;
    }
    private CalibrationRosterPlayer player(long id) {
        return players.getOrDefault(id, new CalibrationRosterPlayer(id, 0, "F", 70, 70, 70, 70, 70));
    }
    @Override public double shotGeneration(long id) { return player(id).shotGeneration(); }
    @Override public double shooterRating(long id) { return player(id).wristShotAccuracy(); }
    @Override public double goalieZoneRating(long id, DangerTier tier) { return player(id).goalieZoneAverage(); }
    @Override public double goalieZoneRating(long id, String zone) {
        CalibrationRosterPlayer p = player(id);
        return switch (zone) {
            case "glove_high" -> p.gloveHigh(); case "glove_low" -> p.gloveLow();
            case "blocker_high" -> p.blockerHigh(); case "blocker_low" -> p.blockerLow();
            case "five_hole" -> p.fiveHole(); default -> p.goalieZoneAverage();
        };
    }
    @Override public double defensiveRating(long id) { return player(id).defensiveRating(); }
    @Override public double playmakingRating(long id) { return player(id).playmakingRating(); }
    @Override public double faceoffRating(long id) { return player(id).faceoffRating(); }
    @Override public String position(long id) { return player(id).position(); }
    @Override public String archetype(long id) { return player(id).archetype(); }
    @Override public double shotGenerationReference() { return params.shooterRatingReference(); }
    @Override public double shooterReference() { return params.shooterRatingReference(); }
    @Override public double goalieReference() { return params.goalieZoneRatingReference(); }
    @Override public double defenceReference() { return params.defenceRatingReference(); }
}
