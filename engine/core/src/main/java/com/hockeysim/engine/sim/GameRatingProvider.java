package com.hockeysim.engine.sim;

import com.hockeysim.engine.sim.shots.DangerTier;

/** Ratings used by game models; calibration harnesses can provide roster-backed values. */
public interface GameRatingProvider {
    double shotGeneration(long playerId);
    double shooterRating(long playerId);
    double goalieZoneRating(long goalieId, DangerTier tier);
    double defensiveRating(long playerId);
    double shotGenerationReference();
    double shooterReference();
    double goalieReference();
    double defenceReference();

    static GameRatingProvider average70() {
        return new GameRatingProvider() {
            public double shotGeneration(long id) { return 70; }
            public double shooterRating(long id) { return 70; }
            public double goalieZoneRating(long id, DangerTier tier) { return 70; }
            public double defensiveRating(long id) { return 70; }
            public double shotGenerationReference() { return 70; }
            public double shooterReference() { return 70; }
            public double goalieReference() { return 70; }
            public double defenceReference() { return 70; }
        };
    }
}
