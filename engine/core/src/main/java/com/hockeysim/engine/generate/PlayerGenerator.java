package com.hockeysim.engine.generate;

import com.hockeysim.engine.model.*;
import com.hockeysim.engine.params.Params;
import java.util.Set;
import java.util.random.RandomGenerator;

public final class PlayerGenerator {
    private PlayerGenerator() {}

    public static GeneratedPlayer generateSkater(
            Position position, int age, int targetOvr, int startSeason,
            ArchetypeBlend forcedBlend, DraftInfoGenerator.DraftInfo forcedDraftInfo, Integer forcedProjectedPotentialOvr,
            Double forcedCeilingSpreadSd, RandomGenerator rng, Params params) {
        return generateSkater(
            position, age, targetOvr, startSeason, forcedBlend, forcedDraftInfo, forcedProjectedPotentialOvr,
            forcedCeilingSpreadSd, Set.of(), rng, params);
    }

    public static GeneratedPlayer generateSkater(
            Position position, int age, int targetOvr, int startSeason,
            ArchetypeBlend forcedBlend, DraftInfoGenerator.DraftInfo forcedDraftInfo, Integer forcedProjectedPotentialOvr,
            Double forcedCeilingSpreadSd, Set<String> excludedFullNamesLowercase, RandomGenerator rng, Params params) {

        ArchetypeBlend blend = forcedBlend != null
            ? forcedBlend
            : ArchetypeBlendSampler.sample(position, rng, params.archetypeShares());

        String nationality = weightedNationality(rng, params);
        var size = SizeSampler.sample(position, rng, params.demographics(), params.sizeSpread());
        SkaterRatings ratings = RatingsGenerator.skaterRatings(
            position, blend, targetOvr, size.heightZScore(), rng, params.archetypeShapes(),
            params.compositeWeights(), params.ovrWeights());
        int ovr = Ovr.forSkater(
            position, SkaterComposites.from(ratings, params.compositeWeights()), params.ovrWeights());

        var name = NameSampler.sampleExcluding(nationality, rng, params.demographics(), excludedFullNamesLowercase);
        var birthplace = BirthplaceSampler.sample(nationality, rng, params.demographics());
        Handedness handedness = HandednessSampler.sampleSkater(position, rng, params.demographics());
        var birthDate = birthDateFromAge(age, startSeason, rng);
        int jerseyNumber = JerseyNumberAssigner.sample(rng, params.jerseyNumbers());
        var secondary = SecondaryPositionSampler.sample(position, rng);

        PlayerIdentity identity = new PlayerIdentity(
            name.firstName(), name.lastName(), nationality, birthDate, birthplace.city(), birthplace.region(),
            size.heightCm(), size.weightKg(), handedness, position, secondary.position(), secondary.familiarity(),
            jerseyNumber);

        Traits traits = TraitsSampler.sample(
            blend.dominant(), ovr, ratings.fighting(), ratings.poise(), ratings.offensiveAwareness(),
            ratings.defensivePositioning(), null, rng, params.traits());
        SkaterTendencies tendencies = TendenciesSampler.forSkater(
            position, blend.dominant(), traits.temperament(), rng, params.tendencyTilts(), params.traits());
        Ceilings ceilings = forcedProjectedPotentialOvr != null
            ? CeilingsSampler.forSkaterWithProjectedPotential(
                ratings, age, ovr, forcedProjectedPotentialOvr, forcedCeilingSpreadSd, rng)
            : CeilingsSampler.forSkater(ratings, age, ovr, rng);

        var draftInfo = forcedDraftInfo != null
            ? forcedDraftInfo
            : DraftInfoGenerator.sample(
                age, startSeason, SkaterTier.fromOvr(ovr).name().toLowerCase(), startSeason, false, rng,
                params.draftValueProxy());
        if (!draftInfo.udfa()) {
            birthDate = birthDateEligibleForDraft(age, startSeason, draftInfo.draftYear(), rng);
            identity = withBirthDate(identity, birthDate);
        }

        return new GeneratedPlayer(identity, ratings, blend, traits, tendencies, null, ceilings, draftInfo, ovr);
    }

    public static GeneratedPlayer generateGoalie(
            int age, int targetOvr, int startSeason,
            ArchetypeBlend forcedBlend, DraftInfoGenerator.DraftInfo forcedDraftInfo, Integer forcedProjectedPotentialOvr,
            Double forcedCeilingSpreadSd, RandomGenerator rng, Params params) {
        return generateGoalie(
            age, targetOvr, startSeason, forcedBlend, forcedDraftInfo, forcedProjectedPotentialOvr,
            forcedCeilingSpreadSd, Set.of(), rng, params);
    }

