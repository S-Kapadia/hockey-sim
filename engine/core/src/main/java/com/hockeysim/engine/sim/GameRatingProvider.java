package com.hockeysim.engine.sim;

import com.hockeysim.engine.params.GamePlayParams;
import com.hockeysim.engine.sim.shots.DangerTier;

/** Ratings used by game models; calibration harnesses can provide roster-backed values. */
public interface GameRatingProvider {
    double shotGeneration(long playerId);
    default double transitionRating(long playerId) { return 70; }
    /** On-ice attempt generation composite: shot generation and playmaking. */
    default double offensiveRating(long playerId) {
        return (shotGeneration(playerId) + transitionRating(playerId) + playmakingRating(playerId)) / 3.0;
    }
    double shooterRating(long playerId);
    double goalieZoneRating(long goalieId, DangerTier tier);
    default double goalieZoneRating(long goalieId, String zone) {
        return goalieZoneRating(goalieId, DangerTier.MEDIUM);
    }
    double defensiveRating(long playerId);
    default double shotBlockingRating(long playerId) { return 70; }
    default double onIceDefensiveRating(long playerId) {
        return (defensiveRating(playerId) + shotBlockingRating(playerId)) / 2.0;
    }
    default double playmakingRating(long playerId) { return 70; }
    default double faceoffRating(long playerId) { return 70; }
    default double physicalRating(long playerId) { return 70; }
    default double disciplineRating(long playerId) { return 70; }
    default String position(long playerId) { return "C"; }
    default String archetype(long playerId) { return ""; }
    double shotGenerationReference();
    double shooterReference();
    double goalieReference();
    double defenceReference();
    default double offenceReference() { return 70; }
    default double onIceDefenceReference() { return 70; }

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
