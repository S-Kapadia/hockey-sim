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

        int targetOvr = jitteredTargetOvr(slot.tierProxy(), isGoalie, rng);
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

        // Decision 14: age from draft_year when present, else uniform [19,21].
        int age = slot.draftYear() != null
            ? Math.max(18, startSeason - slot.draftYear() + 18)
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

    // Decision (2026-12-17 review): a null tierProxy (9/808 real slots have
    // no production row at all -- brand-new players) falls back to a
    // sensible default instead of NPEing on SkaterTier/GoalieTier.fromProxyLabel.
    private static final String DEFAULT_SKATER_TIER_LABEL = "Tweener";
    private static final String DEFAULT_GOALIE_TIER_LABEL = "Quality backup";

    private static int jitteredTargetOvr(String tierProxyLabel, boolean isGoalie, RandomGenerator rng) {
        String effectiveLabel = tierProxyLabel != null
            ? tierProxyLabel
            : (isGoalie ? DEFAULT_GOALIE_TIER_LABEL : DEFAULT_SKATER_TIER_LABEL);

        int baseline;
        int adjacentLow;
        int adjacentHigh;
        if (isGoalie) {
            GoalieTier tier = GoalieTier.fromProxyLabel(effectiveLabel);
            GoalieTier[] values = GoalieTier.values();
            int idx = java.util.Arrays.asList(values).indexOf(tier);
            adjacentLow = values[Math.min(values.length - 1, idx + 1)].minOvr(); // enum order is high->low
            adjacentHigh = values[Math.max(0, idx - 1)].maxOvr();
            baseline = (tier.minOvr() + tier.maxOvr()) / 2;
        } else {
            SkaterTier tier = SkaterTier.fromProxyLabel(effectiveLabel);
            SkaterTier[] values = SkaterTier.values();
            int idx = java.util.Arrays.asList(values).indexOf(tier);
            adjacentLow = values[Math.min(values.length - 1, idx + 1)].minOvr();
            adjacentHigh = values[Math.max(0, idx - 1)].maxOvr();
            baseline = (tier.minOvr() + tier.maxOvr()) / 2;
        }
        int jitter = (int) Math.round(Math.max(-8, Math.min(8, rng.nextGaussian() * 4)));
        return Math.max(adjacentLow, Math.min(adjacentHigh, baseline + jitter));
    }
}
