package com.hockeysim.engine.generate;

import com.hockeysim.engine.model.Archetype;
import com.hockeysim.engine.model.GoalieTendencies;
import com.hockeysim.engine.model.Position;
import com.hockeysim.engine.model.SkaterTendencies;
import com.hockeysim.engine.params.TendencyTiltsParams;
import com.hockeysim.engine.params.TraitsParams;
import java.util.random.RandomGenerator;

public final class TendenciesSampler {
    private static final double SD = 0.15;

    private TendenciesSampler() {}

    public static SkaterTendencies forSkater(
            Position position, Archetype dominant, int temperamentTrait, RandomGenerator rng,
            TendencyTiltsParams tendencyTilts, TraitsParams traitsParams) {
        double shootVsPass = draw(rng, tilt(dominant, "shoot_vs_pass", tendencyTilts), 0.0, 0.0);

        double physicalPlayRho = temperamentRho("physical_play", traitsParams);
        double temperamentZ = zScore(temperamentTrait, traitsParams);
        double physicalPlay = draw(
            rng, tilt(dominant, "physical_play", tendencyTilts), physicalPlayRho, temperamentZ);

        double activation = position == Position.D
            ? draw(rng, tilt(dominant, "activation", tendencyTilts), 0.0, 0.0)
            : 0.5;
        return new SkaterTendencies(shootVsPass, activation, physicalPlay);
    }

    public static GoalieTendencies forGoalie(
            Archetype dominant, RandomGenerator rng, TendencyTiltsParams tendencyTilts) {
        double depth = draw(rng, tilt(dominant, "depth", tendencyTilts), 0.0, 0.0);
        double puckPlaying = draw(rng, tilt(dominant, "puck_playing", tendencyTilts), 0.0, 0.0);
        return new GoalieTendencies(depth, puckPlaying);
    }

    private static double tilt(Archetype dominant, String tendencyName, TendencyTiltsParams params) {
        return params.tilts().stream()
            .filter(t -> t.tendency().equals(tendencyName) && t.archetypeLabel().equals(dominant.label()))
            .mapToDouble(TendencyTiltsParams.TendencyTilt::delta)
            .sum();
    }

    // New (2026-12-17 review): the only trait_tendency_correlation entry
    // today is temperament<->physical_play, but this stays generic over
    // whatever traits.toml defines rather than hardcoding "temperament".
    private static double temperamentRho(String tendencyName, TraitsParams params) {
        return params.tendencyCorrelations().stream()
            .filter(c -> c.tendency().equals(tendencyName))
            .mapToDouble(TraitsParams.TendencyCorrelation::rho)
            .findFirst()
            .orElse(0.0);
    }

    private static double zScore(int traitValue, TraitsParams params) {
        var dist = params.distribution("temperament");
        return (traitValue - dist.mean()) / dist.sd();
    }

    private static double draw(RandomGenerator rng, double tilt, double rho, double correlatedZ) {
        double independentZ = rng.nextGaussian();
        double z = rho == 0.0 ? independentZ : rho * correlatedZ + Math.sqrt(1 - rho * rho) * independentZ;
        return 0.5 + tilt + z * SD;
    }
}
