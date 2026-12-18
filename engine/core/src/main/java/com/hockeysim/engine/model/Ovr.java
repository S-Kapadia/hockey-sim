package com.hockeysim.engine.model;

import com.hockeysim.engine.params.OvrWeightsParams;
import java.util.Map;

public final class Ovr {
    private Ovr() {}

    public static int forSkater(Position position, SkaterComposites c, OvrWeightsParams weights) {
        Map<String, Integer> byName = Map.of(
            "transition", c.transition(),
            "shot_generation", c.shotGeneration(),
            "finishing", c.finishing(),
            "playmaking", c.playmaking(),
            "shot_suppression", c.shotSuppression(),
            "shot_blocking", c.shotBlocking(),
            "physical", c.physical(),
            "possession", c.possession());
        return weighted(byName, weights.weights("skater." + position.name()));
    }

    public static int forGoalie(GoalieComposites c, OvrWeightsParams weights) {
        Map<String, Integer> byName = Map.of(
            "high_danger_saving", c.highDangerSaving(),
            "perimeter_saving", c.perimeterSaving(),
            "rebound_control", c.reboundControl(),
            "breakaway", c.breakaway(),
            "puck_play", c.puckPlay(),
            "workload", c.workload(),
            "composure", c.composure());
        return weighted(byName, weights.weights("goalie.G"));
    }

    private static int weighted(Map<String, Integer> byName, Map<String, Double> weights) {
        double sum = 0.0;
        for (var entry : weights.entrySet()) {
            Integer value = byName.get(entry.getKey());
            if (value == null) {
                throw new IllegalStateException("No composite named '" + entry.getKey() + "' for OVR");
            }
            sum += value * entry.getValue();
        }
        return (int) Math.round(Math.max(0, Math.min(100, sum)));
    }
}
