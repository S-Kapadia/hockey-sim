package com.hockeysim.engine.generate;

import com.hockeysim.engine.model.*;
import com.hockeysim.engine.params.ArchetypeShapesParams;
import com.hockeysim.engine.params.CompositeWeightsParams;
import com.hockeysim.engine.params.OvrWeightsParams;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

public final class RatingsGenerator {
    private static final int MAX_ITERATIONS = 100;
    private static final int PEAK_BUMP = 6;
    private static final int SIZE_RATING_EFFECT = 4; // points per unit height z-score, decision 20
    private static final double NOISE_SD = 5.0;
    // Hard floors (doc 02, updated 2026-12-17 second pass): RatingsGenerator
    // itself guarantees the returned OVR never lands below these, regardless
    // of what targetOvr a caller passes in -- SkaterTier/GoalieTier#fromOvr
    // throwing below them is a safety net for a bug that should never
    // actually fire, not the real enforcement mechanism.
    private static final int SKATER_FLOOR = 25;
    private static final int GOALIE_FLOOR = 30;

    private RatingsGenerator() {}

    // Decision 16: shape+noise sets the SHAPE, then the whole rating vector is
    // uniformly shifted until the computed OVR matches the target -- archetype
    // never changes a player's quality, only which ratings carry it.
    public static SkaterRatings skaterRatings(
            Position position, ArchetypeBlend blend, int targetOvr, double heightZScore, RandomGenerator rng,
            ArchetypeShapesParams shapes, CompositeWeightsParams compositeWeights, OvrWeightsParams ovrWeights) {

        Map<String, Integer> deltas = blendedSkaterDeltas(position, blend, shapes);
        Map<String, Integer> noise = sampleNoise(deltas.keySet(), rng);
        Map<String, Integer> sizeEffect = sizeEffectOnSkaterRatings(heightZScore);

        int shift = 0;
        SkaterRatings ratings = null;
        int bestShift = 0;
        int bestError = Integer.MAX_VALUE;

        for (int iteration = 0; iteration < MAX_ITERATIONS; iteration++) {
            ratings = buildSkaterRatings(targetOvr, deltas, noise, sizeEffect, shift);
            int ovr = Ovr.forSkater(position, SkaterComposites.from(ratings, compositeWeights), ovrWeights);
            int error = ovr - targetOvr;
            if (Math.abs(error) < Math.abs(bestError)) {
                bestError = error;
                bestShift = shift;
            }
            if (error == 0) {
                bestShift = shift;
                bestError = 0;
                break;
            }
            // Step in the direction that reduces the error; stop growing once
            // we've overshot in both directions (oscillation means we're at
            // the finest resolution int rounding allows).
            shift -= error > 0 ? 1 : -1;
        }

        // Decision: never loop indefinitely or throw -- keep the closest
        // result found and record the miss for later inspection.
        SkaterRatings best = buildSkaterRatings(targetOvr, deltas, noise, sizeEffect, bestShift);
        if (bestError != 0) {
            recordConvergenceMiss(blend.dominant(), targetOvr, bestError);
        }
        return enforceSkaterFloor(best, position, compositeWeights, ovrWeights);
    }

