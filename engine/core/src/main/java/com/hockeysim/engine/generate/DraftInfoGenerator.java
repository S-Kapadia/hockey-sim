package com.hockeysim.engine.generate;

import com.hockeysim.engine.params.DraftValueProxyParams;
import java.util.random.RandomGenerator;

public final class DraftInfoGenerator {
    public record DraftInfo(boolean udfa, Integer draftYear, Integer round, Integer overallPick) {}

    private DraftInfoGenerator() {}

    public static DraftInfo sample(
            int age, int startSeason, String tierKey, int currentSeason, boolean isGoalie,
            RandomGenerator rng, DraftValueProxyParams params) {
        var range = isGoalie ? params.goalieTier(tierKey) : params.skaterTier(tierKey);

        int draftYear = Math.max(currentSeason - 20, Math.min(currentSeason, currentSeason - (age - 18)));

        if (rng.nextDouble() < range.udfaProbability()) {
            return new DraftInfo(true, null, null, null);
        }
        int round = range.minRound() + rng.nextInt(range.maxRound() - range.minRound() + 1);
        int overallPick = 1 + (round - 1) * 32 + rng.nextInt(32);
        return new DraftInfo(false, draftYear, round, overallPick);
    }
}
