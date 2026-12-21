package com.hockeysim.engine.sim;

public final class PlusMinusAttribution {
    private PlusMinusAttribution() {}

    public static boolean counts(Strength strength) {
        return strength == Strength.EVEN_STRENGTH || strength == Strength.SHORT_HANDED
            || strength == Strength.EMPTY_NET;
    }
}
