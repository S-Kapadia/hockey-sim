package com.hockeysim.engine.model;

import com.hockeysim.engine.params.CompositeWeightsParams;

public record GoalieComposites(
        int highDangerSaving, int perimeterSaving, int reboundControl, int breakaway,
        int puckPlay, int workload, int composure) {

    public static GoalieComposites from(
            GoalieRatings r, int sizeCm, int consistencyTrait, CompositeWeightsParams weights) {
        java.util.Map<String, Integer> byName = java.util.Map.ofEntries(
            java.util.Map.entry("glove_high", r.gloveHigh()),
            java.util.Map.entry("glove_low", r.gloveLow()),
            java.util.Map.entry("blocker_high", r.blockerHigh()),
            java.util.Map.entry("blocker_low", r.blockerLow()),
            java.util.Map.entry("five_hole", r.fiveHole()),
            java.util.Map.entry("lateral_movement", r.lateralMovement()),
            java.util.Map.entry("recovery", r.recovery()),
            java.util.Map.entry("angles", r.angles()),
            java.util.Map.entry("tracking", r.tracking()),
            java.util.Map.entry("size_cm", scaleSizeTo100(sizeCm)),
            java.util.Map.entry("rebound_control", r.reboundControl()),
            java.util.Map.entry("breakaways", r.breakaways()),
            java.util.Map.entry("puck_handling", r.puckHandling()),
            java.util.Map.entry("stamina", r.stamina()),
            java.util.Map.entry("poise", r.poise()),
            java.util.Map.entry("consistency_trait", consistencyTrait));

        return new GoalieComposites(
            weighted(byName, weights.weights("goalie.high_danger_saving")),
            weighted(byName, weights.weights("goalie.perimeter_saving")),
            weighted(byName, weights.weights("goalie.rebound_control")),
            weighted(byName, weights.weights("goalie.breakaway")),
            weighted(byName, weights.weights("goalie.puck_play")),
            weighted(byName, weights.weights("goalie.workload")),
            weighted(byName, weights.weights("goalie.composure")));
    }

    // Goalie size feeds Perimeter Saving (doc 02); 183-201cm observed range maps onto 0-100.
    private static int scaleSizeTo100(int sizeCm) {
        double scaled = (sizeCm - 183.0) / (201.0 - 183.0) * 100.0;
        return (int) Math.max(0, Math.min(100, Math.round(scaled)));
    }

    private static int weighted(java.util.Map<String, Integer> byName, java.util.Map<String, Double> weights) {
        double sum = 0.0;
        for (var entry : weights.entrySet()) {
            Integer rating = byName.get(entry.getKey());
            if (rating == null) {
                throw new IllegalStateException("No rating named '" + entry.getKey() + "' for a goalie composite");
            }
            sum += rating * entry.getValue();
        }
        return (int) Math.round(Math.max(0, Math.min(100, sum)));
    }
}
