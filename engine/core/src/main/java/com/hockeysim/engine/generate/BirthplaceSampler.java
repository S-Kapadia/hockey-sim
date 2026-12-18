package com.hockeysim.engine.generate;

import com.hockeysim.engine.params.DemographicsParams;
import java.util.random.RandomGenerator;

public final class BirthplaceSampler {
    public record Birthplace(String city, String region) {}

    private BirthplaceSampler() {}

    public static Birthplace sample(String nationality, RandomGenerator rng, DemographicsParams params) {
        var country = params.namesAndBirthplacesByCountry().get(nationality);
        if (country == null) {
            throw new IllegalArgumentException("No birthplace data for nationality: " + nationality);
        }
        int total = country.birthplaces().stream().mapToInt(DemographicsParams.Birthplace::count).sum();
        int roll = rng.nextInt(total);
        int cumulative = 0;
        for (var b : country.birthplaces()) {
            cumulative += b.count();
            if (roll < cumulative) {
                return new Birthplace(b.city(), b.stateOrProvince());
            }
        }
        var last = country.birthplaces().get(country.birthplaces().size() - 1);
        return new Birthplace(last.city(), last.stateOrProvince());
    }
}
