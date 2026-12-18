package com.hockeysim.engine.model;

import com.hockeysim.engine.params.CompositeWeightsParams;

public record SkaterComposites(
        int transition, int shotGeneration, int finishing, int playmaking,
        int shotSuppression, int shotBlocking, int physical, int possession) {

    public static SkaterComposites from(SkaterRatings r, CompositeWeightsParams weights) {
        java.util.Map<String, Integer> byName = java.util.Map.ofEntries(
            java.util.Map.entry("top_speed", r.topSpeed()),
            java.util.Map.entry("acceleration", r.acceleration()),
            java.util.Map.entry("agility", r.agility()),
            java.util.Map.entry("stickhandling", r.stickhandling()),
            java.util.Map.entry("offensive_awareness", r.offensiveAwareness()),
            java.util.Map.entry("puck_protection", r.puckProtection()),
            java.util.Map.entry("release", r.release()),
            java.util.Map.entry("wrist_shot_accuracy", r.wristShotAccuracy()),
            java.util.Map.entry("slap_shot_power", r.slapShotPower()),
            java.util.Map.entry("slap_shot_accuracy", r.slapShotAccuracy()),
            java.util.Map.entry("hand_eye", r.handEye()),
            java.util.Map.entry("passing_accuracy", r.passingAccuracy()),
            java.util.Map.entry("vision", r.vision()),
            java.util.Map.entry("poise", r.poise()),
            java.util.Map.entry("defensive_positioning", r.defensivePositioning()),
            java.util.Map.entry("gap_control", r.gapControl()),
            java.util.Map.entry("stick_checking", r.stickChecking()),
            java.util.Map.entry("shot_blocking", r.shotBlocking()),
            java.util.Map.entry("strength", r.strength()),
            java.util.Map.entry("body_checking", r.bodyChecking()),
            java.util.Map.entry("balance", r.balance()),
            java.util.Map.entry("faceoffs", r.faceoffs()));

        return new SkaterComposites(
            weighted(byName, weights.weights("skater.transition")),
            weighted(byName, weights.weights("skater.shot_generation")),
            weighted(byName, weights.weights("skater.finishing")),
            weighted(byName, weights.weights("skater.playmaking")),
            weighted(byName, weights.weights("skater.shot_suppression")),
            weighted(byName, weights.weights("skater.shot_blocking")),
            weighted(byName, weights.weights("skater.physical")),
            weighted(byName, weights.weights("skater.possession")));
    }

    private static int weighted(java.util.Map<String, Integer> byName, java.util.Map<String, Double> weights) {
        double sum = 0.0;
        for (var entry : weights.entrySet()) {
            Integer rating = byName.get(entry.getKey());
            if (rating == null) {
                throw new IllegalStateException("No rating named '" + entry.getKey() + "' for a skater composite");
            }
            sum += rating * entry.getValue();
        }
        return (int) Math.round(Math.max(0, Math.min(100, sum)));
    }
}
