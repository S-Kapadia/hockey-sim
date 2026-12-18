package com.hockeysim.engine.generate;

import com.hockeysim.engine.params.DemographicsParams;
import java.util.List;
import java.util.random.RandomGenerator;

public final class NameSampler {
    public record Name(String firstName, String lastName) {}

    private NameSampler() {}

    public static Name sample(String nationality, RandomGenerator rng, DemographicsParams params) {
        var country = params.namesAndBirthplacesByCountry().get(nationality);
        if (country == null) {
            throw new IllegalArgumentException("No name data for nationality: " + nationality);
        }
        return new Name(
            weightedPick(country.firstNames(), rng), weightedPick(country.lastNames(), rng));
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
}