    public static GoalieRatings goalieRatings(
            ArchetypeBlend blend, int targetOvr, int sizeCm, int consistencyTrait, RandomGenerator rng,
            ArchetypeShapesParams shapes, CompositeWeightsParams compositeWeights, OvrWeightsParams ovrWeights) {

        Map<String, Integer> deltas = blendedGoalieDeltas(blend, shapes);
        Map<String, Integer> noise = sampleNoise(goalieRatingNames(), rng);
        Map<String, Integer> zoneWeakness = GoalieZoneWeaknessSampler.sample(rng);

        int shift = 0;
        int bestShift = 0;
        int bestError = Integer.MAX_VALUE;
        GoalieRatings ratings = null;

        for (int iteration = 0; iteration < MAX_ITERATIONS; iteration++) {
            ratings = buildGoalieRatings(targetOvr, deltas, noise, zoneWeakness, shift);
            int ovr = Ovr.forGoalie(
                GoalieComposites.from(ratings, sizeCm, consistencyTrait, compositeWeights), ovrWeights);
            int error = ovr - targetOvr;
            if (Math.abs(error) < Math.abs(bestError)) {
                bestError = error;
                bestShift = shift;
            }
            if (error == 0) {
                bestShift = shift;
                bestError = 0;
                break;
            }
            shift -= error > 0 ? 1 : -1;
        }

        GoalieRatings best = buildGoalieRatings(targetOvr, deltas, noise, zoneWeakness, bestShift);
        if (bestError != 0) {
            recordConvergenceMiss(blend.dominant(), targetOvr, bestError);
        }
        return enforceGoalieFloor(best, sizeCm, consistencyTrait, compositeWeights, ovrWeights);
    }

    // --- shape blending -----------------------------------------------

    // Decision 21a (revised 2026-12-17): wingers don't just skip the
    // archetype's faceoff shape, they get a fixed penalty on top of
    // quality+noise, since a winger is systematically worse at draws than a
    // center of the same quality, not merely "unshaped". See
    // RatingsGeneratorTest#wingersGetAFixedFaceoffOffsetInsteadOfTheArchetypeShape.
    private static final int WINGER_FACEOFF_OFFSET = -10;

    private static Map<String, Integer> blendedSkaterDeltas(
            Position position, ArchetypeBlend blend, ArchetypeShapesParams shapes) {
        Map<String, Integer> result = new java.util.LinkedHashMap<>();
        for (String rating : SKATER_RATING_TO_GROUP.keySet()) {
            if (rating.equals("faceoffs") && position != Position.C) {
                result.put(rating, WINGER_FACEOFF_OFFSET);
                continue;
            }
            // "blocking" only exists as a distinct 02a column for Defence;
            // forwards' shot_blocking rides on "physical" instead (02a's
            // forward table has no separate Blocking column).
            String group = rating.equals("shot_blocking")
                ? (position == Position.D ? "blocking" : "physical")
                : SKATER_RATING_TO_GROUP.get(rating);

            double dominantDelta = shapes.delta(blend.dominant().shapeKey(), group);
            double value = dominantDelta * blend.dominantWeight();
            if (blend.secondary() != null) {
                double secondaryDelta = shapes.delta(blend.secondary().shapeKey(), group);
                value += secondaryDelta * blend.secondaryWeight();
            }
            // Decision 21b: peak ratings get a flat extra bump, weighted by
            // whichever blend component names them as a peak.
            if (shapes.peakRatings(blend.dominant().shapeKey()).contains(rating)) {
                value += PEAK_BUMP * blend.dominantWeight();
            }
            if (blend.secondary() != null && shapes.peakRatings(blend.secondary().shapeKey()).contains(rating)) {
                value += PEAK_BUMP * blend.secondaryWeight();
            }
            result.put(rating, (int) Math.round(value));
        }
        return unmodifiable(result);
    }

    // The 5 save-zone ratings are intentionally NOT in GOALIE_RATING_TO_GROUP
    // (decision 21c: zone weakness is random per goalie, not archetype-driven
    // -- see GoalieZoneWeaknessSampler). They're handled here, not via a
    // shape lookup, alongside stamina/poise (02a has no column for either).
    private static final java.util.Set<String> SAVE_ZONE_RATINGS =
        java.util.Set.of("glove_high", "glove_low", "blocker_high", "blocker_low", "five_hole");

