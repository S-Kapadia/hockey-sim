package com.hockeysim.engine.generate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.hockeysim.engine.model.Archetype;
import com.hockeysim.engine.model.Position;
import com.hockeysim.engine.model.SkaterTier;
import com.hockeysim.engine.params.Params;
import com.hockeysim.engine.params.ParamsLoader;
import com.hockeysim.engine.params.RosterTemplatesParams;
import java.nio.file.Path;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class SlotMatcherTest {

    private final Params params = ParamsLoader.load(Path.of(System.getProperty("paramsDir")));

    @Test
    void draftAgeDrawKeepsTheRequestedOverageMix() {
        RandomGenerator rng = new java.util.SplittableRandom(420L);
        int[] counts = new int[3];
        for (int i = 0; i < 20_000; i++) counts[SlotMatcher.draftAgeAtPick(rng) - 18]++;
        assertTrue(counts[0] / 20_000.0 > 0.83 && counts[0] / 20_000.0 < 0.87);
        assertTrue(counts[1] / 20_000.0 > 0.10 && counts[1] / 20_000.0 < 0.14);
        assertTrue(counts[2] / 20_000.0 > 0.02 && counts[2] / 20_000.0 < 0.04);
    }

    @Test
    void positionIsPreservedExactly() {
        RandomGenerator rng = new java.util.SplittableRandom(73L);
        var slot = params.rosterTemplates().teams().get("TOR").stream()
            .filter(s -> s.name().equals("Auston Matthews")).findFirst().orElseThrow();

        var player = SlotMatcher.matchRosterSlot(slot, 2026, rng, params, java.util.Set.of());

        assertEquals(Position.C, player.identity().primaryPosition());
    }

    @Test
    void generatedOvrStaysWithinTheRealTierPlusASmallJitterAndNeverReachesGenerational() {
        RandomGenerator rng = new java.util.SplittableRandom(79L);
        var slot = params.rosterTemplates().teams().get("TOR").stream()
            .filter(s -> s.name().equals("Auston Matthews")).findFirst().orElseThrow();
        // Read the slot's real tier dynamically rather than hardcoding it --
        // the D2 tier-proxy rebuild can and does move a given real player
        // between tiers across regenerations (Matthews is Star as of the
        // 2026-12-19 third review, not Elite).
        SkaterTier tier = SkaterTier.fromProxyLabel(slot.tierProxy());
        boolean isGenerational = tier == SkaterTier.GENERATIONAL;
        int expectedMin = tier.minOvr() - 2; // +- ~2 jitter
        int expectedMax = isGenerational ? 100 : Math.min(tier.maxOvr() + 2, SkaterTier.GENERATIONAL.minOvr() - 1);

        for (int i = 0; i < 50; i++) {
            var player = SlotMatcher.matchRosterSlot(slot, 2026, rng, params, java.util.Set.of());
            assertTrue(player.ovr() >= expectedMin && player.ovr() <= expectedMax);
        }
    }

    @Test
    void jitterNeverPromotesANonGenerationalSlotIntoGenerational() {
        RandomGenerator rng = new java.util.SplittableRandom(97L);
        var slot = params.rosterTemplates().teams().values().stream()
            .flatMap(java.util.List::stream)
            .filter(s -> "Elite".equals(s.tierProxy()))
            .findFirst().orElseThrow();

        for (int i = 0; i < 200; i++) {
            var player = SlotMatcher.matchRosterSlot(slot, 2026, rng, params, java.util.Set.of());
            assertTrue(player.ovr() < 97);
        }
    }

    @Test
    void ageMatchesTheRealSlotExactly() {
        // No more withAge rebuild -- age is now a direct PlayerGenerator
        // input, so this holds exactly, not just within +-1.
        RandomGenerator rng = new java.util.SplittableRandom(83L);
        var slot = params.rosterTemplates().teams().get("TOR").stream()
            .filter(s -> s.name().equals("Auston Matthews")).findFirst().orElseThrow();

        var player = SlotMatcher.matchRosterSlot(slot, 2026, rng, params, java.util.Set.of());

        assertEquals(slot.age(), 2026 - player.identity().birthDate().getYear());
    }

    @Test
    void nullTierProxyFallsBackToASensibleDefaultInsteadOfThrowing() {
        RandomGenerator rng = new java.util.SplittableRandom(85L);
        var realSlot = params.rosterTemplates().teams().get("TOR").get(0);
        var slotWithNullTier = new RosterTemplatesParams.RosterSlot(
            realSlot.playerId(), realSlot.name(), realSlot.position(), realSlot.age(),
            null, null, null, null, false, null, 0.0, null, 0.0, null);

        var player = SlotMatcher.matchRosterSlot(slotWithNullTier, 2026, rng, params, java.util.Set.of());

        assertTrue(player.ovr() >= 25 && player.ovr() <= 100);
    }

    @Test
    void realArchetypeBlendIsPreservedExactlyNotResampled() {
        RandomGenerator rng = new java.util.SplittableRandom(87L);
        var slot = params.rosterTemplates().teams().get("TOR").stream()
            .filter(s -> s.archetypeDominant() != null).findFirst().orElseThrow();

        var player = SlotMatcher.matchRosterSlot(slot, 2026, rng, params, java.util.Set.of());

        assertEquals(Archetype.fromLabel(slot.archetypeDominant()), player.archetypeBlend().dominant());
        assertEquals(slot.archetypeDominantWeight(), player.archetypeBlend().dominantWeight());
    }

    @Test
    void prospectSlotsGetAFreshlySampledArchetype() {
        RandomGenerator rng = new java.util.SplittableRandom(89L);
        var slot = params.prospectPools().teams().get("ANA").get(0);

        var player = SlotMatcher.matchProspectSlot(slot, 2026, rng, params, java.util.Set.of());

        org.junit.jupiter.api.Assertions.assertNotNull(player.archetypeBlend().dominant());
    }

    @Test
    void realDraftInfoIsCarriedOverWhenTheProspectHasALinkedPick() {
        RandomGenerator rng = new java.util.SplittableRandom(91L);
        var slot = params.prospectPools().teams().values().stream()
            .flatMap(java.util.List::stream)
            .filter(s -> s.draftYear() != null)
            .findFirst().orElseThrow();

        var player = SlotMatcher.matchProspectSlot(slot, 2026, rng, params, java.util.Set.of());

        assertEquals(false, player.draftInfo().udfa());
        assertEquals(slot.draftYear(), player.draftInfo().draftYear());
        assertEquals(slot.draftRound(), player.draftInfo().round());
        assertEquals(slot.draftOverallPick(), player.draftInfo().overallPick());
        assertTrue(!player.identity().birthDate().isAfter(
            java.time.LocalDate.of(slot.draftYear() - 18, 9, 15)),
            "draftees must be at least 18 by September 15 of their draft year");
    }
}
