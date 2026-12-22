package com.hockeysim.engine.sim;

import com.hockeysim.engine.params.GamePlayParams;
import com.hockeysim.engine.sim.shots.DangerTier;

/** Ratings used by game models; calibration harnesses can provide roster-backed values. */
public interface GameRatingProvider {
    double shotGeneration(long playerId);
    double shooterRating(long playerId);
    double goalieZoneRating(long goalieId, DangerTier tier);
    default double goalieZoneRating(long goalieId, String zone) {
        return goalieZoneRating(goalieId, DangerTier.MEDIUM);
    }
    double defensiveRating(long playerId);
    default double playmakingRating(long playerId) { return 70; }
    default double faceoffRating(long playerId) { return 70; }
    default String position(long playerId) { return "C"; }
    default String archetype(long playerId) { return ""; }
    double shotGenerationReference();
    double shooterReference();
    double goalieReference();
    double defenceReference();

    static GameRatingProvider average70(GamePlayParams params) {
        return new GameRatingProvider() {
            public double shotGeneration(long id) { return 70; }
            public double shooterRating(long id) { return 70; }
            public double goalieZoneRating(long id, DangerTier tier) { return 70; }
            public double defensiveRating(long id) { return 70; }
            public double shotGenerationReference() { return 70; }
            public double shooterReference() { return params.shooterRatingReference(); }
            public double goalieReference() { return params.goalieZoneRatingReference(); }
            public double defenceReference() { return params.defenceRatingReference(); }
        };
    }
}
