package com.hockeysim.engine.generate;

import com.hockeysim.engine.params.DemographicsParams;
import java.util.List;
import java.util.Set;
import com.hockeysim.engine.params.RealPlayerNamesParams;
import java.util.random.RandomGenerator;

public final class NameSampler {
    public record Name(String firstName, String lastName) {}

    private static final int MAX_EXCLUSION_RESAMPLE_ATTEMPTS = 10_000;

    private NameSampler() {}

    public static Name sample(String nationality, RandomGenerator rng, DemographicsParams params) {
        var country = params.namesAndBirthplacesByCountry().get(nationality);
        if (country == null) {
            throw new IllegalArgumentException("No name data for nationality: " + nationality);
        }
        if (!country.nameSets().isEmpty()) {
            int total = country.nameSets().stream().mapToInt(com.hockeysim.engine.params.DemographicsParams.NameSet::weight).sum();
            int roll = rng.nextInt(total);
            var chosen = country.nameSets().get(country.nameSets().size() - 1);
            int cumulative = 0;
            for (var set : country.nameSets()) {
                cumulative += set.weight();
                if (roll < cumulative) { chosen = set; break; }
            }
            return new Name(normalizedToken(weightedPick(chosen.firstNames(), rng)),
                normalizedToken(weightedPick(chosen.lastNames(), rng)));
        }
        return new Name(normalizedToken(weightedPick(country.firstNames(), rng)),
            normalizedToken(weightedPick(country.lastNames(), rng)));
    }

    // Guarantees the returned name's "first last" (lowercased) is never in
    // excludedFullNamesLowercase, by resampling on a hit. Used to make the
    // no-real-identity-leak invariant a real production guarantee instead of
    // a statistical tolerance (task C5 follow-up fix) -- rejects and
    // resamples any full name that coincidentally matches a real
    // roster-template/prospect-pool name.
    public static Name sampleExcluding(
            String nationality, RandomGenerator rng, DemographicsParams params,
            Set<String> excludedFullNamesLowercase) {
        for (int attempt = 0; attempt < MAX_EXCLUSION_RESAMPLE_ATTEMPTS; attempt++) {
            Name name = sample(nationality, rng, params);
            if (name.firstName().equalsIgnoreCase(name.lastName())) {
                continue;
            }
            String fullName = RealPlayerNamesParams.normalize(name.firstName() + " " + name.lastName());
            if (!excludedFullNamesLowercase.contains(fullName)) {
                return name;
            }
        }
        throw new IllegalStateException(
            "NameSampler.sampleExcluding exhausted " + MAX_EXCLUSION_RESAMPLE_ATTEMPTS
                + " attempts without finding a non-excluded name for nationality '" + nationality
                + "' -- the excluded set is too large relative to this nationality's name pool");
    }

    private static String weightedPick(List<DemographicsParams.WeightedName> names, RandomGenerator rng) {
        int total = names.stream().mapToInt(DemographicsParams.WeightedName::count).sum();
        int roll = rng.nextInt(total);
        int cumulative = 0;
        for (var n : names) {
            cumulative += n.count();
            if (roll < cumulative) {
                return n.name();
            }
        }
        return names.get(names.size() - 1).name();
    }

    private static String normalizedToken(String value) {
        return value.strip().replaceAll("\\s+", " ");
    }
}