    private static Map<String, Integer> blendedGoalieDeltas(ArchetypeBlend blend, ArchetypeShapesParams shapes) {
        Map<String, Integer> result = new java.util.LinkedHashMap<>();
        for (String rating : GOALIE_RATING_TO_GROUP.keySet()) {
            String group = GOALIE_RATING_TO_GROUP.get(rating);
            if (group == null || SAVE_ZONE_RATINGS.contains(rating)) {
                result.put(rating, 0);
                continue;
            }
            double dominantDelta = shapes.delta(blend.dominant().shapeKey(), group);
            double value = dominantDelta * blend.dominantWeight();
            if (blend.secondary() != null) {
                value += shapes.delta(blend.secondary().shapeKey(), group) * blend.secondaryWeight();
            }
            if (shapes.peakRatings(blend.dominant().shapeKey()).contains(rating)) {
                value += PEAK_BUMP * blend.dominantWeight();
            }
            if (blend.secondary() != null && shapes.peakRatings(blend.secondary().shapeKey()).contains(rating)) {
                value += PEAK_BUMP * blend.secondaryWeight();
            }
            result.put(rating, (int) Math.round(value));
        }
        return unmodifiable(result);
    }

    // --- noise and size -------------------------------------------------

    // Map.copyOf randomizes iteration order per-JVM-process (ImmutableCollections
    // SALT32L). sampleNoise below is called with deltas.keySet() and consumes
    // nextGaussian() once per key IN ITERATION ORDER, so if deltas' own iteration
    // order were randomized by Map.copyOf, the same RNG draws would land on
    // different ratings in a different process, breaking --seed reproducibility.
    // Collections.unmodifiableMap over a LinkedHashMap preserves insertion order
    // (which itself comes from the now-stable SKATER_RATING_TO_GROUP/
    // GOALIE_RATING_TO_GROUP LinkedHashMaps).
    private static Map<String, Integer> unmodifiable(Map<String, Integer> source) {
        return java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(source));
    }

    private static Map<String, Integer> sampleNoise(java.util.Set<String> ratingNames, RandomGenerator rng) {
        Map<String, Integer> noise = new java.util.LinkedHashMap<>();
        for (String name : ratingNames) {
            noise.put(name, (int) Math.round(rng.nextGaussian() * NOISE_SD));
        }
        return unmodifiable(noise);
    }

    // Decision 20: bigger -> higher strength/body checking/shot blocking/
    // stick checking, slightly lower agility/acceleration.
    private static Map<String, Integer> sizeEffectOnSkaterRatings(double heightZScore) {
        int bump = (int) Math.round(SIZE_RATING_EFFECT * heightZScore);
        Map<String, Integer> effect = new java.util.LinkedHashMap<>();
        for (String name : SKATER_RATING_TO_GROUP.keySet()) {
            effect.put(name, switch (name) {
                case "strength", "body_checking", "shot_blocking", "stick_checking" -> bump;
                case "agility", "acceleration" -> -bump;
                default -> 0;
            });
        }
        return unmodifiable(effect);
    }

    // --- assembly ---------------------------------------------------------

    private static SkaterRatings buildSkaterRatings(
            int targetOvr, Map<String, Integer> deltas, Map<String, Integer> noise,
            Map<String, Integer> sizeEffect, int shift) {
        java.util.function.Function<String, Integer> value = name ->
            targetOvr + deltas.get(name) + noise.get(name) + sizeEffect.get(name) + shift;
        return new SkaterRatings(
            value.apply("top_speed"), value.apply("acceleration"), value.apply("agility"), value.apply("balance"),
            value.apply("stamina"), value.apply("stickhandling"), value.apply("puck_protection"),
            value.apply("hand_eye"), value.apply("passing_accuracy"), value.apply("vision"),
            value.apply("wrist_shot_accuracy"), value.apply("release"), value.apply("slap_shot_power"),
            value.apply("slap_shot_accuracy"), value.apply("offensive_awareness"),
            value.apply("defensive_positioning"), value.apply("poise"), value.apply("stick_checking"),
            value.apply("shot_blocking"), value.apply("gap_control"), value.apply("strength"),
            value.apply("body_checking"), value.apply("fighting"), value.apply("faceoffs"));
    }

    private static GoalieRatings buildGoalieRatings(
            int targetOvr, Map<String, Integer> deltas, Map<String, Integer> noise,
            Map<String, Integer> zoneWeakness, int shift) {
        java.util.function.Function<String, Integer> value = name -> {
            int zone = zoneWeakness.getOrDefault(name, 0);
            return targetOvr + deltas.get(name) + noise.get(name) + zone + shift;
        };
        return new GoalieRatings(
            value.apply("angles"), value.apply("tracking"),
            value.apply("glove_high"), value.apply("glove_low"), value.apply("blocker_high"),
            value.apply("blocker_low"), value.apply("five_hole"),
            value.apply("lateral_movement"), value.apply("recovery"),
            value.apply("rebound_control"), value.apply("puck_handling"),
            value.apply("breakaways"),
            value.apply("stamina"), value.apply("poise"));
    }

    private static java.util.Set<String> goalieRatingNames() { return GOALIE_RATING_TO_GROUP.keySet(); }

    // Mapping per the plan's Open Items #4 (02a columns -> doc 02 individual ratings).
    //
    // Map.ofEntries randomizes iteration order per-JVM-process (ImmutableCollections
    // SALT32L). This map's keySet() order drives sampleNoise's per-rating
    // nextGaussian() draw sequence, so a randomized order would assign different
    // noise to different ratings in a different process, breaking --seed
    // reproducibility. Use a LinkedHashMap (see GOALIE_RATING_TO_GROUP below, which
    // was already correct) to preserve this declared order.
    private static final Map<String, String> SKATER_RATING_TO_GROUP = new java.util.LinkedHashMap<>() {{
        put("top_speed", "skate"); put("acceleration", "skate");
        put("agility", "skate"); put("balance", "skate"); put("stamina", "skate");
        put("stickhandling", "puck"); put("puck_protection", "puck"); put("hand_eye", "puck");
        put("passing_accuracy", "pass"); put("vision", "pass");
        put("wrist_shot_accuracy", "shoot"); put("release", "shoot");
        put("slap_shot_power", "shoot"); put("slap_shot_accuracy", "shoot");
        put("offensive_awareness", "off_sense"); put("poise", "off_sense");
        put("defensive_positioning", "defend"); put("stick_checking", "defend");
        put("gap_control", "defend");
        put("shot_blocking", "blocking");
        put("strength", "physical"); put("body_checking", "physical"); put("fighting", "physical");
        put("faceoffs", "faceoffs");
    }};

    // The 5 save-zone entries map to no real group (SAVE_ZONE_RATINGS is
    // checked before this map's value is ever read for them, see
    // blendedGoalieDeltas) -- kept present with a null group, same as
    // stamina/poise, purely so every GoalieRatings field has a key here.
    private static final Map<String, String> GOALIE_RATING_TO_GROUP = new java.util.LinkedHashMap<>() {{
        put("angles", "positioning"); put("tracking", "positioning");
        put("glove_high", null); put("glove_low", null);
        put("blocker_high", null); put("blocker_low", null);
        put("five_hole", null);
        put("lateral_movement", "movement"); put("recovery", "movement");
        put("rebound_control", "rebounds"); put("puck_handling", "puck");
        put("breakaways", "breakaway");
        put("stamina", null); put("poise", null);
    }};

    // Floor guarantee (2026-12-17 review): the convergence loop above targets
    // whatever targetOvr it's given and can land a point or two off near the
    // extreme ends of the scale (int rounding, decision 16's documented
    // tolerance). A direct arithmetic shift -- not another search loop --
    // closes any remaining gap below the floor in one step, since OVR is
    // monotonic in a uniform shift.
    private static SkaterRatings enforceSkaterFloor(
            SkaterRatings ratings, Position position, CompositeWeightsParams compositeWeights, OvrWeightsParams ovrWeights) {
        int ovr = Ovr.forSkater(position, SkaterComposites.from(ratings, compositeWeights), ovrWeights);
        if (ovr >= SKATER_FLOOR) {
            return ratings;
        }
        SkaterRatings shifted = shiftSkaterRatings(ratings, SKATER_FLOOR - ovr);
        // The direct shift above assumes OVR moves point-for-point with a
        // uniform rating shift, but Ovr's weighted sum rounds -- recompute
        // and nudge by +1 until the floor actually holds, rather than
        // trusting the arithmetic estimate alone.
        int shiftedOvr = Ovr.forSkater(position, SkaterComposites.from(shifted, compositeWeights), ovrWeights);
        while (shiftedOvr < SKATER_FLOOR) {
            shifted = shiftSkaterRatings(shifted, 1);
            shiftedOvr = Ovr.forSkater(position, SkaterComposites.from(shifted, compositeWeights), ovrWeights);
        }
        return shifted;
    }

    private static GoalieRatings enforceGoalieFloor(
            GoalieRatings ratings, int sizeCm, int consistencyTrait, CompositeWeightsParams compositeWeights,
            OvrWeightsParams ovrWeights) {
        int ovr = Ovr.forGoalie(
            GoalieComposites.from(ratings, sizeCm, consistencyTrait, compositeWeights), ovrWeights);
        if (ovr >= GOALIE_FLOOR) {
            return ratings;
        }
        GoalieRatings shifted = shiftGoalieRatings(ratings, GOALIE_FLOOR - ovr);
        int shiftedOvr = Ovr.forGoalie(
            GoalieComposites.from(shifted, sizeCm, consistencyTrait, compositeWeights), ovrWeights);
        while (shiftedOvr < GOALIE_FLOOR) {
            shifted = shiftGoalieRatings(shifted, 1);
            shiftedOvr = Ovr.forGoalie(
                GoalieComposites.from(shifted, sizeCm, consistencyTrait, compositeWeights), ovrWeights);
        }
        return shifted;
    }

    private static SkaterRatings shiftSkaterRatings(SkaterRatings r, int delta) {
        return new SkaterRatings(
            r.topSpeed() + delta, r.acceleration() + delta, r.agility() + delta, r.balance() + delta,
            r.stamina() + delta, r.stickhandling() + delta, r.puckProtection() + delta, r.handEye() + delta,
            r.passingAccuracy() + delta, r.vision() + delta, r.wristShotAccuracy() + delta, r.release() + delta,
            r.slapShotPower() + delta, r.slapShotAccuracy() + delta, r.offensiveAwareness() + delta,
            r.defensivePositioning() + delta, r.poise() + delta, r.stickChecking() + delta,
            r.shotBlocking() + delta, r.gapControl() + delta, r.strength() + delta, r.bodyChecking() + delta,
            r.fighting() + delta, r.faceoffs() + delta);
    }

    private static GoalieRatings shiftGoalieRatings(GoalieRatings r, int delta) {
        return new GoalieRatings(
            r.angles() + delta, r.tracking() + delta, r.gloveHigh() + delta, r.gloveLow() + delta,
            r.blockerHigh() + delta, r.blockerLow() + delta, r.fiveHole() + delta, r.lateralMovement() + delta,
            r.recovery() + delta, r.reboundControl() + delta, r.puckHandling() + delta, r.breakaways() + delta,
            r.stamina() + delta, r.poise() + delta);
    }

    private static void recordConvergenceMiss(Archetype archetype, int targetOvr, int error) {
        // Deliberately just a log line for now (decision: never throw) --
        // Task C's integration test asserts the *mean* is within tolerance,
        // which tolerates individual misses like this one.
        System.err.println(
            "RatingsGenerator: convergence miss for " + archetype + " at target " + targetOvr
                + " (off by " + error + ")");
    }
}
