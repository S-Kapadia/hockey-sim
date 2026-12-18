package com.hockeysim.engine.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class SkaterTierTest {

    @Test
    void mapsOvrToTheRightTier() {
        assertEquals(SkaterTier.GENERATIONAL, SkaterTier.fromOvr(97));
        assertEquals(SkaterTier.ELITE, SkaterTier.fromOvr(90));
        assertEquals(SkaterTier.AHL_AND_JUNIOR, SkaterTier.fromOvr(25));
    }

    @Test
    void twentyFiveIsTheHardFloorNothingIsGeneratedBelowIt() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> SkaterTier.fromOvr(24));
    }

    @Test
    void mapsTheExactProxyLabelsFromRosterTemplates() {
        assertEquals(SkaterTier.TOP_LINE, SkaterTier.fromProxyLabel("Top-line"));
        assertEquals(SkaterTier.AHL_AND_JUNIOR, SkaterTier.fromProxyLabel("AHL and junior"));
        assertEquals(SkaterTier.MIDDLE_SIX, SkaterTier.fromProxyLabel("Middle-six"));
    }
}