    public static GeneratedPlayer generateGoalie(
            int age, int targetOvr, int startSeason,
            ArchetypeBlend forcedBlend, DraftInfoGenerator.DraftInfo forcedDraftInfo, Integer forcedProjectedPotentialOvr,
            Double forcedCeilingSpreadSd, Set<String> excludedFullNamesLowercase, RandomGenerator rng, Params params) {

        ArchetypeBlend blend = forcedBlend != null
            ? forcedBlend
            : ArchetypeBlendSampler.sample(Position.G, rng, params.archetypeShares());

        String nationality = weightedNationality(rng, params);
        var size = SizeSampler.sample(Position.G, rng, params.demographics(), params.sizeSpread());

        // Decision 8: sample consistency BEFORE ratings so the exact same
        // value feeds both the OVR-targeting loop's Composure composite and
        // the final stored Traits -- previously a hardcoded 50 fed
        // generation while the real sampled value fed storage, silently
        // producing a stored OVR that didn't match what was generated.
        int consistencyPreset = presampleConsistency(rng, params.traits());

        GoalieRatings ratings = RatingsGenerator.goalieRatings(
            blend, targetOvr, size.heightCm(), consistencyPreset, rng, params.archetypeShapes(),
            params.compositeWeights(), params.ovrWeights());
        int ovr = Ovr.forGoalie(
            GoalieComposites.from(ratings, size.heightCm(), consistencyPreset, params.compositeWeights()),
            params.ovrWeights());

        var name = NameSampler.sampleExcluding(nationality, rng, params.demographics(), excludedFullNamesLowercase);
        var birthplace = BirthplaceSampler.sample(nationality, rng, params.demographics());
        Handedness handedness = HandednessSampler.sampleGoalie(rng, params.demographics());
        var birthDate = birthDateFromAge(age, startSeason, rng);
        int jerseyNumber = JerseyNumberAssigner.sample(rng, params.jerseyNumbers());

        PlayerIdentity identity = new PlayerIdentity(
            name.firstName(), name.lastName(), nationality, birthDate, birthplace.city(), birthplace.region(),
            size.heightCm(), size.weightKg(), handedness, Position.G, null, 0.0, jerseyNumber);

        Traits traits = TraitsSampler.sample(
            blend.dominant(), ovr, null, ratings.poise(), null, null, consistencyPreset, rng, params.traits());
        GoalieTendencies tendencies = TendenciesSampler.forGoalie(blend.dominant(), rng, params.tendencyTilts());
        Ceilings ceilings = forcedProjectedPotentialOvr != null
            ? CeilingsSampler.forGoalieWithProjectedPotential(
                ratings, age, ovr, forcedProjectedPotentialOvr, forcedCeilingSpreadSd, rng)
            : CeilingsSampler.forGoalie(ratings, age, ovr, rng);

        var draftInfo = forcedDraftInfo != null
            ? forcedDraftInfo
            : DraftInfoGenerator.sample(
                age, startSeason, GoalieTier.fromOvr(ovr).name().toLowerCase(), startSeason, true, rng,
                params.draftValueProxy());
        if (!draftInfo.udfa()) {
            birthDate = birthDateEligibleForDraft(age, startSeason, draftInfo.draftYear(), rng);
            identity = withBirthDate(identity, birthDate);
        }

        return new GeneratedPlayer(identity, ratings, blend, traits, null, tendencies, ceilings, draftInfo, ovr);
    }

    private static int presampleConsistency(RandomGenerator rng, com.hockeysim.engine.params.TraitsParams params) {
        var dist = params.distribution("consistency");
        double value = dist.mean() + rng.nextGaussian() * dist.sd();
        return (int) Math.max(0, Math.min(100, Math.round(value)));
    }

    private static String weightedNationality(RandomGenerator rng, Params params) {
        var shares = params.demographics().nationalityShare();
        double total = shares.values().stream().mapToDouble(Double::doubleValue).sum();
        double roll = rng.nextDouble() * total;
        double cumulative = 0;
        for (var entry : shares.entrySet()) {
            cumulative += entry.getValue();
            if (roll < cumulative) {
                return entry.getKey();
            }
        }
        return shares.keySet().iterator().next();
    }

    private static java.time.LocalDate birthDateFromAge(int age, int startSeason, RandomGenerator rng) {
        int birthYear = startSeason - age;
        int month = 1 + rng.nextInt(12);
        int day = 1 + rng.nextInt(28);
        return java.time.LocalDate.of(birthYear, month, day);
    }

    private static java.time.LocalDate birthDateEligibleForDraft(
            int currentAge, int currentSeason, int draftYear, RandomGenerator rng) {
        int birthYear = currentSeason - currentAge;
        int latestEligibleBirthYear = draftYear - 18;
        if (birthYear > latestEligibleBirthYear) {
            throw new IllegalStateException("generated draftee would be under 18 on September 15 of draft year "
                + draftYear);
        }
        // Keep generated birthdays on or before the draft eligibility date.
        // Besides enforcing the Sept. 15 rule, this keeps the CSV's integer
        // age-at-draft (current age minus seasons elapsed) consistent for
        // overage picks across birth years.
        int days = 258;
        return java.time.LocalDate.of(birthYear, 1, 1).plusDays(rng.nextInt(days));
    }

    private static PlayerIdentity withBirthDate(PlayerIdentity identity, java.time.LocalDate birthDate) {
        return new PlayerIdentity(identity.firstName(), identity.lastName(), identity.nationality(), birthDate,
            identity.birthplaceCity(), identity.birthplaceRegion(), identity.heightCm(), identity.weightKg(),
            identity.handedness(), identity.primaryPosition(), identity.secondaryPosition(),
            identity.secondaryPositionFamiliarity(), identity.preferredJerseyNumber());
    }
}
