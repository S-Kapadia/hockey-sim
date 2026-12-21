package com.hockeysim.engine.generate;

import com.hockeysim.engine.model.*;
import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ProspectPoolsParams;
import com.hockeysim.engine.params.RosterTemplatesParams;
import java.util.Set;
import java.util.random.RandomGenerator;

public final class SlotMatcher {
    private SlotMatcher() {}

    public static GeneratedPlayer matchRosterSlot(
            RosterTemplatesParams.RosterSlot slot, int startSeason, RandomGenerator rng, Params params,
            Set<String> excludedFullNamesLowercase) {
        Position position = Position.normalize(slot.position());
        boolean isGoalie = position == Position.G;

        int targetOvr = jitteredTargetOvr(slot.tierProxy(), slot.tierRankPercentile(), isGoalie, rng);
        ArchetypeBlend forcedBlend = slot.archetypeDominant() == null
            ? null
            : new ArchetypeBlend(
                Archetype.fromLabel(slot.archetypeDominant()), slot.archetypeDominantWeight(),
                slot.archetypeSecondary() == null ? null : Archetype.fromLabel(slot.archetypeSecondary()),
                slot.archetypeSecondaryWeight());

        return isGoalie
            ? PlayerGenerator.generateGoalie(
                slot.age(), targetOvr, startSeason, forcedBlend, null, null, null,
                excludedFullNamesLowercase, rng, params)
            : PlayerGenerator.generateSkater(
                position, slot.age(), targetOvr, startSeason, forcedBlend, null, null, null,
                excludedFullNamesLowercase, rng, params);
    }

    public static GeneratedPlayer matchProspectSlot(
            ProspectPoolsParams.ProspectSlot slot, int startSeason, RandomGenerator rng, Params params,
            Set<String> excludedFullNamesLowercase) {
        Position position = Position.normalize(slot.position());
        boolean isGoalie = position == Position.G;

        // Draft class ages are 85/12/3 percent at 18/19/20. Current prospect
        // age advances with the seasons since draft; it is not inferred as a
        // single deterministic age from the draft year.
        int age = slot.draftYear() != null
            ? draftAgeAtPick(rng) + Math.max(0, startSeason - slot.draftYear())
            : 19 + rng.nextInt(3);

        var prospectOvr = ProspectOvrSampler.sample(
            slot.draftOverallPick(), age, isGoalie, rng, params.draftAgeTargets());

        // Carry over the real draft year/round/pick when this prospect has
        // one linked -- do NOT fictionalize it, per the review. Endpoint-only
        // entries (no linked pick) still get PlayerGenerator's internal
        // fictional fallback.
        DraftInfoGenerator.DraftInfo forcedDraftInfo = slot.draftYear() != null
            ? new DraftInfoGenerator.DraftInfo(false, slot.draftYear(), slot.draftRound(), slot.draftOverallPick())
            : null;

        return isGoalie
            ? PlayerGenerator.generateGoalie(
                age, prospectOvr.currentOvr(), startSeason, null, forcedDraftInfo,
                prospectOvr.projectedPotentialOvr(), prospectOvr.ceilingSpreadSd(),
                excludedFullNamesLowercase, rng, params)
            : PlayerGenerator.generateSkater(
                position, age, prospectOvr.currentOvr(), startSeason, null, forcedDraftInfo,
                prospectOvr.projectedPotentialOvr(), prospectOvr.ceilingSpreadSd(),
                excludedFullNamesLowercase, rng, params);
    }

    static int draftAgeAtPick(RandomGenerator rng) {
        double roll = rng.nextDouble();
        if (roll < 0.85) return 18;
        if (roll < 0.97) return 19;
        return 20;
    }

    // Decision (2026-12-17 review): a null tierProxy (9/808 real slots have
    // no production row at all -- brand-new players) falls back to a
    // sensible default instead of NPEing on SkaterTier/GoalieTier.fromProxyLabel.
    private static final String DEFAULT_SKATER_TIER_LABEL = "Tweener";
    private static final String DEFAULT_GOALIE_TIER_LABEL = "Quality backup";
    // A slot with no tier_rank_percentile (older roster_templates.json
    // without the field, or a genuinely tierless fallback) lands at the
    // middle of its tier -- same spot the old midpoint-based scheme always
    // used, so this stays a safe default rather than a behavior change.
    private static final double DEFAULT_TIER_RANK_PERCENTILE = 50.0;
    // "about ±2" (2026-12-19 D2 review, replacing the old midpoint ±4
    // scheme): a small nudge around the rank-interpolated target, not a
    // tier-spanning jitter.
    private static final int JITTER_ABS_MAX = 2;

    private static int jitteredTargetOvr(
            String tierProxyLabel, Double tierRankPercentile, boolean isGoalie, RandomGenerator rng) {
        String effectiveLabel = tierProxyLabel != null
            ? tierProxyLabel
            : (isGoalie ? DEFAULT_GOALIE_TIER_LABEL : DEFAULT_SKATER_TIER_LABEL);
        double rankPct = (tierRankPercentile != null ? tierRankPercentile : DEFAULT_TIER_RANK_PERCENTILE) / 100.0;

        int tierMin;
        int tierMax;
        boolean isGenerationalSlot;
        int generationalFloor;
        int scaleFloor;
        if (isGoalie) {
            GoalieTier tier = GoalieTier.fromProxyLabel(effectiveLabel);
            tierMin = tier.minOvr();
            tierMax = tier.maxOvr();
            isGenerationalSlot = tier == GoalieTier.GENERATIONAL;
            generationalFloor = GoalieTier.GENERATIONAL.minOvr();
            scaleFloor = GoalieTier.AHL_AND_JUNIOR_DEPTH.minOvr();
        } else {
            SkaterTier tier = SkaterTier.fromProxyLabel(effectiveLabel);
            tierMin = tier.minOvr();
            tierMax = tier.maxOvr();
            isGenerationalSlot = tier == SkaterTier.GENERATIONAL;
            generationalFloor = SkaterTier.GENERATIONAL.minOvr();
            scaleFloor = SkaterTier.AHL_AND_JUNIOR.minOvr();
        }

        // Rank within tier: the best player in the tier (rankPct=1.0) sits at
        // its top, the last (rankPct=0.0) at its bottom (doc 02).
        double interpolated = tierMin + rankPct * (tierMax - tierMin);
        int jitter = (int) Math.round(Math.max(-JITTER_ABS_MAX, Math.min(JITTER_ABS_MAX, rng.nextGaussian())));
        int target = (int) Math.round(interpolated) + jitter;

        target = Math.max(scaleFloor, target);
        // Small upward jitter can carry a top-of-tier player past its tier's
        // own max -- fine for every tier except Generational, which a
        // non-Generational slot must never reach (doc 02, engine item 5).
        if (!isGenerationalSlot) {
            target = Math.min(target, generationalFloor - 1);
        }
        return target;
    }
}
