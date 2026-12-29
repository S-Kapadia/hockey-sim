package com.hockeysim.engine.sim;

import java.util.Collection;
import java.util.Objects;

/** Segment-level rating composites for the deployed attacking and defending skater units. */
public record OnIceAttemptRatings(double offence, double defence) {
    public static OnIceAttemptRatings from(Collection<Long> attackingSkaters,
            Collection<Long> defendingSkaters, GameRatingProvider ratings) {
        Objects.requireNonNull(attackingSkaters);
        Objects.requireNonNull(defendingSkaters);
        Objects.requireNonNull(ratings);
        if (attackingSkaters.isEmpty() || defendingSkaters.isEmpty()) {
            throw new IllegalArgumentException("attempt units must contain skaters");
        }
        return new OnIceAttemptRatings(mean(attackingSkaters, ratings::offensiveRating),
            mean(defendingSkaters, ratings::onIceDefensiveRating));
    }

    private static double mean(Collection<Long> players, java.util.function.ToDoubleFunction<Long> rating) {
        double total = 0;
        for (long id : players) total += rating.applyAsDouble(id);
        return total / players.size();
    }
}
