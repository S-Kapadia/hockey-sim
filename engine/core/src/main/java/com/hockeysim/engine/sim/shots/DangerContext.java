package com.hockeysim.engine.sim.shots;

public record DangerContext(double[] baseLogits, double offense, double defence, double risk,
        double average, double offenseTilt, double defenceTilt, double riskTilt) {
    public DangerContext {
        baseLogits = baseLogits.clone();
        if (baseLogits.length != DangerTier.values().length) {
            throw new IllegalArgumentException("exactly five danger tier logits are required");
        }
    }

    @Override
    public double[] baseLogits() {
        return baseLogits.clone();
    }
}
