package com.hockeysim.engine.generate;

import com.hockeysim.engine.params.JerseyNumbersParams;
import java.util.random.RandomGenerator;

public final class JerseyNumberAssigner {
    private JerseyNumberAssigner() {}

    public static int sample(RandomGenerator rng, JerseyNumbersParams params) {
        if (rng.nextDouble() < params.popularProbability()) {
            return params.popularNumbers().get(rng.nextInt(params.popularNumbers().size()));
        }
        return 1 + rng.nextInt(98);
    }
}
